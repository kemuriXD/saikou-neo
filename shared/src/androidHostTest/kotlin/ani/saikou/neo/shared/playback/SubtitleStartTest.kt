package ani.saikou.neo.shared.playback

import ani.saikou.neo.extension.api.SubtitleFormat
import ani.saikou.neo.extension.api.SubtitleTrack
import ani.saikou.neo.shared.settings.SubtitleLanguage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private fun track(
    label: String,
    language: String? = null,
) = SubtitleTrack("https://example.com/$label.vtt", language, label, SubtitleFormat.Vtt)

class SubtitleStartTest {
    private val forcedFirst =
        listOf(
            track("English (Forced)", "en"),
            track("English", "en"),
            track("English (SDH)", "en"),
            track("Spanish (Forced)", "es"),
            track("Spanish", "es"),
            track("Portuguese (Brazil)", "pt"),
        )

    @Test
    fun aFullTrackComesBeforeAForcedOneListedFirst() {
        assertEquals(1, forcedFirst.startingSubtitle(SubtitleLanguage.SERVER))
    }

    @Test
    fun withNoForcedTrackTheFirstStillStarts() {
        assertEquals(0, forcedFirst.drop(1).startingSubtitle(SubtitleLanguage.SERVER))
    }

    @Test
    fun aForcedTrackStartsWhenItsTheOnlyOneInItsLanguage() {
        val tracks = listOf(track("English (Forced)", "en"), track("Spanish", "es"))

        assertEquals(0, tracks.startingSubtitle(SubtitleLanguage.SERVER))
        assertEquals(0, tracks.startingSubtitle(SubtitleLanguage.ENGLISH))
    }

    @Test
    fun signsAndSongsCountAsForced() {
        val tracks = listOf(track("English [Signs & Songs]"), track("English"))

        assertEquals(1, tracks.startingSubtitle(SubtitleLanguage.SERVER))
    }

    @Test
    fun thePreferredLanguageStartsWhenTheServerHasIt() {
        assertEquals(4, forcedFirst.startingSubtitle(SubtitleLanguage.SPANISH))
        assertEquals(5, forcedFirst.startingSubtitle(SubtitleLanguage.PORTUGUESE))
    }

    @Test
    fun aLabelNamesTheLanguageWhenTheCodeIsMissing() {
        val tracks = listOf(track("English"), track("Français"), track("French"))

        assertEquals(2, tracks.startingSubtitle(SubtitleLanguage.FRENCH))
    }

    @Test
    fun aRegionalCodeMatchesItsLanguage() {
        val tracks = listOf(track("English", "en"), track("Português", "pt-BR"))

        assertEquals(1, tracks.startingSubtitle(SubtitleLanguage.PORTUGUESE))
    }

    @Test
    fun withoutTheLanguageTheServersFirstLanguageStarts() {
        assertEquals(1, forcedFirst.startingSubtitle(SubtitleLanguage.GERMAN))
    }

    @Test
    fun noTracksStartNothing() {
        assertNull(emptyList<SubtitleTrack>().startingSubtitle(SubtitleLanguage.ENGLISH))
    }
}
