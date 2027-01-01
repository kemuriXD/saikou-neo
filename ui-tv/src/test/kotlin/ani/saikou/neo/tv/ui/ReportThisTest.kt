package ani.saikou.neo.tv.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import ani.saikou.neo.shared.report.ReportCategory
import ani.saikou.neo.tv.details.NothingPlays
import ani.saikou.neo.tv.home.HomeOffline
import ani.saikou.neo.tv.theme.NeoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ReportThisTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val opened = mutableListOf<ReportCategory>()

    private fun show(
        canReport: Boolean = true,
        screen: @Composable () -> Unit,
    ) {
        compose.setContent {
            NeoTheme {
                val open: ReportThis? = if (canReport) ReportThis { category, _ -> opened += category } else null
                CompositionLocalProvider(LocalReportThis provides open) { screen() }
            }
        }
    }

    private fun choose(tag: String) {
        compose.onNodeWithTag(tag).requestFocus()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
    }

    @Test
    fun aBuildThatCantSendReportsShowsNoReportThis() {
        show(canReport = false) { HomeOffline({}, {}, {}) }

        compose.onNodeWithText("Try again").assertExists()
        compose.onNodeWithTag(REPORT_THIS_TAG).assertDoesNotExist()
    }

    @Test
    fun whenNothingPlaysReportThisIsAboutPlayback() {
        show { Box(Modifier.fillMaxSize()) { NothingPlays(1, 7, film = false, onRetry = {}, onReasons = {}) } }

        val why = compose.onNodeWithText("See why").getBoundsInRoot()
        assertTrue(compose.onNodeWithTag(REPORT_THIS_TAG).getBoundsInRoot().left > why.right)
        choose(REPORT_THIS_TAG)

        assertEquals(listOf(ReportCategory.PLAYBACK), opened)
    }
}
