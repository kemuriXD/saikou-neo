package ani.saikou.neo.phone

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ani.saikou.neo.phone.theme.PhoneTheme
import ani.saikou.neo.shared.account.AniListProfile
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h917dp")
class PhoneNavBarTest {
    @get:Rule
    val compose = createComposeRule()

    private var places by mutableStateOf(PhonePlaces())

    private fun tab(name: String): SemanticsMatcher = isSelectable() and hasText(name)

    /** The tabs over Home, here a long list, and Profile. */
    private fun show(fontScale: Float = 1f) =
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                PhoneTheme {
                    TabbedScreen(places, onSelect = { places = places.select(it) }) { screen ->
                        when (screen) {
                            PhoneScreen.Home -> {
                                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                                    Text("Top")
                                    Spacer(Modifier.height(2_000.dp))
                                    Text("Bottom")
                                }
                            }

                            PhoneScreen.Account -> {
                                AccountScreen(AniListProfile(1, "Kemuri", null), "0.9.0", onOpen = {})
                            }

                            else -> {
                                Text("$screen")
                            }
                        }
                    }
                }
            }
        }

    @Test
    fun theBarMovesBetweenTabsAndKeepsTheirPlace() {
        show()
        compose.onNode(tab("Home")).assertIsSelected()
        compose.onNodeWithText("Bottom").performScrollTo().assertIsDisplayed()

        compose.onNode(tab("Profile")).performClick()
        compose.onNode(tab("Profile")).assertIsSelected()
        compose.onNodeWithText("Signed in with AniList").assertIsDisplayed()

        compose.onNode(tab("Home")).performClick()
        compose.onNodeWithText("Bottom").assertIsDisplayed()
    }

    @Test
    fun onlyTabsWithAScreenShow() {
        show()

        compose.onNode(tab("Search")).assertDoesNotExist()
        compose.onNode(tab("TVs")).assertDoesNotExist()
    }

    @Test
    fun pairingHidesTheBar() {
        show()
        places = places.home(PhoneScreen.Scan)

        compose.onNode(tab("Home")).assertDoesNotExist()
        compose.onNodeWithText("Scan").assertIsDisplayed()
    }

    // The largest text Android offers is twice the usual size.
    @Test
    fun atTheLargestTextThePageStillScrollsClearOfTheBar() {
        show(fontScale = 2f)
        compose.onNode(tab("Profile")).assertHeightIsAtLeast(48.dp).performClick()

        compose.onNodeWithText("Sign out").performScrollTo().assertIsDisplayed()

        val button = compose.onNodeWithText("Sign out").getUnclippedBoundsInRoot()
        val bar = compose.onNode(tab("Profile")).getUnclippedBoundsInRoot()
        assertTrue("Sign out ends at ${button.bottom}, under the bar at ${bar.top}", button.bottom <= bar.top)
    }
}
