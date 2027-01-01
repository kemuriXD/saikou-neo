package ani.saikou.neo.tv.settings

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import ani.saikou.neo.shared.about.AboutBuild
import ani.saikou.neo.shared.about.AboutLink
import ani.saikou.neo.shared.about.AboutState
import ani.saikou.neo.shared.about.TextBlock
import ani.saikou.neo.shared.about.WhatsNew
import ani.saikou.neo.shared.settings.Settings
import ani.saikou.neo.tv.theme.NeoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class AboutSettingsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val build = AboutBuild("0.9.0", "alpha", "2026-12-24", "Amazon AFTKA", "11")
    private val state = mutableStateOf(AboutState(build))

    // Long enough that there's something to scroll.
    private val notes = WhatsNew.Shown("2026-12-09T19:10:03Z", (1..60).map { TextBlock.Bullet("Change $it") })
    private var found: WhatsNew = notes

    private fun show(start: SettingsCategory = SettingsCategory.ABOUT) {
        compose.setContent {
            NeoTheme {
                SettingsScreen(
                    Settings(),
                    onChoose = { _, _ -> },
                    start = start,
                    about =
                        AboutSettings(
                            state.value,
                            onOpenWhatsNew = { state.value = state.value.copy(whatsNew = found) },
                            onCloseWhatsNew = { state.value = state.value.copy(whatsNew = null) },
                        ),
                )
            }
        }
        compose.waitForIdle()
    }

    private fun press(keys: List<Key>) =
        keys.forEach { key ->
            compose.onRoot().performKeyInput { pressKey(key) }
            compose.waitForIdle()
        }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test
    fun aboutShowsTheBuildAndTheDevice() {
        show()

        compose.onNodeWithText("Saikou Neo 0.9.0 Alpha").assertExists()
        compose.onNodeWithText("Built", substring = true).assertExists()
        compose.onNodeWithText("This TV: Amazon AFTKA, Android 11").assertExists()
    }

    @Test
    fun aBuildWithNoKnownDateLeavesItOut() {
        state.value = AboutState(build.copy(built = null))
        show()

        compose.onNodeWithText("Built", substring = true).assertDoesNotExist()
    }

    // #839: a dialog in the middle of the dimmed screen.
    @Test
    fun whatsNewIsADialogInTheMiddleAndBackReturnsToItsRow() {
        show()

        press(listOf(Key.DirectionRight, Key.DirectionCenter))
        val screen = compose.onRoot().getUnclippedBoundsInRoot()
        val dialog = compose.onNodeWithTag(ABOUT_WHATS_NEW_DIALOG_TAG).getUnclippedBoundsInRoot()
        assertEquals((screen.right / 2).value, ((dialog.left + dialog.right) / 2).value, 1f)
        assertEquals((screen.bottom / 2).value, ((dialog.top + dialog.bottom) / 2).value, 1f)
        compose.onNodeWithText("0.9.0 · ", substring = true).assertExists()
        compose.onNodeWithText("Change 1").assertExists()
        compose.onNodeWithTag(ABOUT_WHATS_NEW_DONE_TAG).assertIsFocused()

        back()
        compose.onNodeWithTag(ABOUT_WHATS_NEW_DIALOG_TAG).assertDoesNotExist()
        compose.onNodeWithTag(ABOUT_WHATS_NEW_TAG).assertIsFocused()
    }

    @Test
    fun doneClosesWhatsNew() {
        show()

        press(listOf(Key.DirectionRight, Key.DirectionCenter, Key.DirectionCenter))

        compose.onNodeWithTag(ABOUT_WHATS_NEW_DIALOG_TAG).assertDoesNotExist()
        compose.onNodeWithTag(ABOUT_WHATS_NEW_TAG).assertIsFocused()
    }

    @Test
    fun downScrollsTheNotes() {
        state.value = state.value.copy(whatsNew = notes)
        show()

        repeat(30) { press(listOf(Key.DirectionDown)) }

        compose.onNodeWithText("Change 1").assertIsNotDisplayed()
        compose.onNodeWithText("Change 60").assertIsDisplayed()
        compose.onNodeWithTag(ABOUT_WHATS_NEW_DONE_TAG).assertIsFocused()
    }

    @Test
    fun whatsNewSaysWhenThereIsNothingToShow() {
        state.value = state.value.copy(whatsNew = WhatsNew.None)
        show()
        compose.onNodeWithText("This version has no release notes.").assertExists()

        state.value = state.value.copy(whatsNew = WhatsNew.Failed)
        compose.onNodeWithText("Couldn’t load the release notes. Check your connection and try again.").assertExists()
    }

    @Test
    fun gitHubShowsACodeAndBackReturnsToItsRow() {
        show()

        press(listOf(Key.DirectionRight, Key.DirectionDown, Key.DirectionDown, Key.DirectionCenter))
        compose.onNodeWithText("github.com/kemuriXD/saikou-neo").assertExists()

        back()
        compose.onNodeWithText("github.com/kemuriXD/saikou-neo").assertDoesNotExist()
        compose.onNodeWithTag(aboutLinkTag(AboutLink.GITHUB)).assertIsFocused()
    }

    @Test
    fun doneClosesTheCodeAndReturnsToItsRow() {
        show()

        press(listOf(Key.DirectionRight, Key.DirectionDown, Key.DirectionCenter))
        compose.onNodeWithTag(ABOUT_CODE_DONE_TAG).assertIsFocused()

        press(listOf(Key.DirectionCenter))
        compose.onNodeWithTag(ABOUT_CODE_DONE_TAG).assertDoesNotExist()
        compose.onNodeWithTag(aboutLinkTag(AboutLink.WEBSITE)).assertIsFocused()
    }

    @Test
    fun creditsCarryTheTmdbNoticeAndBackReturnsToTheirRow() {
        show()

        press(listOf(Key.DirectionRight, Key.DirectionDown, Key.DirectionDown, Key.DirectionDown, Key.DirectionCenter))
        val said =
            listOf(
                "Shows, lists, scores and artwork",
                "Powered by AnimeSchedule.net",
                "Opening and ending times",
                "This product uses the TMDB API but is not endorsed or certified by TMDB.",
                "CC BY-NC 4.0",
                "used with permission",
            )
        for (line in said) {
            repeat(10) {
                if (compose.onAllNodesWithText(line, substring = true).fetchSemanticsNodes().isEmpty()) press(listOf(Key.DirectionDown))
            }
            compose.onNodeWithText(line, substring = true).assertExists()
            if ("TMDB" in line) compose.onNodeWithContentDescription("TMDB", substring = true).assertExists()
        }

        back()
        compose.onNodeWithTag(ABOUT_CREDITS_TAG).assertIsFocused()
    }

    @Test
    fun crashReportsLinkToThePrivacyPolicy() {
        show(SettingsCategory.ACCOUNT)
        val row = aboutLinkTag(AboutLink.PRIVACY)

        // Signed out, Right lands on Sign in, and the crash reports rows are under it.
        press(listOf(Key.DirectionRight))
        repeat(4) { if (!focused(row)) press(listOf(Key.DirectionDown)) }
        compose.onNodeWithTag(row).assertIsFocused()
        press(listOf(Key.DirectionCenter))
        compose.onNodeWithText("saikou.tv/privacy").assertExists()

        back()
        compose.onNodeWithTag(row).assertIsFocused()
    }

    @Test
    fun withoutAboutTheCategoryIsHidden() {
        compose.setContent { NeoTheme { SettingsScreen(Settings(), onChoose = { _, _ -> }) } }

        compose.onNodeWithTag(settingsCategoryTag(SettingsCategory.ABOUT)).assertDoesNotExist()
    }

    private fun focused(tag: String) =
        runCatching {
            compose.onNodeWithTag(tag).assertIsFocused()
        }.isSuccess

    // The licences are with the code, so their row shows its address.
    @Test
    fun creditsEndWithTheLicences() {
        show()
        press(listOf(Key.DirectionRight, Key.DirectionDown, Key.DirectionDown, Key.DirectionDown, Key.DirectionCenter))

        repeat(10) { press(listOf(Key.DirectionDown)) }
        compose.onNodeWithTag(ABOUT_LICENCES_TAG).assertIsFocused()
        press(listOf(Key.DirectionCenter))

        compose.onNodeWithText("github.com/kemuriXD/saikou-neo").assertExists()
        compose.onNodeWithTag(ABOUT_CODE_DONE_TAG).assertIsFocused()
        back()
        compose.onNodeWithTag(aboutLinkTag(AboutLink.GITHUB)).assertIsFocused()
    }
}
