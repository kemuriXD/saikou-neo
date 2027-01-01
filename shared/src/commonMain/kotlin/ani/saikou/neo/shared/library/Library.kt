package ani.saikou.neo.shared.library

import ani.saikou.neo.shared.account.AniListToken
import ani.saikou.neo.shared.account.EntryDate
import ani.saikou.neo.shared.account.ListStatus
import ani.saikou.neo.shared.catalogue.AniListResult
import ani.saikou.neo.shared.catalogue.AnimeTitle
import ani.saikou.neo.shared.catalogue.preferred
import kotlin.math.abs

/** The lists Library shows, in its order. */
public enum class LibraryList {
    WATCHING,
    PLANNING,
    COMPLETED,
    PAUSED,
    DROPPED,
    REWATCHING,
}

/** Which shows of a list are shown. */
public enum class LibraryFilter {
    ALL,

    /** Shows still coming out. */
    AIRING,

    /** Shows with an aired episode not watched yet. */
    NEW_EPISODE,
}

/** How a list is ordered. */
public enum class LibrarySort {
    /** The entry changed last first. */
    LAST_WATCHED,

    /** A to Z by the title the app shows. */
    TITLE,

    /** Highest score first. */
    SCORE,

    /** Most episodes watched first. */
    PROGRESS,
}

/** The list, filter and sort picked in Library. They're kept, so they're still picked after a restart. */
public data class LibraryChoice(
    val list: LibraryList = LibraryList.WATCHING,
    val filter: LibraryFilter = LibraryFilter.ALL,
    val sort: LibrarySort = LibrarySort.LAST_WATCHED,
)

/** Where the Library choice is kept. */
public interface LibraryChoices {
    /** The saved choice, or null before one was saved. */
    public suspend fun libraryChoice(): LibraryChoice?

    public suspend fun saveLibraryChoice(choice: LibraryChoice)
}

/** How the user scores shows on AniList, so a score shows the way they set it. */
public enum class ScoreFormat {
    POINT_100,
    POINT_10_DECIMAL,
    POINT_10,
    POINT_5,
    POINT_3,
    ;

    /** The highest score in this format. */
    public val max: Double
        get() =
            when (this) {
                POINT_100 -> 100.0
                POINT_10_DECIMAL, POINT_10 -> 10.0
                POINT_5 -> 5.0
                POINT_3 -> 3.0
            }

    /** How far one press moves the score. */
    public val step: Double
        get() = if (this == POINT_10_DECIMAL) 0.1 else 1.0

    /** [score] moved [presses] steps up, or down when negative, within 0 and [max]. */
    public fun moved(
        score: Double,
        presses: Int,
    ): Double = (kotlin.math.round((score + presses * step) * 10) / 10).coerceIn(0.0, max)

    /** [score] in this format as AniList's 0 to 100 score, which is what it's saved as. */
    public fun toRaw(score: Double): Int =
        when (this) {
            POINT_100 -> score.toInt()
            POINT_10_DECIMAL, POINT_10 -> kotlin.math.round(score * 10).toInt()
            POINT_5 -> score.toInt() * 20
            POINT_3 -> THREE_POINT_RAW.getOrElse(score.toInt()) { 0 }
        }.coerceIn(0, 100)

    /** AniList's 0 to 100 score [raw] in this format. */
    public fun fromRaw(raw: Int): Double =
        when (this) {
            POINT_100 -> raw.toDouble()

            POINT_10_DECIMAL -> raw / 10.0

            POINT_10 -> kotlin.math.round(raw / 10.0)

            // Each is the one whose own 0 to 100 score is nearest, but a score is never shown as none.
            POINT_5, POINT_3 -> if (raw <= 0) 0.0 else (1..max.toInt()).minBy { kotlin.math.abs(toRaw(it.toDouble()) - raw) }.toDouble()
        }

    /** [score] as the user sees it on AniList, or null when it's 0, which means unscored. */
    public fun show(score: Double): String? =
        when {
            score <= 0.0 -> null
            this == POINT_10_DECIMAL -> (kotlin.math.round(score * 10) / 10).toString().let { if ('.' in it) it else "$it.0" }
            else -> score.toInt().toString()
        }
}

// AniList turns a smiley into these scores, the middle of each range it keeps.
private val THREE_POINT_RAW = listOf(0, 35, 60, 84)

