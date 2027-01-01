package ani.saikou.neo.shared.account

import ani.saikou.neo.shared.catalogue.AniListError
import ani.saikou.neo.shared.catalogue.AniListResult
import ani.saikou.neo.shared.catalogue.AnimeTitle
import ani.saikou.neo.shared.catalogue.anilist.ContinueListQuery
import ani.saikou.neo.shared.catalogue.anilist.DeleteEntryMutation
import ani.saikou.neo.shared.catalogue.anilist.LibraryQuery
import ani.saikou.neo.shared.catalogue.anilist.ListEntryQuery
import ani.saikou.neo.shared.catalogue.anilist.RestoreEntryMutation
import ani.saikou.neo.shared.catalogue.anilist.SaveProgressMutation
import ani.saikou.neo.shared.catalogue.anilist.ViewerQuery
import ani.saikou.neo.shared.catalogue.anilist.WatchListQuery
import ani.saikou.neo.shared.catalogue.anilist.type.FuzzyDateInput
import ani.saikou.neo.shared.catalogue.anilist.type.MediaListStatus
import ani.saikou.neo.shared.catalogue.anilist.type.MediaStatus
import ani.saikou.neo.shared.catalogue.toAniListError
import ani.saikou.neo.shared.library.EntryDetails
import ani.saikou.neo.shared.library.Library
import ani.saikou.neo.shared.library.LibraryClient
import ani.saikou.neo.shared.library.LibraryProfile
import ani.saikou.neo.shared.library.LibraryShow
import ani.saikou.neo.shared.library.ScoreFormat
import ani.saikou.neo.shared.log.AppLog
import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.api.Error
import com.apollographql.apollo.api.Optional
import com.apollographql.apollo.exception.ApolloException
import com.apollographql.apollo.exception.ApolloHttpException
import com.apollographql.apollo.exception.JsonEncodingException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import ani.saikou.neo.shared.catalogue.anilist.type.ScoreFormat as AniListScoreFormat

/** Which of the user's lists a show is on. */
public enum class WatchListStatus {
    WATCHING,
    PLANNING,
}

/** A show on the signed-in user's Watching or Planning list. */
public data class WatchListShow(
    /** Its AniList ID. */
    val id: Int,
    val title: AnimeTitle,
    val coverImageUrl: String?,
    val status: WatchListStatus,
    /** Whether new episodes are coming out: it's airing now, or it has a first episode date. */
    val airing: Boolean,
)

/** Where the signed-in user is in a show on their Watching or Rewatching list. */
public data class ListedProgress(
    val animeId: Int,
    /** The last episode they watched, or 0 before the first. */
    val progress: Int,
    /** When the entry last changed, in seconds since 1970, where AniList says. */
    val updatedAt: Long?,
    /** How long an episode is, where AniList knows. */
    val episodeMinutes: Int?,
    /** The AniList user whose list this came from. */
    val userId: Int? = null,
)

/** The AniList call Continue watching makes with the signed-in user's token. */
public interface ContinueListClient {
    /** The progress on the Watching and Rewatching lists of [userId], the user [token] belongs to, without private entries. */
    public suspend fun continueList(
        token: AniListToken,
        userId: Int,
    ): AniListResult<List<ListedProgress>>
}

