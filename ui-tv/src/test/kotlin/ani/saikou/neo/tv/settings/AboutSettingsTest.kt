package ani.saikou.neo.tv.settings

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import ani.saikou.neo.shared.about.AboutState
import ani.saikou.neo.shared.about.DocumentPage
import ani.saikou.neo.shared.about.LegalDocument
import ani.saikou.neo.shared.about.TextBlock
import ani.saikou.neo.shared.settings.Settings
import ani.saikou.neo.shared.update.ReleaseChannel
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

    private val state = mutableStateOf(AboutState("0.9.1", ReleaseChannel.BETA))
    private val opened = mutableListOf<LegalDocument>()

    // A long document, so there's something to scroll.
    private val page = DocumentPage.Shown((1..60).map { TextBlock.Paragraph("Paragraph $it of the policy.") })

    private fun show(start: SettingsCategory) =
        compose.setContent {
            NeoTheme {
                SettingsScreen(
                    Settings(),
                    onChoose = { _, _ -> },
                    start = start,
                    about =
                        AboutSettings(
                            state.value,
                            onOpen = {
                                opened += it
                                state.value = state.value.copy(open = it, page = page)
                            },
                            onClose = { state.value = state.value.copy(open = null, page = null) },
                        ),
                )
            }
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
    fun aboutShowsTheVersionAndBuildChannel() {
        show(SettingsCategory.ABOUT)

        compose.onNodeWithText("0.9.1").assertExists()
        compose.onNodeWithText("Beta build channel").assertExists()
    }

    @Test
    fun aDocumentOpensFromItsRowAndBackReturnsToIt() {
        show(SettingsCategory.ABOUT)
        compose.waitForIdle()

        press(listOf(Key.DirectionRight, Key.DirectionDown))
        compose.onNodeWithTag(aboutDocumentTag(LegalDocument.DISCLAIMER)).assertIsFocused()
        press(listOf(Key.DirectionCenter))

        assertEquals(listOf(LegalDocument.DISCLAIMER), opened)
        compose.onNodeWithTag(ABOUT_PAGE_TAG).assertIsFocused()
        compose.onNodeWithText("Paragraph 1 of the policy.").assertExists()

        back()
        compose.onNodeWithTag(aboutDocumentTag(LegalDocument.DISCLAIMER)).assertIsFocused()
    }

    @Test
    fun downScrollsTheDocument() {
        state.value = state.value.copy(open = LegalDocument.PRIVACY, page = page)
        show(SettingsCategory.ABOUT)
        compose.waitForIdle()
        compose.onNodeWithText("Paragraph 1 of the policy.").assertExists()

        repeat(30) { press(listOf(Key.DirectionDown)) }

        compose.onNodeWithText("Paragraph 1 of the policy.").assertDoesNotExist()
        compose.onNodeWithText("Paragraph 60 of the policy.").assertExists()
        compose.onNodeWithTag(ABOUT_PAGE_TAG).assertIsFocused()
    }

    @Test
    fun aDocumentThatCannotBeReadSaysSo() {
        state.value = state.value.copy(open = LegalDocument.CREDITS, page = DocumentPage.Failed)
        show(SettingsCategory.ABOUT)

        compose.onNodeWithText("This document couldn’t be opened.").assertExists()
    }

    @Test
    fun crashReportsLinkToThePrivacyPolicy() {
        show(SettingsCategory.ACCOUNT)
        compose.waitForIdle()
        compose.onNodeWithTag(CRASH_PRIVACY_TAG).assertExists()

        // Signed out, Right lands on Sign in, and the crash reports rows are under it.
        press(listOf(Key.DirectionRight))
        repeat(4) { if (!focused(CRASH_PRIVACY_TAG)) press(listOf(Key.DirectionDown)) }
        compose.onNodeWithTag(CRASH_PRIVACY_TAG).assertIsFocused()
        press(listOf(Key.DirectionCenter))

        assertEquals(listOf(LegalDocument.PRIVACY), opened)
        compose.onNodeWithText("Privacy policy").assertExists()

        back()
        compose.onNodeWithTag(CRASH_PRIVACY_TAG).assertIsFocused()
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
}
