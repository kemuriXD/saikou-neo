package ani.saikou.neo.shared.playback

import ani.saikou.neo.shared.details.parseSynopsis

/**
 * What the player says the episode is about after a long pause (ADR 0079): the episode's own synopsis from Details'
 * list, or a film's own when its list has none. A series' synopsis would tell nothing of the episode, so it shows none.
 */
public fun PlayRequest.pausedSynopsis(): String? {
    val list = episodes
    list
        ?.episodes
        ?.firstOrNull { it.number == episode }
        ?.synopsis
        ?.let { return it }
    return if (list?.film == true) parseSynopsis(show.description).story else null
}
