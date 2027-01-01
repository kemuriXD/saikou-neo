package ani.saikou.neo.phone

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ani.saikou.neo.phone.theme.PhoneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h640dp")
class PhoneSheetsTest {
    @get:Rule
    val compose = createComposeRule()

    private val answers = mutableListOf<String>()

    private fun ask(fontScale: Float = 1f) =
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                PhoneTheme {
                    ConfirmSheet(
                        R.drawable.icon_delete,
                        title = "Remove Living room TV?",
                        body = "This phone can’t reach it any more. The TV stays signed in.",
                        keep = "Cancel",
                        act = "Remove",
                        onDismiss = { answers += "kept" },
                        onAct = { answers += "removed" },
                    )
                }
            }
        }

    @Test
    fun theSafeAnswerComesFirst() {
        ask()

        val keep = compose.onNodeWithText("Cancel").assertHeightIsAtLeast(50.dp).getUnclippedBoundsInRoot()
        val act = compose.onNodeWithText("Remove").assertHeightIsAtLeast(50.dp).getUnclippedBoundsInRoot()
        assertTrue(keep.bottom <= act.top)
    }

    @Test
    fun anAnswerIsGivenOnce() {
        ask()

        compose.onNodeWithText("Remove").performClick()
        compose.waitForIdle()

        assertEquals(listOf("removed"), answers)
    }

    @Test
    fun atTheLargestTextOnASmallPhoneBothAnswersCanBeReached() {
        ask(fontScale = 2f)

        compose.onNodeWithText("Remove").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Cancel").performScrollTo().assertIsDisplayed()
    }
}
