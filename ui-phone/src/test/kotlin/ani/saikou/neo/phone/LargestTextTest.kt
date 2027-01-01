package ani.saikou.neo.phone

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import ani.saikou.neo.phone.theme.PhoneTheme
import ani.saikou.neo.shared.account.AniListProfile
import ani.saikou.neo.shared.pairing.PairTvState
import ani.saikou.neo.shared.pairing.PairedTv
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// The largest text Android offers, twice the usual size, on a small phone: every button can still be reached.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h640dp")
class LargestTextTest {
    @get:Rule
    val compose = createComposeRule()

    private val kemuri = AniListProfile(5412345, "Kemuri", null)

    private fun show(screen: @Composable () -> Unit) =
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                PhoneTheme(content = screen)
            }
        }

    @Test
    fun homeReachesPairATv() {
        var scans = 0
        show { HomeScreen(kemuri, onAccount = {}, tvs = listOf(PairedTv("tv-1", "Living room TV", 1)), onScan = { scans++ }) }

        compose.onNodeWithText("Pair a TV").performScrollTo().performClick()

        assertEquals(1, scans)
    }

    @Test
    fun aTvsOptionsReachTheLastOne() {
        show { HomeScreen(kemuri, onAccount = {}, tvs = listOf(PairedTv("tv-1", "Living room TV", 1))) }
        compose.onNodeWithContentDescription("Options for Living room TV").performScrollTo().performClick()

        compose.onNodeWithText("Remove this TV").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun theWholePairingCodeShows() {
        show { PairTvScreen(PairTvState.CheckCode("482193"), actions()) }

        compose.onNodeWithContentDescription("4 8 2 1 9 3", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("It matches").assertIsDisplayed().assertIsEnabled()
    }

    private fun actions() = PairTvActions({}, {}, {}, {}, {}, {}, {}, {})
}
