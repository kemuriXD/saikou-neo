package ani.saikou.neo.tv.details

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import ani.saikou.neo.shared.catalogue.AnimeTitle
import ani.saikou.neo.shared.catalogue.Relation
import ani.saikou.neo.shared.details.ChiakiStep
import ani.saikou.neo.shared.details.DetailsState
import ani.saikou.neo.tv.home.card
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Watch order's two lists, Chiaki's and AniList's, and the pills between them (ADR 0088). */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WatchOrderListsTest : DetailsScreenTestBase() {
    // Chiaki's series: a prequel, this show (7), a recap AniList doesn't have, then a film.
    private val recap =
        card(-40).copy(title = AnimeTitle("Show 7 Recap", null, null), coverColor = null, format = "SPECIAL", episodes = 1)
    private val series =
        listOf(
            ChiakiStep(card(8), optional = false, openable = true, here = false, relation = Relation.PREQUEL),
            ChiakiStep(card(7), optional = false, openable = true, here = true),
            ChiakiStep(recap, optional = true, openable = false, here = false),
            ChiakiStep(card(12).copy(format = "MOVIE"), optional = false, openable = true, here = false),
        )

    /** Details with its Watch order tab chosen, and focus on the tab. */
    private fun showWatchOrder(
        state: DetailsState,
        onOpen: (Int) -> Unit = {},
    ) {
        show(state, onOpen = onOpen)
        press(Key.DirectionDown)
        repeat(2) { press(Key.DirectionRight) }
    }

    @Test
    fun chiakisListOpensFirstWithBothPills() {
        showWatchOrder(DetailsState.Loaded(franchise, chiaki = series))

        compose.onNodeWithTag(watchOrderListTag(WatchOrderList.CHIAKI)).assertIsSelected()
        compose.onNodeWithTag(watchOrderListTag(WatchOrderList.ANILIST)).assertIsNotSelected()
        compose.onNodeWithText("Everything in the series by air date, recaps and shorts included.").assertExists()
        compose.onNodeWithText("4 entries").assertExists()
        compose.onNodeWithTag(watchOrderTag(12)).assertExists()
    }

    @Test
    fun chiakisStepsSayHowTheyAreRelated() {
        showWatchOrder(DetailsState.Loaded(franchise, chiaki = series))

        compose.onNodeWithText("Prequel").assertExists()
    }

    @Test
    fun aRecapSaysItIsOptional() {
        showWatchOrder(DetailsState.Loaded(franchise, chiaki = series))

        compose.onNodeWithText("Special · 1 ep · optional").assertExists()
    }

    @Test
    fun rightOnThePillsSwitchesToAniListsListAndDownLandsAfterThisShow() {
        showWatchOrder(DetailsState.Loaded(franchise, chiaki = series))

        press(Key.DirectionDown)
        compose.onNodeWithTag(watchOrderListTag(WatchOrderList.CHIAKI)).assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithTag(watchOrderListTag(WatchOrderList.ANILIST)).assertIsSelected()
        compose.onNodeWithText("Release order from relations. It only lists what AniList links to this show.").assertExists()
        compose.onNodeWithTag(watchOrderTag(12)).assertDoesNotExist()

        press(Key.DirectionDown)
        // The film after this show in AniList's order.
        compose.onNodeWithTag(watchOrderTag(9)).assertIsFocused()
        compose.onNodeWithText("3 of 3").assertExists()
    }

    @Test
    fun downFromThePillsLandsOnTheStepAfterThisShowInChiakisList() {
        var opened: Int? = null
        showWatchOrder(DetailsState.Loaded(franchise, chiaki = series), onOpen = { opened = it })

        press(Key.DirectionDown)
        press(Key.DirectionDown)

        compose.onNodeWithTag(watchOrderTag(-40)).assertIsFocused()
        // AniList doesn't have the recap, so there's nothing to open.
        press(Key.DirectionCenter)
        assertEquals(null, opened)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(12, opened)
    }

    @Test
    fun withoutChiakiThereAreNoPills() {
        showWatchOrder(DetailsState.Loaded(franchise))

        compose.onNodeWithTag(watchOrderListTag(WatchOrderList.CHIAKI)).assertDoesNotExist()
        compose.onNodeWithText("3 entries").assertExists()
    }
}
