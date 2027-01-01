package ani.saikou.neo.shared.catalogue

import ani.saikou.neo.shared.account.BudgetInterceptor
import ani.saikou.neo.shared.account.RequestBudget
import ani.saikou.neo.shared.account.ServiceHealth
import ani.saikou.neo.shared.account.ServiceHealthInterceptor
import ani.saikou.neo.shared.catalogue.anilist.AiringWeekQuery
import ani.saikou.neo.shared.catalogue.anilist.AnimeCardQuery
import ani.saikou.neo.shared.catalogue.anilist.AnimeCardsQuery
import ani.saikou.neo.shared.catalogue.anilist.AnimeDetailsQuery
import ani.saikou.neo.shared.catalogue.anilist.AnimeOnListQuery
import ani.saikou.neo.shared.catalogue.anilist.AnimeRecommendationsQuery
import ani.saikou.neo.shared.catalogue.anilist.AnimeRelationsQuery
import ani.saikou.neo.shared.catalogue.anilist.AnimeSynopsesQuery
import ani.saikou.neo.shared.catalogue.anilist.BrowseAnimeQuery
import ani.saikou.neo.shared.catalogue.anilist.SearchAnimeQuery
import ani.saikou.neo.shared.catalogue.anilist.SearchStartQuery
import ani.saikou.neo.shared.catalogue.anilist.StudioAnimeQuery
import ani.saikou.neo.shared.catalogue.anilist.fragment.AnimeCardFields
import ani.saikou.neo.shared.catalogue.anilist.fragment.GenrePictureFields
import ani.saikou.neo.shared.catalogue.anilist.type.CharacterRole
import ani.saikou.neo.shared.catalogue.anilist.type.MediaFormat
import ani.saikou.neo.shared.catalogue.anilist.type.MediaListStatus
import ani.saikou.neo.shared.catalogue.anilist.type.MediaRankType
import ani.saikou.neo.shared.catalogue.anilist.type.MediaRelation
import ani.saikou.neo.shared.catalogue.anilist.type.MediaSeason
import ani.saikou.neo.shared.catalogue.anilist.type.MediaSort
import ani.saikou.neo.shared.catalogue.anilist.type.MediaStatus
import ani.saikou.neo.shared.catalogue.anilist.type.MediaType
import ani.saikou.neo.shared.home.airedEpisodes
import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.api.ApolloResponse
import com.apollographql.apollo.api.CustomScalarAdapters
import com.apollographql.apollo.api.Optional
import com.apollographql.apollo.api.Query
import com.apollographql.apollo.api.composeJsonResponse
import com.apollographql.apollo.api.http.HttpHeader
import com.apollographql.apollo.api.json.BufferedSinkJsonWriter
import com.apollographql.apollo.api.json.BufferedSourceJsonReader
import com.apollographql.apollo.api.parseResponse
import com.apollographql.apollo.api.variablesJson
import com.apollographql.apollo.exception.ApolloException
import com.apollographql.apollo.exception.ApolloHttpException
import com.apollographql.apollo.exception.ApolloNetworkException
import okio.Buffer
import kotlin.concurrent.Volatile
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Reads the anime catalogue from AniList. Lists and search leave out anime not released yet, such as a show before its
 * first episode or a film before it opens, unless [showUnreleased] says to show them. While [isOnline] says the device
 * has no connection, each call fails at once with a network error instead of waiting for a request that can't get out.
 * Signed in, each request carries the user's AniList [token], as AniList may refuse anonymous ones while it's under
 * strain. A token it refuses is left off and the request tried once more. Home's rows, Continue watching's cards, the
 * spotlight and Details keep their last good answer in [saved]; when AniList fails while the TV is online, they get
 * that answer back, marked [AniListResult.Success.saved] (#319). Anything never saved, as well as search and later pages,
 * comes from the [backup] copy of the catalogue instead, marked the same way (#670).
 */
public class AniListClient internal constructor(
    private val apollo: ApolloClient,
    private val showUnreleased: () -> Boolean = { false },
    private val isOnline: () -> Boolean = { true },
    private val token: suspend () -> String? = { null },
    private val saved: SavedResponses? = null,
    private val backup: BackupCatalogue? = null,
) {
    public constructor(
        showUnreleased: () -> Boolean = { false },
        isOnline: () -> Boolean = { true },
        token: suspend () -> String? = { null },
        saved: SavedResponses? = null,
        backup: BackupCatalogue? = null,
        health: ServiceHealth? = null,
        budget: RequestBudget? = null,
    ) : this(
        // AniList's error body tells a refused token apart from a bad query, as both can be 400s.
        ApolloClient
            .Builder()
            .serverUrl(ANILIST_URL)
            .httpExposeErrorBody(true)
            .apply {
                health?.let { addInterceptor(ServiceHealthInterceptor(it)) }
                budget?.let { addHttpInterceptor(BudgetInterceptor(it)) }
            }.build(),
        showUnreleased,
        isOnline,
        token,
        saved,
        backup,
    )

    // A token AniList refused, which isn't sent again. Signing in again brings a new one.
    @Volatile
    private var refusedToken: String? = null

    public suspend fun trending(
        page: Int = 1,
        perPage: Int = DEFAULT_PER_PAGE,
    ): AniListResult<AnimePage> = browse(page, perPage, MediaSort.TRENDING_DESC)

    public suspend fun popular(
        page: Int = 1,
        perPage: Int = DEFAULT_PER_PAGE,
    ): AniListResult<AnimePage> = browse(page, perPage, MediaSort.POPULARITY_DESC)

    /** The most popular anime of one season. Use [AnimeSeason.forMonth] for this season. */
    public suspend fun season(
        season: AnimeSeason,
        year: Int,
        page: Int = 1,
        perPage: Int = DEFAULT_PER_PAGE,
    ): AniListResult<AnimePage> = browse(page, perPage, MediaSort.POPULARITY_DESC, MediaSeason.safeValueOf(season.name), year)

    /** The anime of one genre, named as AniList names it, such as "Slice of Life", that fit [filter]. */
    public suspend fun genre(
        genre: String,
        page: Int = 1,
        perPage: Int = DEFAULT_PER_PAGE,
        order: GenreOrder = GenreOrder.POPULAR,
        filter: GenreFilter = GenreFilter.NONE,
    ): AniListResult<AnimePage> =
        browse(
            page,
            perPage,
            if (order == GenreOrder.TRENDING) MediaSort.TRENDING_DESC else MediaSort.POPULARITY_DESC,
            filter.season?.let { MediaSeason.safeValueOf(it.name) },
            filter.year,
            genre,
            filter,
        )

    public suspend fun search(
        text: String,
        page: Int = 1,
        perPage: Int = DEFAULT_PER_PAGE,
        filter: SearchFilter = SearchFilter.ALL,
    ): AniListResult<AnimePage> =
        fetch(
            SearchAnimeQuery(
                page = page,
                perPage = perPage,
                search = text,
                statusNot = statusNot(),
                formatIn = Optional.presentIfNotNull(filter.formats),
                status = Optional.presentIfNotNull(MediaStatus.RELEASING.takeIf { filter == SearchFilter.AIRING }),
            ),
            fallback = { backup?.search(text, filter, page, perPage, showUnreleased()) },
        ) { data ->
            data.Page?.let { result ->
                AnimePage(
                    items = result.media.orEmpty().mapNotNull { it?.animeCardFields?.toCard() },
                    hasNextPage = result.pageInfo?.hasNextPage == true,
                )
            }
        }

    /** What Search shows before you type. It's kept, so it's there while AniList can't answer. */
    public suspend fun searchStart(perPage: Int = DEFAULT_PER_PAGE): AniListResult<SearchStart> =
        fetch(SearchStartQuery(perPage = perPage, statusNot = statusNot()), keep = true) { data ->
            SearchStart(
                popular =
                    data.popular
                        ?.media
                        .orEmpty()
                        .mapNotNull { it?.animeCardFields?.toCard() },
                genrePictures =
                    onePictureEach(
                        mapOf(
                            "Action" to data.action?.media?.map { it?.genrePictureFields },
                            "Comedy" to data.comedy?.media?.map { it?.genrePictureFields },
                            "Fantasy" to data.fantasy?.media?.map { it?.genrePictureFields },
                            "Romance" to data.romance?.media?.map { it?.genrePictureFields },
                            "Sci-Fi" to data.sciFi?.media?.map { it?.genrePictureFields },
                            "Music" to data.music?.media?.map { it?.genrePictureFields },
                        ),
                    ),
            )
        }

    /**
     * One anime's card, or null when lists and search would leave it out, such as an adult show, or when AniList can't
     * answer.
     */
    public suspend fun card(id: Int): AnimeCard? =
        fetch(AnimeCardQuery(id = id, statusNot = statusNot()), fallback = { backup?.details(id)?.card }) { data ->
            data.Page?.media?.firstNotNullOfOrNull { it?.animeCardFields?.toCard() }
        }.let { (it as? AniListResult.Success)?.value }

    /** The cards of up to 50 anime, in no set order, with how many episodes are out. Adult shows are left out. */
    public suspend fun cards(ids: List<Int>): AniListResult<List<AiredCard>> {
        val live = fetch(AnimeCardsQuery(ids = ids)) { data -> data.Page?.media?.filterNotNull() }
        if (live is AniListResult.Success) {
            live.value.forEach { saveCard(it) }
            return AniListResult.Success(live.value.map { it.toAiredCard() })
        }
        // Each card is kept on its own, as Continue watching asks for other shows once your list can't be read.
        if (!isOnline()) return live as AniListResult.Failure
        val kept = ids.mapNotNull { readCard(it) }.map { it.toAiredCard() }
        val missing = ids - kept.map { it.card.id }.toSet()
        val fromBackup =
            missing.mapNotNull { id ->
                backup?.details(id)?.let { AiredCard(it.card, airedEpisodes(it.card.episodes, it.nextEpisode?.number)) }
            }
        val cards = kept + fromBackup
        return if (cards.isEmpty()) live as AniListResult.Failure else AniListResult.Success(cards, saved = true)
    }

    /** The spotlight's facts from the backup copy: each show's story and next episode, with no ranking. */
    private suspend fun backupFacts(ids: List<Int>): Map<Int, SpotlightFacts>? {
        val backup = backup ?: return null
        return ids
            .mapNotNull { id -> backup.details(id)?.let { id to SpotlightFacts(it.description, it.nextEpisode, ratedRank = null) } }
            .toMap()
            .ifEmpty { null }
    }

    private suspend fun saveCard(medium: AnimeCardsQuery.Medium) {
        val query = AnimeCardsQuery(ids = listOf(medium.animeCardFields.id))
        saved?.write(query.savedKey(), query.savedJson(AnimeCardsQuery.Data(AnimeCardsQuery.Page(listOf(medium)))))
    }

    private suspend fun readCard(id: Int): AnimeCardsQuery.Medium? {
        val query = AnimeCardsQuery(ids = listOf(id))
        return saved
            ?.read(query.savedKey())
            ?.let { query.parseSaved(it) }
            ?.Page
            ?.media
            ?.firstOrNull()
    }

    /** What Home's spotlight shows of each anime, by id. */
    public suspend fun spotlightFacts(ids: List<Int>): AniListResult<Map<Int, SpotlightFacts>> =
        fetch(AnimeSynopsesQuery(ids = ids), keep = true, fallback = { backupFacts(ids) }) { data ->
            data.Page
                ?.media
                ?.filterNotNull()
                ?.associate { media ->
                    media.id to
                        SpotlightFacts(
                            description = media.description,
                            nextEpisode = media.nextAiringEpisode?.let { NextEpisode(it.episode, it.airingAt.toLong()) },
                            ratedRank =
                                media.rankings
                                    ?.filterNotNull()
                                    ?.firstOrNull { it.allTime == true && it.type == MediaRankType.RATED }
                                    ?.rank,
                        )
                }
        }

    /**
     * The ids of the anime series [id] belongs to, such as a movie's TV series, then the ones it follows, such as a
     * sequel's earlier season, then the ones that follow it and other versions of it. TV series come first in each.
     */
    public suspend fun relatedSeries(id: Int): AniListResult<List<Int>> =
        fetch(AnimeRelationsQuery(id = id), fallback = { backup?.relatedSeries(id) }) { data ->
            data.Media
                ?.relations
                ?.edges
                .orEmpty()
                .filterNotNull()
                .filter { it.relationType in seriesRelations && it.node?.type == MediaType.ANIME }
                .sortedWith(compareBy({ seriesRelations.indexOf(it.relationType) }, { it.node?.format != MediaFormat.TV }))
                .mapNotNull { it.node?.id }
        }

    /** One page of the anime AniList's users recommend for [id], best rated first. */
    public suspend fun recommendations(
        id: Int,
        page: Int = 1,
        perPage: Int = DEFAULT_PER_PAGE,
    ): AniListResult<RecommendationsPage> =
        fetch(AnimeRecommendationsQuery(id = id, page = page, perPage = perPage)) { data ->
            data.Media?.let { media ->
                RecommendationsPage(
                    show = AnimeTitle(romaji = media.title?.romaji, english = media.title?.english, native = media.title?.native),
                    page =
                        AnimePage(
                            items =
                                media.recommendations
                                    ?.nodes
                                    .orEmpty()
                                    .mapNotNull { node ->
                                        node
                                            ?.mediaRecommendation
                                            ?.takeIf { it.isAdult != true }
                                            ?.animeCardFields
                                            ?.toCard()
                                    },
                            hasNextPage = media.recommendations?.pageInfo?.hasNextPage == true,
                        ),
                )
            }
        }

    /** What the studio [id] made, its best known first. */
    public suspend fun studioAnime(
        id: Int,
        perPage: Int = DEFAULT_PER_PAGE,
    ): AniListResult<List<AnimeCard>> =
        fetch(StudioAnimeQuery(id = id, perPage = perPage)) { data ->
            data.Studio
                ?.media
                ?.nodes
                .orEmpty()
                .filterNotNull()
                .filter { it.type == MediaType.ANIME && it.isAdult != true }
                .map { it.animeCardFields.toCard() }
        }

    /** Which of [ids], 50 at most, the signed-in user has watched, or null when signed out or when AniList doesn't say. */
    public suspend fun completed(ids: List<Int>): Set<Int>? {
        if (token() == null) return null
        val answer =
            fetch(AnimeOnListQuery(ids = ids)) { data ->
                data.Page
                    ?.media
                    .orEmpty()
                    .filterNotNull()
                    .filter { it.mediaListEntry?.status == MediaListStatus.COMPLETED }
                    .mapTo(mutableSetOf()) { it.id }
            }
        return (answer as? AniListResult.Success)?.value
    }

    public suspend fun details(id: Int): AniListResult<AnimeDetails> =
        fetch(AnimeDetailsQuery(id = id), keep = true, fallback = { backup?.details(id) }) { data ->
            data.Media?.let { media ->
                AnimeDetails(
                    card = media.animeCardFields.toCard(),
                    description = media.description,
                    status = media.status?.rawValue,
                    episodeMinutes = media.duration,
                    genres = media.genres.orEmpty().filterNotNull(),
                    studioId =
                        media.studios
                            ?.nodes
                            ?.firstOrNull { it != null }
                            ?.id,
                    studios =
                        media.studios
                            ?.nodes
                            .orEmpty()
                            .mapNotNull { it?.name },
                    nextEpisode = media.nextAiringEpisode?.let { NextEpisode(it.episode, it.airingAt.toLong()) },
                    related =
                        media.relations
                            ?.edges
                            .orEmpty()
                            .mapNotNull { it?.toRelated() }
                            .sortedBy { it.relation },
                    recommendations =
                        media.recommendations
                            ?.nodes
                            .orEmpty()
                            .mapNotNull { node ->
                                node
                                    ?.mediaRecommendation
                                    ?.takeIf { it.isAdult != true }
                                    ?.animeCardFields
                                    ?.toCard()
                            },
                    moreRecommendations = media.recommendations?.pageInfo?.hasNextPage == true,
                    malId = media.idMal,
                    startDate =
                        media.startDate?.let { date ->
                            val (year, month, day) = Triple(date.year, date.month, date.day)
                            if (year != null && month != null && day != null) AirDate(year, month, day) else null
                        },
                    airingAt =
                        media.airingSchedule
                            ?.nodes
                            .orEmpty()
                            .filterNotNull()
                            .associate { it.episode to it.airingAt.toLong() },
                    source = media.source?.rawValue,
                    characters =
                        media.characters
                            ?.edges
                            .orEmpty()
                            .mapNotNull { it?.toCharacter() },
                )
            }
        }

    /**
     * Every episode airing after [from] and before [to], in epoch seconds, with its show's titles. AniList gives 50 a
     * page, so a week takes a few requests. Any failed page fails the whole answer.
     */
    public suspend fun airing(
        from: Long,
        to: Long,
    ): AniListResult<List<AiringEpisode>> {
        val episodes = mutableListOf<AiringEpisode>()
        for (page in 1..MAX_AIRING_PAGES) {
            val result =
                fetch(AiringWeekQuery(page = page, from = from.toInt(), to = to.toInt())) { data ->
                    data.Page?.let { result ->
                        val found =
                            result.airingSchedules.orEmpty().mapNotNull { airing ->
                                val media = airing?.media ?: return@mapNotNull null
                                AiringEpisode(
                                    id = media.id,
                                    title =
                                        AnimeTitle(
                                            romaji = media.title?.romaji,
                                            english = media.title?.english,
                                            native = media.title?.native,
                                        ),
                                    synonyms = media.synonyms.orEmpty().filterNotNull(),
                                    episode = airing.episode,
                                )
                            }
                        found to (result.pageInfo?.hasNextPage == true)
                    }
                }
            when (result) {
                is AniListResult.Failure -> {
                    return result
                }

                is AniListResult.Success -> {
                    episodes += result.value.first
                    if (!result.value.second) break
                }
            }
        }
        return AniListResult.Success(episodes)
    }

    private suspend fun browse(
        page: Int,
        perPage: Int,
        sort: MediaSort,
        season: MediaSeason? = null,
        seasonYear: Int? = null,
        genre: String? = null,
        filter: GenreFilter = GenreFilter.NONE,
    ): AniListResult<AnimePage> {
        val query =
            BrowseAnimeQuery(
                page = page,
                perPage = perPage,
                sort = Optional.present(listOf(sort)),
                season = Optional.presentIfNotNull(season),
                seasonYear = Optional.presentIfNotNull(seasonYear),
                genre = Optional.presentIfNotNull(genre),
                formatIn = Optional.presentIfNotNull(filter.formats?.map { MediaFormat.safeValueOf(it.name) }),
                statusNot = statusNot(),
            )
        val fallback: suspend () -> AnimePage? = {
            val unreleased = showUnreleased()
            when {
                genre != null -> backup?.genre(genre, page, perPage, unreleased, filter)
                seasonYear != null -> backup?.season(seasonYear, page, perPage, unreleased)
                sort == MediaSort.TRENDING_DESC -> backup?.trending(page, perPage, unreleased)
                else -> backup?.popular(page, perPage, unreleased)
            }
        }
        // Home and Discover show each list's first page. There are too many filters to keep a page for each.
        return fetch(query, keep = page == 1 && filter.isEmpty, fallback = fallback) { data ->
            data.Page?.let { result ->
                AnimePage(
                    items = result.media.orEmpty().mapNotNull { it?.animeCardFields?.toCard() },
                    hasNextPage = result.pageInfo?.hasNextPage == true,
                )
            }
        }
    }

    private val SearchFilter.formats: List<MediaFormat>?
        get() =
            when (this) {
                SearchFilter.TV -> listOf(MediaFormat.TV, MediaFormat.TV_SHORT)
                SearchFilter.MOVIES -> listOf(MediaFormat.MOVIE)
                SearchFilter.ALL, SearchFilter.AIRING -> null
            }

    private fun statusNot(): Optional<MediaStatus?> =
        if (showUnreleased()) Optional.absent() else Optional.present(MediaStatus.NOT_YET_RELEASED)

    /**
     * Runs [query] and maps its data, or explains why there's nothing to map. A [keep] query saves each good answer, and
     * gives the saved one back when AniList fails while the TV is online. Without one, [fallback] answers from the backup
     * copy, if it can.
     */
    private suspend fun <D : Query.Data, T : Any> fetch(
        query: Query<D>,
        keep: Boolean = false,
        fallback: (suspend () -> T?)? = null,
        map: (D) -> T?,
    ): AniListResult<T> {
        if (!isOnline()) return AniListResult.Failure(AniListError.Network("No connection"))
        val response = send(query)
        val data = response.data.takeIf { response.exception == null }
        val value = data?.let(map)
        val store = saved?.takeIf { keep }
        if (value != null) {
            store?.write(query.savedKey(), query.savedJson(data))
            return AniListResult.Success(value)
        }
        val failure = response.exception?.toAniListError() ?: AniListError.Unexpected(response.errors?.firstOrNull()?.message)
        val kept = store?.read(query.savedKey())?.let { query.parseSaved(it) }?.let(map) ?: fallback?.invoke()
        return if (kept != null) AniListResult.Success(kept, saved = true) else AniListResult.Failure(failure)
    }

    /**
     * Sends [query] with the signed-in user's token, if any, and once more without it if AniList refuses the token. A
     * refused token isn't sent again. Signing the TV out is left to the account calls (ADR 0047).
     */
    private suspend fun <D : Query.Data> send(query: Query<D>): ApolloResponse<D> {
        val token = token()?.takeIf { it != refusedToken } ?: return execute(query).first
        val (response, refused) = execute(query, token)
        if (!refused) return response
        refusedToken = token
        return execute(query).first
    }

    /** Sends [query], with [token] if given, and says whether AniList refused it for the token. */
    private suspend fun <D : Query.Data> execute(
        query: Query<D>,
        token: String? = null,
    ): Pair<ApolloResponse<D>, Boolean> {
        val call = apollo.query(query)
        token?.let { call.addHttpHeader("Authorization", "Bearer $it") }
        val response = call.execute()
        // The error body is read once, here, and always closed.
        val error = response.exception as? ApolloHttpException ?: return response to false
        val body = error.body?.use { runCatching { it.readUtf8() }.getOrNull() }
        val refused = error.statusCode in REFUSED_TOKEN || (error.statusCode == 400 && body?.contains(INVALID_TOKEN) == true)
        return response to refused
    }

    private companion object {
        const val ANILIST_URL = "https://graphql.anilist.co"

        // AniList refuses a token with one of these, or a 400 saying so, as the account calls read them (ADR 0047).
        val REFUSED_TOKEN = setOf(401, 403)
        const val INVALID_TOKEN = "Invalid token"
        const val DEFAULT_PER_PAGE = 20

        // 500 episodes, far more than a week has.
        const val MAX_AIRING_PAGES = 10
        val seriesRelations = listOf(MediaRelation.PARENT, MediaRelation.PREQUEL, MediaRelation.SEQUEL, MediaRelation.ALTERNATIVE)
    }
}

internal fun ApolloException.toAniListError(): AniListError =
    when (this) {
        is ApolloHttpException -> {
            if (statusCode == 429) AniListError.RateLimited(retryAfter(headers)) else AniListError.Http(statusCode)
        }

        is ApolloNetworkException -> {
            AniListError.Network(message)
        }

        else -> {
            AniListError.Unexpected(message)
        }
    }

/** AniList sends Retry-After in seconds. Its docs say a rate-limited client waits a minute. */
private fun retryAfter(headers: List<HttpHeader>): Duration =
    headers
        .firstOrNull { it.name.equals("Retry-After", ignoreCase = true) }
        ?.value
        ?.trim()
        ?.toLongOrNull()
        ?.seconds ?: 1.minutes

/** An anime in the franchise, or null for one Details doesn't list, such as the manga or a music video. */
private fun AnimeDetailsQuery.Edge.toRelated(): RelatedAnime? {
    val node = node ?: return null
    if (node.type != MediaType.ANIME || node.isAdult == true) return null
    val relation = Relation.entries.firstOrNull { it.name == relationType?.rawValue } ?: return null
    return RelatedAnime(node.animeCardFields.toCard(), relation)
}

private fun AnimeCardFields.toCard(): AnimeCard =
    AnimeCard(
        id = id,
        title = AnimeTitle(romaji = title?.romaji, english = title?.english, native = title?.native),
        coverImageUrl = coverImage?.extraLarge,
        coverColor = coverImage?.color,
        bannerImageUrl = bannerImage,
        format = format?.rawValue,
        episodes = episodes,
        averageScore = averageScore,
        season = AnimeSeason.entries.firstOrNull { it.name == season?.rawValue },
        seasonYear = seasonYear,
        // AniList's CountryCode scalar arrives as a plain string.
        country = countryOfOrigin as? String,
        genres = genres.orEmpty().filterNotNull(),
        description = description,
    )

/** Null for one AniList has no name for, and for one only in the background. */
private fun AnimeDetailsQuery.Edge1.toCharacter(): ShowCharacter? {
    if (role == null || role == CharacterRole.BACKGROUND) return null
    val name = node?.name?.full ?: return null
    return ShowCharacter(node.id, name, node.image?.large, main = role == CharacterRole.MAIN)
}

/** Where [this] query's answer is saved: its name, its document's hash and its variables. */
private fun Query<*>.savedKey(): String = "${name()}:${id()}:${variablesJson(CustomScalarAdapters.Empty)}"

/** The answer [this] query would get, as AniList sends it, with only its data. */
private fun <D : Query.Data> Query<D>.savedJson(data: D): String {
    val buffer = Buffer()
    composeJsonResponse(BufferedSinkJsonWriter(buffer), data, CustomScalarAdapters.Empty)
    return buffer.readUtf8()
}

/** The data in a saved answer, or null if it no longer reads, such as after the query changed. */
private fun <D : Query.Data> Query<D>.parseSaved(json: String): D? {
    val response = parseResponse(BufferedSourceJsonReader(Buffer().writeUtf8(json)))
    return response.data.takeIf { response.exception == null }
}

private fun AnimeCardsQuery.Medium.toAiredCard(): AiredCard =
    AiredCard(animeCardFields.toCard(), airedEpisodes(animeCardFields.episodes, nextAiringEpisode?.episode))

/** The banner of the first of each genre's shows that has one and isn't another genre's picture already. */
private fun onePictureEach(shows: Map<String, List<GenrePictureFields?>?>): Map<String, String> {
    val taken = mutableSetOf<Int>()
    return buildMap {
        shows.forEach { (genre, media) ->
            val (id, picture) =
                media.orEmpty().firstNotNullOfOrNull { show -> show?.bannerImage?.takeIf { show.id !in taken }?.let { show.id to it } }
                    ?: return@forEach
            taken += id
            put(genre, picture)
        }
    }
}
