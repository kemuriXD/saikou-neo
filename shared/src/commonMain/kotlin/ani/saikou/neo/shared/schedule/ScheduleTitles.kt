package ani.saikou.neo.shared.schedule

import ani.saikou.neo.shared.catalogue.AiringEpisode
import ani.saikou.neo.shared.catalogue.AnimeTitle
import ani.saikou.neo.shared.catalogue.TimetableEpisode

/**
 * AniList's title for each timetable show it can be sure of, by route, so Schedule names shows the way Home and Details
 * do. A show with a saved AniList match takes that show's title. Any other show takes the title of the one show airing
 * this week whose title or synonym matches one of its names, ignoring case, spaces and punctuation; when several do, the
 * one airing the same episode. A title match is only for showing, so it's never saved. [savedId] blocks.
 */
internal fun aniListTitles(
    episodes: List<TimetableEpisode>,
    airing: List<AiringEpisode>,
    savedId: (route: String) -> Int?,
): Map<String, AnimeTitle> {
    val shows = airing.groupBy { it.id }
    val byName = mutableMapOf<String, MutableSet<Int>>()
    for (show in airing) {
        (listOf(show.title.english, show.title.romaji) + show.synonyms).forEach { name ->
            name?.nameKey()?.let { byName.getOrPut(it) { mutableSetOf() } += show.id }
        }
    }
    return episodes
        .groupBy { it.route }
        .mapNotNull { (route, releases) ->
            val saved = savedId(route)
            // A saved match that isn't airing this week means AniList's title for it isn't known, so no other show's will do.
            val id = if (saved != null) saved.takeIf { it in shows } else titleMatch(releases, byName, shows)
            id?.let { route to shows.getValue(it).first().title }
        }.toMap()
}

/** The one show [releases]' names point to, or null when none or several do and the episode doesn't settle it. */
private fun titleMatch(
    releases: List<TimetableEpisode>,
    byName: Map<String, Set<Int>>,
    shows: Map<Int, List<AiringEpisode>>,
): Int? {
    val first = releases.first()
    val matches = listOf(first.english, first.romaji, first.title).mapNotNull { name -> name?.nameKey()?.let { byName[it] } }
    // A name only one show has is surer than a name several share, such as a short nickname.
    matches
        .filter { it.size == 1 }
        .map { it.single() }
        .distinct()
        .let { if (it.isNotEmpty()) return it.singleOrNull() }
    val episodes = releases.mapNotNull { it.episodeNumber }.toSet()
    return matches
        .flatten()
        .distinct()
        .filter { id -> shows.getValue(id).any { it.episode in episodes } }
        .singleOrNull()
}

private fun String.nameKey(): String? = filter { it.isLetterOrDigit() }.lowercase().ifEmpty { null }