/** Calls AniList with a signed-in user's token. These are the only calls that send the token, and only to AniList. */
public class AniListAccountClient internal constructor(
    private val apollo: ApolloClient,
    /** Where the viewer timeout is timed. Tests pass their own clock. */
    private val clock: CoroutineContext = Dispatchers.Default,
) : ProgressClient,
    ContinueListClient,
    LibraryClient {
    // AniList's error body tells a refused token apart from a bad query, as both are 400s.
    public constructor(
        health: ServiceHealth? = null,
        budget: RequestBudget? = null,
    ) : this(
        ApolloClient
            .Builder()
            .serverUrl(ANILIST_URL)
            .httpExposeErrorBody(true)
            .apply {
                health?.let { addInterceptor(ServiceHealthInterceptor(it)) }
                budget?.let { addHttpInterceptor(BudgetInterceptor(it)) }
            }.build(),
    )

    /**
     * Who [token] belongs to. A token AniList refuses gives [AniListError.SignedOut]. With no answer within 10 s it
     * gives up as a network problem, so a phone on a dead connection says so instead of checking for a minute.
     */
    public suspend fun viewer(token: AniListToken): AniListResult<AniListProfile> {
        val response =
            withContext(clock) {
                withTimeoutOrNull(VIEWER_TIMEOUT) {
                    apollo
                        .query(ViewerQuery())
                        .addHttpHeader("Authorization", "Bearer ${token.accessToken}")
                        .execute()
                }
            } ?: return AniListResult.Failure(AniListError.Network("No answer from AniList").also { AppLog.w(TAG, "viewer: $it") })
        response.exception?.let { return AniListResult.Failure(it.toAccountError("viewer")) }
        val viewer = response.data?.Viewer
        return if (viewer != null) {
            AniListResult.Success(AniListProfile(viewer.id, viewer.name, viewer.siteUrl, viewer.avatar?.large))
        } else {
            AniListResult.Failure(unexpected("viewer", response.errors?.firstOrNull()?.message))
        }
    }

    /**
     * The shows on the Watching and Planning lists of [userId], the user [token] belongs to, Watching first. A token
     * AniList refuses gives [AniListError.SignedOut].
     */
    public suspend fun watchList(
        token: AniListToken,
        userId: Int,
    ): AniListResult<List<WatchListShow>> {
        val response =
            apollo
                .query(WatchListQuery(userId))
                .addHttpHeader("Authorization", "Bearer ${token.accessToken}")
                .execute()
        response.exception?.let { return AniListResult.Failure(it.toAccountError("watchList")) }
        val collection =
            response.data?.MediaListCollection
                ?: return AniListResult.Failure(unexpected("watchList", response.errors?.firstOrNull()?.message))
        // A show on a custom list is also on its status list, so custom lists only repeat shows.
        val shows =
            collection.lists
                .orEmpty()
                .filterNotNull()
                .filter { it.isCustomList != true }
                .flatMap { it.entries.orEmpty().filterNotNull() }
                .mapNotNull { it.toShow() }
                .distinctBy { it.id }
                .sortedBy { it.status }
        return AniListResult.Success(shows)
    }

    override suspend fun continueList(
        token: AniListToken,
        userId: Int,
    ): AniListResult<List<ListedProgress>> {
        val response =
            apollo
                .query(ContinueListQuery(userId))
                .addHttpHeader("Authorization", "Bearer ${token.accessToken}")
                .execute()
        response.exception?.let { return AniListResult.Failure(it.toAccountError("continueList")) }
        val collection =
            response.data?.MediaListCollection
                ?: return AniListResult.Failure(unexpected("continueList", response.errors?.firstOrNull()?.message))
        // A show on a custom list is also on its status list, so custom lists only repeat shows.
        val shows =
            collection.lists
                .orEmpty()
                .filterNotNull()
                .filter { it.isCustomList != true }
                .flatMap { it.entries.orEmpty().filterNotNull() }
                .filter { it.private != true }
                .mapNotNull { entry ->
                    val media = entry.media ?: return@mapNotNull null
                    ListedProgress(media.id, entry.progress ?: 0, entry.updatedAt?.toLong(), media.duration, userId)
                }.distinctBy { it.animeId }
        return AniListResult.Success(shows)
    }

    override suspend fun library(
        token: AniListToken,
        userId: Int,
    ): AniListResult<Library> {
        val response =
            apollo
                .query(LibraryQuery(userId))
                .addHttpHeader("Authorization", "Bearer ${token.accessToken}")
                .execute()
        response.exception?.let { return AniListResult.Failure(it.toAccountError("library")) }
        val data = response.data
        val viewer = data?.Viewer
        val collection = data?.MediaListCollection
        if (viewer == null || collection == null) {
            return AniListResult.Failure(unexpected("library", response.errors?.firstOrNull()?.message))
        }
        val profile =
            LibraryProfile(
                id = viewer.id,
                name = viewer.name,
                avatarUrl = viewer.avatar?.large,
                bannerUrl = viewer.bannerImage,
                scoreFormat = viewer.mediaListOptions?.scoreFormat.toScoreFormat(),
                episodesWatched = viewer.statistics?.anime?.episodesWatched ?: 0,
                minutesWatched = viewer.statistics?.anime?.minutesWatched ?: 0,
            )
        // A show on a custom list is also on its status list, so custom lists only repeat shows.
        val shows =
            collection.lists
                .orEmpty()
                .filterNotNull()
                .filter { it.isCustomList != true }
                .flatMap { it.entries.orEmpty().filterNotNull() }
                .mapNotNull { it.toLibraryShow() }
                .distinctBy { it.id }
        return AniListResult.Success(Library(profile, shows))
    }

    override suspend fun ping(token: AniListToken): AniListResult<Unit> =
        when (val answer = viewer(token)) {
            is AniListResult.Success -> AniListResult.Success(Unit)
            is AniListResult.Failure -> answer
        }

    override suspend fun showEntry(
        token: AniListToken,
        mediaId: Int,
    ): AniListResult<ShowEntry> {
        val response =
            apollo
                .query(ListEntryQuery(mediaId))
                .addHttpHeader("Authorization", "Bearer ${token.accessToken}")
                .execute()
        response.exception?.let { return AniListResult.Failure(it.toUpdateError("showEntry")) }
        val media =
            response.data?.Media
                ?: return AniListResult.Failure(refused("showEntry", response.errors))
        val entry =
            media.mediaListEntry?.let { entry ->
                // An entry in a status the app doesn't know is on the list all the same, so it isn't read as missing.
                val status =
                    entry.status?.toListStatus()
                        ?: return AniListResult.Failure(unexpected("showEntry", "Unknown list status ${entry.status}"))
                ListEntry(
                    status,
                    entry.progress ?: 0,
                    hasStartDate = entry.startedAt?.year != null,
                    repeat = entry.repeat ?: 0,
                    hasFinishDate = entry.completedAt?.year != null,
                    id = entry.id,
                    startedAt = entry.startedAt?.run { EntryDate(year, month, day) }?.takeIf { it.year != null },
                    completedAt = entry.completedAt?.run { EntryDate(year, month, day) }?.takeIf { it.year != null },
                    score = entry.score?.toInt() ?: 0,
                    notes = entry.notes,
                    private = entry.private == true,
                    hidden = entry.hiddenFromStatusLists == true,
                )
            }
        val title = media.title?.run { AnimeTitle(romaji, english, native) }
        val finished = media.status == MediaStatus.FINISHED
        val format =
            media.mediaListEntry
                ?.user
                ?.mediaListOptions
                ?.scoreFormat
                .toScoreFormat()
        return AniListResult.Success(ShowEntry(media.episodes, entry, finished, title, media.idMal, media.coverImage?.large, format))
    }

    override suspend fun saveProgress(
        token: AniListToken,
        mediaId: Int,
        update: ProgressUpdate,
    ): AniListResult<Unit> {
        val mutation =
            SaveProgressMutation(
                mediaId = mediaId,
                progress = update.progress,
                status = Optional.presentIfNotNull(update.status?.toMediaListStatus()),
                startedAt = dateInput(update.startedAt, update.clearStart),
                completedAt = dateInput(update.completedAt, update.clearFinish),
                repeat = Optional.presentIfNotNull(update.repeat),
                scoreRaw = Optional.presentIfNotNull(update.score),
                private = Optional.presentIfNotNull(update.private),
            )
        val response =
            apollo
                .mutation(mutation)
                .addHttpHeader("Authorization", "Bearer ${token.accessToken}")
                .execute()
        response.exception?.let { return AniListResult.Failure(it.toUpdateError("saveProgress")) }
        return if (response.data?.SaveMediaListEntry != null) {
            AniListResult.Success(Unit)
        } else {
            AniListResult.Failure(refused("saveProgress", response.errors))
        }
    }

    override suspend fun removeEntry(
        token: AniListToken,
        entryId: Int,
    ): AniListResult<Unit> {
        val response =
            apollo
                .mutation(DeleteEntryMutation(entryId))
                .addHttpHeader("Authorization", "Bearer ${token.accessToken}")
                .execute()
        response.exception?.let { return AniListResult.Failure(it.toUpdateError("removeEntry")) }
        return if (response.data?.DeleteMediaListEntry?.deleted == true) {
            AniListResult.Success(Unit)
        } else {
            AniListResult.Failure(refused("removeEntry", response.errors))
        }
    }

    override suspend fun restoreEntry(
        token: AniListToken,
        mediaId: Int,
        entry: ListEntry,
    ): AniListResult<Unit> {
        val mutation =
            RestoreEntryMutation(
                mediaId = mediaId,
                status = entry.status.toMediaListStatus(),
                progress = entry.progress,
                repeat = entry.repeat,
                scoreRaw = entry.score,
                notes = Optional.present(entry.notes),
                private = entry.private,
                hidden = entry.hidden,
                startedAt = entry.startedAt.toFuzzyDate(),
                completedAt = entry.completedAt.toFuzzyDate(),
            )
        val response =
            apollo
                .mutation(mutation)
                .addHttpHeader("Authorization", "Bearer ${token.accessToken}")
                .execute()
        response.exception?.let { return AniListResult.Failure(it.toUpdateError("restoreEntry")) }
        return if (response.data?.SaveMediaListEntry != null) {
            AniListResult.Success(Unit)
        } else {
            AniListResult.Failure(refused("restoreEntry", response.errors))
        }
    }

    private companion object {
        const val ANILIST_URL = "https://graphql.anilist.co"
        val VIEWER_TIMEOUT = 10.seconds
    }
}

