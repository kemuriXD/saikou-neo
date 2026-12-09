package ani.saikou.neo.shared.playback

import ani.saikou.neo.extension.api.SubtitleTrack
import ani.saikou.neo.shared.settings.SubtitleLanguage

// Words in a label that mark a track with only signs and songs on it.
private val SignsOnly = setOf("forced", "signs")

/**
 * Where the track an episode starts on is in these subtitles: one in [language] if the server has it, else one in the
 * language of the server's first track. A full track comes before a forced, signs-only one, which starts only when
 * it's the only one in that language. Null when there are none.
 */
public fun List<SubtitleTrack>.startingSubtitle(language: SubtitleLanguage): Int? {
    val first = firstOrNull() ?: return null
    val firstLanguage = SubtitleLanguage.entries.firstOrNull { it.matches(first.language, first.label) }
    val wanted =
        indices.filter { language.matches(this[it].language, this[it].label) }.ifEmpty {
            indices.filter { index ->
                val track = this[index]
                when {
                    firstLanguage != null -> firstLanguage.matches(track.language, track.label)
                    else -> index == 0 || (first.language != null && track.language == first.language)
                }
            }
        }
    return wanted.firstOrNull { !this[it].signsOnly() } ?: wanted.first()
}

private fun SubtitleTrack.signsOnly() = label.lowercase().split(Regex("[^\\p{L}]+")).any { it in SignsOnly }
