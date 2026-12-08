package ani.saikou.neo.shared.details

import ani.saikou.neo.shared.catalogue.AirDate
import ani.saikou.neo.shared.catalogue.AniZipEpisode
import ani.saikou.neo.shared.catalogue.AniZipEpisodes
import ani.saikou.neo.shared.catalogue.AniZipExtra
import ani.saikou.neo.shared.catalogue.AnimeDetails
import ani.saikou.neo.shared.catalogue.EpisodeKind
import ani.saikou.neo.shared.home.WatchProgress
import ani.saikou.neo.shared.home.upNext

private const val RANGE = 50

// A show of up to 100 episodes jumps a dozen at a time, about a cour each.
private const val SHORT_RANGE = 12
private const val SHORT_SERIES = 100

/** A show's episodes for its Episodes tab. They come from the catalogue, never from extensions. */
public data class EpisodeList(
    val count: Int,
    /** AniList doesn't say how many there will be, so [count] is how many are out so far. */
    val countSoFar: Boolean,
    val film: Boolean,
    /**
     * Every episode from 1 to [count], or only those out when upcoming ones are left out. One AniZip doesn't know has
     * only its number.
     */
    val episodes: List<AniZipEpisode>,
    /** A film's extras, such as its making-of. */
    val extras: List<AniZipExtra>,
    /** How many of [episodes] are out by today. One without an air date counts as out. */
    val aired: Int = count,
    /** MAL's filler and recap episodes by number. Empty until MAL answers, and for a show it doesn't know. */
    val kinds: Map<Int, EpisodeKind> = emptyMap(),
    /** The episodes that aren't out yet, by number, whether or not [episodes] lists them. */
    val upcoming: Set<Int> = emptySet(),
) {
    /** Whether [episode] isn't out yet, so its date says when it airs. One already out never does (#599). */
    public fun isUpcoming(episode: Int): Boolean = episode in upcoming

    /** Whether there's another episode to go to from the one playing. */
    val canSwitch: Boolean get() = episodes.size > 1
}

/**
 * How many episodes [details] has, from AniList: its total, or the episodes out before the next one airs. When AniList
 * knows neither, AniZip's episodes count.
 */
public fun episodeCount(
    details: AnimeDetails,
    aniZip: AniZipEpisodes?,
): Int =
    details.card.episodes
        ?: details.nextEpisode?.number?.minus(1)
        ?: aniZip?.episodes?.size
        ?: 0

/**
 * The Episodes tab's list: AniList's count, with whatever [aniZip] knows of each episode. AniList's airing schedule
 * gives the dates where it has them, since AniZip's can run days behind (#599), read on a clock [zoneOffsetSeconds]
 * ahead of UTC. Where AniZip has no length, AniList's fills in. A film takes AniList's start date where AniZip has
 * none. AniList's next episode and those after it haven't aired.
 * Without one, an episode dated after [today] hasn't. Unless [showUpcoming], the list leaves out the episodes that
 * haven't aired, though its count and how many have aired stay the same.
 */
public fun episodeList(
    details: AnimeDetails,
    aniZip: AniZipEpisodes?,
    today: AirDate,
    showUpcoming: Boolean = true,
    zoneOffsetSeconds: Int = 0,
): EpisodeList {
    val count = episodeCount(details, aniZip)
    val known = aniZip?.episodes.orEmpty().associateBy { it.number }
    val film = details.card.format == "MOVIE"
    val episodes =
        (1..count).map { number ->
            val episode = known[number] ?: AniZipEpisode(number, null, null, null, null, null)
            // A film's schedule has its first showing in Japan, which can fall the day before the release AniList lists.
            val airingAt = details.airingAt[number] ?: details.nextEpisode?.takeIf { it.number == number }?.airingAtEpochSeconds
            val scheduled = airingAt?.let { AirDate.at(it, zoneOffsetSeconds) }
            val airDate = if (film) episode.airDate ?: details.startDate ?: scheduled else scheduled ?: episode.airDate
            episode.copy(airDate = airDate, minutes = episode.minutes ?: details.episodeMinutes)
        }
    val (aired, upcoming) = episodes.partition { it.hasAired(today, details.nextEpisode?.number) }
    return EpisodeList(
        count = count,
        countSoFar = details.card.episodes == null,
        film = film,
        episodes = if (showUpcoming) episodes else aired,
        extras = if (film) aniZip?.extras.orEmpty() else emptyList(),
        aired = aired.size,
        upcoming = upcoming.map { it.number }.toSet(),
    )
}

// AniList knows which episode is next. AniZip's dates can be a day out, so they only count without it.
private fun AniZipEpisode.hasAired(
    today: AirDate,
    next: Int?,
): Boolean = if (next != null) number < next else airDate == null || airDate <= today