/** 401 and 403 mean AniList no longer accepts the token. */
private val REFUSED = setOf(401, 403)

/** AniList also answers 400 with this message for a token it refuses. */
private const val INVALID_TOKEN = "Invalid token"

/**
 * The error for a failed call. A token AniList refuses is [AniListError.SignedOut]; any other 400, such as a query
 * AniList no longer accepts, stays an HTTP error. The error body is always closed.
 */
private fun ApolloException.toAccountError(call: String): AniListError {
    val body = (this as? ApolloHttpException)?.body?.use { runCatching { it.readUtf8() }.getOrNull() }
    val error = toAniListError()
    val refused =
        error is AniListError.Http &&
            (error.statusCode in REFUSED || (error.statusCode == 400 && body?.contains(INVALID_TOKEN) == true))
    val result = if (refused) AniListError.SignedOut else error
    AppLog.w(TAG, "$call: $result", this)
    return result
}

/**
 * The error for a failed read or write of an entry, whose kind decides whether a change waiting for AniList is kept
 * (#714). A page that isn't JSON at all, such as a maintenance or proxy page, means AniList itself wasn't reached.
 * Other calls keep [toAccountError], so the screens say what they did before.
 */
private fun ApolloException.toUpdateError(call: String): AniListError {
    if (!notJson()) return toAccountError(call)
    return AniListError.Network("Not an answer from AniList").also { AppLog.w(TAG, "$call: $it", this) }
}

