package ani.saikou.neo.shared.details

import ani.saikou.neo.shared.catalogue.NextEpisode
import kotlin.time.Duration.Companion.days

// An episode is news until about when the next one is due.
private val NEW_FOR = 6.days

/** What Details says first about a show's episodes. */
public sealed interface EpisodeNews {
    /** [episode] came out in the last few days. [next] is the one after it, if AniList knows when it airs. */
    public data class OutNow(
        val episode: Int,
        val next: NextEpisode?,
    ) : EpisodeNews

    public data class Airs(
        val next: NextEpisode,
    ) : EpisodeNews

    /** The show has finished, and all [count] of its episodes are out. */
    public data class AllOut(
        val count: Int,
    ) : EpisodeNews
}

/**
 * The show's newest episode or its next one, [now] being in epoch seconds. Null for a film, and when AniList doesn't say.
 * A saved copy's schedule may be long past, so it only says whether the show has finished.
 */
public fun DetailsState.Loaded.episodeNews(now: Long): EpisodeNews? {
    if (details.card.format == "MOVIE") return null
    val next = details.nextEpisode?.takeUnless { saved }
    if (next == null) {
        val count = details.card.episodes ?: return null
        return EpisodeNews.AllOut(count).takeIf { details.status == "FINISHED" && count > 1 }
    }
    // AniList moves on to the episode after only some time after one airs.
    if (next.airingAtEpochSeconds <= now) return EpisodeNews.OutNow(next.number, next = null)
    val last = next.number - 1
    val lastAt = details.airingAt[last]
    return if (lastAt != null && now - lastAt in 0..NEW_FOR.inWholeSeconds) EpisodeNews.OutNow(last, next) else EpisodeNews.Airs(next)
}