/** The signed-in user as Library's banner shows them. */
public data class LibraryProfile(
    val id: Int,
    val name: String,
    val avatarUrl: String?,
    /** Their AniList banner. Many users have none. */
    val bannerUrl: String?,
    val scoreFormat: ScoreFormat,
    val episodesWatched: Int,
    val minutesWatched: Int,
) {
    /** Whole days of watching. */
    val daysWatched: Int
        get() = minutesWatched / MINUTES_PER_DAY
}

private const val MINUTES_PER_DAY = 1440

/** The rest of an entry, as the edit panel shows it: its dates, how many times it was watched again, and if it's private. */
public data class EntryDetails(
    val started: EntryDate? = null,
    val finished: EntryDate? = null,
    val rewatches: Int = 0,
    val private: Boolean = false,
)

/** A show on one of the user's lists. */
public data class LibraryShow(
    val id: Int,
    val title: AnimeTitle,
    val coverImageUrl: String?,
    val status: ListStatus,
    /** The last episode watched, or 0 before the first. */
    val progress: Int,
    /** The user's score in their [ScoreFormat], or 0 when unscored. */
    val score: Double,
    /** How many episodes the show has, where AniList knows. */
    val episodes: Int?,
    /** Whether new episodes are coming out: it's airing now, or it has a first episode date. */
    val airing: Boolean,
    /** The next episode to air, if one is set. */
    val nextEpisode: Int?,
    /** When [nextEpisode] airs, in seconds since 1970. */
    val nextAiringAt: Long?,
    /** When the entry last changed, in seconds since 1970, where AniList says. */
    val updatedAt: Long?,
    val details: EntryDetails = EntryDetails(),
) {
    val list: LibraryList
        get() =
            when (status) {
                ListStatus.WATCHING -> LibraryList.WATCHING
                ListStatus.PLANNING -> LibraryList.PLANNING
                ListStatus.COMPLETED -> LibraryList.COMPLETED
                ListStatus.PAUSED -> LibraryList.PAUSED
                ListStatus.DROPPED -> LibraryList.DROPPED
                ListStatus.REWATCHING -> LibraryList.REWATCHING
            }

    /** How many episodes before [nextEpisode] have aired and aren't watched yet. */
    val newEpisodes: Int
        get() = if (airing && nextEpisode != null) (nextEpisode - 1 - progress).coerceAtLeast(0) else 0

    val newEpisode: Boolean
        get() = newEpisodes > 0
}

/** Everything Library shows: the user and the shows on all their lists. */
public data class Library(
    val profile: LibraryProfile,
    val shows: List<LibraryShow>,
) {
    /** How many shows are on each list. */
    val counts: Map<LibraryList, Int>
        get() = LibraryList.entries.associateWith { list -> shows.count { it.list == list } }

    /** The shows [choice] picks, in its order. Ties go by title, then ID, so the order never jumps. */
    public fun shown(choice: LibraryChoice): List<LibraryShow> =
        shows
            .filter { it.list == choice.list }
            .filter {
                when (choice.filter) {
                    LibraryFilter.ALL -> true
                    LibraryFilter.AIRING -> it.airing
                    LibraryFilter.NEW_EPISODE -> it.newEpisode
                }
            }.sortedWith(order(choice.sort))

    private fun order(sort: LibrarySort): Comparator<LibraryShow> {
        val byTitle = compareBy<LibraryShow> { it.title.preferred()?.lowercase() ?: "" }.thenBy { it.id }
        return when (sort) {
            LibrarySort.LAST_WATCHED -> compareByDescending<LibraryShow> { it.updatedAt ?: Long.MIN_VALUE }.then(byTitle)
            LibrarySort.TITLE -> byTitle
            LibrarySort.SCORE -> compareByDescending<LibraryShow> { it.score }.then(byTitle)
            LibrarySort.PROGRESS -> compareByDescending<LibraryShow> { it.progress }.then(byTitle)
        }
    }
}

/** The AniList call Library makes with the signed-in user's token. */
public interface LibraryClient {
    /** The profile and every status list of [userId], the user [token] belongs to, in one request. */
    public suspend fun library(
        token: AniListToken,
        userId: Int,
    ): AniListResult<Library>
}
