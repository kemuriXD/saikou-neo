package ani.saikou.neo.tv.details

import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso
import androidx.tv.material3.Text
import ani.saikou.neo.shared.catalogue.AirDate
import ani.saikou.neo.shared.catalogue.AniZipEpisode
import ani.saikou.neo.shared.catalogue.AniZipEpisodes
import ani.saikou.neo.shared.catalogue.AnimeDetails
import ani.saikou.neo.shared.catalogue.AnimeSeason
import ani.saikou.neo.shared.catalogue.RelatedAnime
import ani.saikou.neo.shared.catalogue.Relation
import ani.saikou.neo.shared.details.DetailsState
import ani.saikou.neo.tv.NeoNavigation
import ani.saikou.neo.tv.home.HomeScreen
import ani.saikou.neo.tv.home.card
import ani.saikou.neo.tv.home.loaded
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.fakeImages
import ani.saikou.neo.tv.ui.fakeImagesNeverArrive
import ani.saikou.neo.tv.ui.forgetFakeImages
import kotlinx.coroutines.Deferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule

/** What the Details screen tests share. They are two classes so that test forks can split them. */
@OptIn(ExperimentalTestApi::class)
abstract class DetailsScreenTestBase {
    protected val hidden = SemanticsMatcher.keyIsDefined(SemanticsProperties.HideFromAccessibility)
    protected val today = AirDate(2026, 10, 26)

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    protected fun show(
        state: DetailsState,
        onOpen: (Int) -> Unit = {},
        onRecommendations: () -> Unit = {},
    ) {
        compose.setContent { NeoTheme { DetailsScreen(state, onOpen = onOpen, onRecommendations = onRecommendations) } }
    }

    /** Inside the app's navigation, opened from Home, as on the TV. */
    protected fun showFromHome(state: DetailsState) {
        compose.setContent {
            NeoTheme {
                NeoNavigation(
                    home = { openDetails, _ -> HomeScreen(loaded, onOpen = openDetails) },
                    seeMore = { _, _ -> },
                    details = { _, openDetails, openRecommendations, _, _ ->
                        DetailsScreen(state, onOpen = openDetails, onRecommendations = { openRecommendations(7) })
                    },
                    recommendations = { _, _ -> Text("All the recommendations") },
                )
            }
        }
        press(Key.DirectionCenter)
        compose.waitForIdle()
    }

    protected fun press(key: Key) = compose.onRoot().performKeyInput { pressKey(key) }

    protected fun back() {
        compose.waitForIdle()
        // Through the window, as the remote's Back key arrives.
        Espresso.pressBack()
        compose.waitForIdle()
    }

    // Keys sent together arrive before the screen redraws, as when the remote is quick.

    /** From the main button, to the Episodes tab and into the list. */
    protected fun toTheEpisodes() {
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        compose.waitForIdle()
        press(Key.DirectionDown)
    }

    protected fun pressQuickly(keys: List<Key>) = compose.onRoot().performKeyInput { keys.forEach { pressKey(it) } }

    /** The test tag of whatever has focus, or null when nothing has. */
    protected fun focusedTag(): String? =
        compose
            .onAllNodes(isFocused())
            .fetchSemanticsNodes()
            .firstNotNullOfOrNull { it.config.getOrNull(SemanticsProperties.TestTag) }

    /** The title block sits on the tabs, so the buttons end 16 dp above them however tall the title is. */
    protected fun assertButtonsSitOverTheTabs() {
        val button = compose.onNodeWithTag(DETAILS_MAIN_BUTTON_TAG).getUnclippedBoundsInRoot()
        assertEquals(302f, button.bottom.value, 0.01f)
    }

    /** Details with its Episodes tab chosen, and focus on the tab. */
    protected fun showEpisodes(state: DetailsState) {
        show(state)
        press(Key.DirectionDown)
        press(Key.DirectionRight)
    }

    protected fun imagesAre(
        width: Int,
        height: Int,
        color: Int = Color.TRANSPARENT,
        ready: Deferred<Unit>? = null,
    ) = fakeImages(compose.activity, width, height, color, ready)

    protected fun imagesNeverArrive() = fakeImagesNeverArrive(compose.activity)

    @After
    fun forgetImages() = forgetFakeImages()

    protected companion object {
        const val LOGO = "https://logos.test/logo.png"

        // Built from details, which comes later in this object.
        val franchise
            get() =
                details.copy(
                    related =
                        listOf(
                            RelatedAnime(card(8).copy(seasonYear = 2025), Relation.PREQUEL),
                            RelatedAnime(card(9).copy(format = "MOVIE"), Relation.SIDE_STORY),
                        ),
                )

        // Every tab, so the Recommendations tab sits up and to the right of the synopsis, as on the TV.
        val everything
            get() = franchise.copy(recommendations = listOf(card(10), card(11)), moreRecommendations = true)

        val recommended
            get() = details.copy(recommendations = listOf(card(10), card(11)), moreRecommendations = true)

        val deathNote =
            AniZipEpisodes(
                listOf(AniZipEpisode(1, "Rebirth", "A notebook falls from the sky.", null, AirDate(2006, 10, 4), 23)),
                emptyList(),
            )

        val details =
            AnimeDetails(
                card = card(7).copy(averageScore = 85, season = AnimeSeason.FALL),
                description =
                    "Maomao returns to the <i>pleasure district</i>.\n<br><br>\nOne day, she senses an anomaly." +
                        "<br><br><i>Note: Streamed early.</i><br><br>(Source: Crunchyroll)",
                status = "RELEASING",
                episodeMinutes = 24,
                genres = listOf("Drama", "Mystery"),
                studios = listOf("OLM"),
                nextEpisode = null,
            )
    }
}