private fun Throwable.notJson(): Boolean = generateSequence(this) { it.cause }.take(MAX_CAUSES).any { it is JsonEncodingException }

/**
 * The error for an answer without what an entry call asked for. AniList can answer 200 with its error inside, and the
 * status it puts there is read as if it had answered with it, so an outage isn't taken for a refusal (#714).
 */
private fun refused(
    call: String,
    errors: List<Error>?,
): AniListError {
    val first = errors?.firstOrNull()
    val status = first?.nonStandardFields?.get("status").let { (it as? Number)?.toInt() ?: it?.toString()?.toIntOrNull() }
    val error =
        when {
            first == null || status == null -> AniListError.Unexpected(first?.message)
            status in REFUSED || (status == 400 && first.message.contains(INVALID_TOKEN)) -> AniListError.SignedOut
            status == TOO_MANY_REQUESTS -> AniListError.RateLimited(1.minutes)
            status in ERROR_STATUSES -> AniListError.Http(status)
            else -> AniListError.Unexpected(first.message)
        }
    AppLog.w(TAG, "$call: $error")
    return error
}

private const val TOO_MANY_REQUESTS = 429
private val ERROR_STATUSES = 400..599

// A cause chain is short. This only guards against one that loops.
private const val MAX_CAUSES = 10