/**
 * Ranges to jump between: of 12, such as 1–12 and 13–22, for a show of up to 100 episodes, and of 50, such as 1–50 and
 * 51–100, for a longer one. A show that fits in one range has none. A few left over join the last range, as in
 * 151–201, rather than making a range of their own.
 */
public fun episodeRanges(count: Int): List<IntRange> {
    val size = if (count <= SHORT_SERIES) SHORT_RANGE else RANGE
    if (count <= size) return emptyList()
    val ranges = (1..count step size).map { it..minOf(it + size - 1, count) }
    val last = ranges.last()
    if (last.count() >= size / 2) return ranges
    return ranges.dropLast(2) + listOf(ranges[ranges.size - 2].first..last.last)
}

/** A run of episodes the Episodes tab jumps to: a [season] of a long show, or else one of [episodeRanges]. */
public data class EpisodeGroup(
    val range: IntRange,
    val season: Int?,
)

/**
 * What the Episodes tab's chips jump between. A show whose episodes sit in more than one season, as AniZip numbers
 * them, gets a group for each season. An episode without one, or in season 0, goes with the one before it. Any other
 * show gets [episodeRanges].
 */
public fun episodeGroups(list: EpisodeList): List<EpisodeGroup> {
    val episodes = list.episodes
    val seasons = episodes.mapNotNull { it.season?.takeIf { season -> season > 0 } }.distinct()
    if (seasons.size < 2) return episodeRanges(episodes.size).map { EpisodeGroup(it, season = null) }
    var current = seasons.first()
    val groups = mutableListOf<EpisodeGroup>()
    for (episode in episodes) {
        val season = episode.season?.takeIf { it > 0 } ?: current
        if (groups.isEmpty() || season != groups.last().season) {
            groups += EpisodeGroup(episode.number..episode.number, season)
        } else {
            groups[groups.lastIndex] = groups.last().copy(range = groups.last().range.first..episode.number)
        }
        current = season
    }
    return groups
}

/** How far this TV got in one episode. */
public sealed interface EpisodeMark {
    public data object Watched : EpisodeMark

    public data class InProgress(
        val progress: WatchProgress,
    ) : EpisodeMark
}

/**
 * Episodes before the one in progress count as watched, and so does that one once it's watched to the end. Those after
 * it aren't started.
 */
public fun WatchProgress.markFor(episode: Int): EpisodeMark? =
    when {
        episode < this.episode || (episode == this.episode && watchedToEnd) -> EpisodeMark.Watched
        episode == this.episode -> EpisodeMark.InProgress(this)
        else -> null
    }

/**
 * [episode]'s mark on Details (ADR 0052). With [aniList], the signed-in user's progress, it's watched up to there, and
 * this TV's place [onTv] adds only its part-watched episode past it, or every episode it got to when [thisTvCounts]
 * because watching here doesn't update AniList for the show (#722). Without, it's how far this TV got.
 */
public fun episodeMark(
    episode: Int,
    onTv: WatchProgress?,
    aniList: Int?,
    thisTvCounts: Boolean = false,
): EpisodeMark? =
    when {
        aniList == null -> onTv?.markFor(episode)
        episode <= aniList -> EpisodeMark.Watched
        thisTvCounts -> onTv?.markFor(episode)
        onTv?.resumeAtMs(episode) != null -> EpisodeMark.InProgress(onTv)
        else -> null
    }

/** What the player's episodes drawer says of one episode, besides its length and date. */
public sealed interface EpisodeLine {
    public data object Playing : EpisodeLine

    public data class Marked(
        val mark: EpisodeMark,
    ) : EpisodeLine

    public data class Kind(
        val kind: EpisodeKind,
    ) : EpisodeLine

    public data object Plain : EpisodeLine
}

/** The one [playing] says so. Otherwise, as in the Episodes tab, how far this TV got comes before filler or recap. */
public fun EpisodeList.lineFor(
    episode: Int,
    playing: Int,
    progress: WatchProgress?,
): EpisodeLine {
    if (episode == playing) return EpisodeLine.Playing
    progress?.markFor(episode)?.let { return EpisodeLine.Marked(it) }
    return kinds[episode]?.let { EpisodeLine.Kind(it) } ?: EpisodeLine.Plain
}

/**
 * The episode to watch next: the one in [progress], or the one after it once it's watched to the end, if that's listed.
 * Otherwise the first.
 */
public fun EpisodeList.nextToWatch(progress: WatchProgress?): Int? {
    val next = progress?.upNext(aired = null)?.episode
    return episodes.firstOrNull { it.number == next }?.number ?: episodes.firstOrNull()?.number
}
