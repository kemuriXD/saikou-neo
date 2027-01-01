package ani.saikou.neo.shared.details

import ani.saikou.neo.shared.catalogue.NextEpisode

/** The sections of Details, in the order their tabs come. */
public enum class DetailsSection {
    OVERVIEW,
    EPISODES,
    WATCH_ORDER,
    RECOMMENDATIONS,
}

/** The sections this show has something to show in. Overview is always first. */
public val DetailsState.Loaded.sections: List<DetailsSection>
    get() =
        listOfNotNull(
            DetailsSection.OVERVIEW,
            DetailsSection.EPISODES.takeIf { premiere != null || (episodes?.episodes?.size ?: episodeCount(details, null)) > 0 },
            // A watch order belongs to a franchise: the show and the anime AniList relates to it.
            DetailsSection.WATCH_ORDER.takeIf { details.related.isNotEmpty() },
            DetailsSection.RECOMMENDATIONS.takeIf { details.recommendations.isNotEmpty() },
        )

/** The first episode of a show that hasn't started, when AniList knows when that airs. */
public val DetailsState.Loaded.premiere: NextEpisode?
    get() = details.nextEpisode?.takeIf { notOut }

/**
 * Whether nothing of the show is out yet, so there's nothing to play, even when AniList already knows how many episodes
 * it will have. A saved copy doesn't say, as the show may have started since. Nor does one whose next episode isn't the
 * first, as AniList's status can lag behind.
 */
public val DetailsState.Loaded.notOut: Boolean
    get() = !saved && details.status == "NOT_YET_RELEASED" && (details.nextEpisode?.number ?: 1) == 1

/** How long is left until an episode airs, in whole [days], [hours] and [minutes]. */
public data class TimeLeft(
    val days: Int,
    val hours: Int,
    val minutes: Int,
)

/** From [now] until [at], both in epoch seconds, rounded up to a minute so it never says 0 before it airs. */
public fun timeLeft(
    at: Long,
    now: Long,
): TimeLeft {
    val minutes = ((at - now).coerceAtLeast(0) + 59) / 60
    return TimeLeft(days = (minutes / (24 * 60)).toInt(), hours = (minutes / 60 % 24).toInt(), minutes = (minutes % 60).toInt())
}
