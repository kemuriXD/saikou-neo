package ani.saikou.neo.tv.details

import androidx.activity.compose.setContent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import ani.saikou.neo.shared.catalogue.AniZipEpisode
import ani.saikou.neo.shared.catalogue.AniZipEpisodes
import ani.saikou.neo.shared.catalogue.RelatedAnime
import ani.saikou.neo.shared.catalogue.Relation
import ani.saikou.neo.shared.details.DetailsState
import ani.saikou.neo.shared.details.episodeList
import ani.saikou.neo.tv.home.card
import ani.saikou.neo.tv.theme.NeoTheme
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The tools for a long episode list: seasons, the next entry and hidden spoilers. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DetailsScreenLongListTest : DetailsScreenTestBase() {
    private val sequel = RelatedAnime(card(8), Relation.SEQUEL)

    private fun seasonal(): DetailsState.Loaded {
        val show = details.copy(card = details.card.copy(episodes = 6))
        val episodes = (1..6).map { AniZipEpisode(it, "Title $it", "Summary $it", null, null, 24, season = if (it <= 3) 1 else 2) }
        return DetailsState.Loaded(show, episodes = episodeList(show, AniZipEpisodes(episodes, emptyList()), today))
    }

    @Test
    fun aShowInSeveralSeasonsPicksBetweenThem() {
        showEpisodes(seasonal())

        compose.onNodeWithText("Season 1").assertExists()
        compose.onNodeWithText("Season 2").assertExists()
        compose.onNodeWithTag(episodeTag(1)).assertExists()
        compose.onNodeWithTag(episodeTag(4)).assertDoesNotExist()
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        compose.waitForIdle()
        compose.onNodeWithText("Season 2").assertIsSelected()
    }

    @Test
    fun nextEntryOpensTheSequel() {
        var opened: Int? = null
        val state = seasonal().let { it.copy(details = it.details.copy(related = listOf(sequel))) }
        show(state, onOpen = { opened = it })
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionRight)

        compose.onNodeWithTag(NEXT_ENTRY_TAG).assert(hasText("Next entry"))
        press(Key.DirectionCenter)

        assertEquals(8, opened)
    }

    @Test
    fun noSequelMeansNoNextEntryButton() {
        showEpisodes(seasonal())

        compose.onNodeWithTag(NEXT_ENTRY_TAG).assertDoesNotExist()
    }

    @Test
    fun hiddenSpoilersLeaveOnlyTheEpisodeNumber() {
        compose.setContent { NeoTheme { DetailsScreen(seasonal(), hideSpoilers = true) } }
        press(Key.DirectionDown)
        press(Key.DirectionRight)

        compose.onNodeWithTag(episodeTag(1)).assert(hasText("Episode 1"))
        compose.onNodeWithText("Title 1", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Summary 1").assertDoesNotExist()
    }

    @Test
    fun spoilersShowByDefault() {
        showEpisodes(seasonal())

        compose.onNodeWithTag(episodeTag(1)).assert(hasText("Title 1"))
        compose.onNodeWithText("Summary 1").assertExists()
    }
}