private fun unexpected(
    call: String,
    message: String?,
): AniListError = AniListError.Unexpected(message).also { AppLog.w(TAG, "$call: $it") }

private const val TAG = "AniList"

private fun WatchListQuery.Entry.toShow(): WatchListShow? {
    val media = media ?: return null
    val listStatus =
        when (status) {
            MediaListStatus.CURRENT -> WatchListStatus.WATCHING
            MediaListStatus.PLANNING -> WatchListStatus.PLANNING
            else -> return null
        }
    val airing =
        media.status == MediaStatus.RELEASING ||
            (media.status == MediaStatus.NOT_YET_RELEASED && media.nextAiringEpisode != null)
    return WatchListShow(
        id = media.id,
        title = AnimeTitle(romaji = media.title?.romaji, english = media.title?.english, native = media.title?.native),
        coverImageUrl = media.coverImage?.extraLarge,
        status = listStatus,
        airing = airing,
    )
}

private fun LibraryQuery.Entry.toLibraryShow(): LibraryShow? {
    val media = media ?: return null
    val listStatus = status?.toListStatus() ?: return null
    val airing =
        media.status == MediaStatus.RELEASING ||
            (media.status == MediaStatus.NOT_YET_RELEASED && media.nextAiringEpisode != null)
    return LibraryShow(
        id = media.id,
        title = AnimeTitle(romaji = media.title?.romaji, english = media.title?.english, native = media.title?.native),
        coverImageUrl = media.coverImage?.extraLarge,
        status = listStatus,
        progress = progress ?: 0,
        score = score ?: 0.0,
        episodes = media.episodes,
        airing = airing,
        nextEpisode = media.nextAiringEpisode?.episode,
        nextAiringAt = media.nextAiringEpisode?.airingAt?.toLong(),
        updatedAt = updatedAt?.toLong(),
        details =
            EntryDetails(
                started = startedAt?.run { EntryDate(year, month, day) }?.takeIf { it.year != null },
                finished = completedAt?.run { EntryDate(year, month, day) }?.takeIf { it.year != null },
                rewatches = repeat ?: 0,
                private = private == true,
            ),
    )
}

// AniList's default format, for a user without one.
private fun AniListScoreFormat?.toScoreFormat(): ScoreFormat =
    when (this) {
        AniListScoreFormat.POINT_10_DECIMAL -> ScoreFormat.POINT_10_DECIMAL
        AniListScoreFormat.POINT_10 -> ScoreFormat.POINT_10
        AniListScoreFormat.POINT_5 -> ScoreFormat.POINT_5
        AniListScoreFormat.POINT_3 -> ScoreFormat.POINT_3
        else -> ScoreFormat.POINT_100
    }

private fun MediaListStatus.toListStatus(): ListStatus? =
    when (this) {
        MediaListStatus.CURRENT -> ListStatus.WATCHING
        MediaListStatus.PLANNING -> ListStatus.PLANNING
        MediaListStatus.COMPLETED -> ListStatus.COMPLETED
        MediaListStatus.DROPPED -> ListStatus.DROPPED
        MediaListStatus.PAUSED -> ListStatus.PAUSED
        MediaListStatus.REPEATING -> ListStatus.REWATCHING
        else -> null
    }

private fun ListStatus.toMediaListStatus(): MediaListStatus =
    when (this) {
        ListStatus.WATCHING -> MediaListStatus.CURRENT
        ListStatus.PLANNING -> MediaListStatus.PLANNING
        ListStatus.COMPLETED -> MediaListStatus.COMPLETED
        ListStatus.DROPPED -> MediaListStatus.DROPPED
        ListStatus.PAUSED -> MediaListStatus.PAUSED
        ListStatus.REWATCHING -> MediaListStatus.REPEATING
    }

// Left out unless it's set or cleared.
private fun dateInput(
    date: ListDate?,
    clear: Boolean,
): Optional<FuzzyDateInput?> = if (date == null && !clear) Optional.absent() else Optional.present(date?.onEntry.toFuzzyDate())

// All parts null clears the date on AniList.
private fun EntryDate?.toFuzzyDate(): FuzzyDateInput =
    FuzzyDateInput(Optional.present(this?.year), Optional.present(this?.month), Optional.present(this?.day))
