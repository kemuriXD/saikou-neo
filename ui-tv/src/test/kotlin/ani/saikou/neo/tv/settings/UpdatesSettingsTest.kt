package ani.saikou.neo.tv.settings

import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import ani.saikou.neo.shared.settings.Settings
import ani.saikou.neo.shared.update.AppRelease
import ani.saikou.neo.shared.update.AppUpdateState
import ani.saikou.neo.shared.update.ReleaseChannel
import ani.saikou.neo.shared.update.ReleaseVersion
import ani.saikou.neo.shared.update.UpdateStep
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
class UpdatesSettingsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val pressed = mutableListOf<String>()

    private val release =
        AppRelease(
            "v0.2.0-alpha",
            ReleaseChannel.ALPHA,
            ReleaseVersion(0, 2, 0),
            "https://x/a.apk",
            10_800_000,
            "ab",
            "### Other\n* [9e11f4a](https://x): Faster start (#621)\n\nBuilt from commit 9e11f4a (version code 2).",
            "2026-12-05T10:00:00Z",
        )

    private fun show(state: AppUpdateState) =
        compose.setContent {
            NeoTheme {
                SettingsScreen(
                    Settings(),
                    onChoose = { _, _ -> },
                    start = SettingsCategory.ABOUT,
                    about = testAbout,
                    appUpdates =
                        AppUpdates(
                            state,
                            onCheck = { pressed += "check" },
                            onInstall = { pressed += if (it == release) "install" else "install ${it.tag}" },
                            onCancel = { pressed += "cancel" },
                            onOpenPermission = { pressed += "permission" },
                            onFollow = { pressed += "follow ${it.name}" },
                        ),
                )
            }
        }

    // Right goes from the category to Check for updates, and Down to the newer build's row, which opens its dialog.
    private fun openUpdate() {
        press(listOf(Key.DirectionRight))
        compose.onNodeWithTag(UPDATE_CHECK_TAG).assertIsFocused()
        press(listOf(Key.DirectionDown))
        compose.onNodeWithTag(UPDATE_ACTION_TAG).assertIsFocused()
        press(listOf(Key.DirectionCenter))
        compose.onNodeWithTag(UPDATE_DIALOG_FIRST_TAG).assertIsFocused()
    }

    private fun state(
        available: AppRelease? = release,
        step: UpdateStep = UpdateStep.Idle,
        checkFailed: Boolean = false,
        channel: ReleaseChannel = ReleaseChannel.ALPHA,
        others: List<AppRelease> = emptyList(),
        target: AppRelease? = null,
    ) = AppUpdateState(
        ReleaseVersion(0, 1, 1),
        channel,
        lastChecked = 0,
        available = available,
        step = step,
        checkFailed = checkFailed,
        others = others,
        target = target,
    )

    private val beta = release.copy(tag = "v0.1.2-beta", channel = ReleaseChannel.BETA, version = ReleaseVersion(0, 1, 2))
    private val stable = release.copy(tag = "v1.0.0", channel = ReleaseChannel.STABLE, version = ReleaseVersion(1, 0, 0))

    private fun press(keys: List<Key>) {
        keys.forEach { key ->
            compose.onRoot().performKeyInput { pressKey(key) }
            compose.waitForIdle()
        }
    }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test
    fun aPreviewPicksItsUpdateChannel() {
        show(state(available = null))
        compose.onNodeWithText("Alpha and Beta", useUnmergedTree = true).assertExists()

        press(listOf(Key.DirectionRight, Key.DirectionDown))
        compose.onNodeWithTag(UPDATE_CHANNEL_TAG).assertIsFocused()
        press(listOf(Key.DirectionCenter))
        compose.onNodeWithTag(updateChannelChoiceTag(ReleaseChannel.ALPHA)).assertIsFocused()
        compose.onNodeWithTag(updateChannelChoiceTag(ReleaseChannel.STABLE)).assertDoesNotExist()
        press(listOf(Key.DirectionDown, Key.DirectionCenter))

        assertEquals(listOf("follow BETA"), pressed)
        compose.onNodeWithTag(UPDATE_CHANNEL_TAG).assertIsFocused()
    }

    @Test
    fun stableHasNoChannel() {
        show(state(available = stable, channel = ReleaseChannel.STABLE))

        compose.onNodeWithTag(UPDATE_CHANNEL_TAG).assertDoesNotExist()
    }

    @Test
    fun otherVersionsInstallTheirOwnBuild() {
        show(state(others = listOf(beta, stable)))

        press(listOf(Key.DirectionRight, Key.DirectionDown, Key.DirectionDown, Key.DirectionDown))
        compose.onNodeWithTag(otherVersionTag(beta)).assertIsFocused()
        press(listOf(Key.DirectionCenter, Key.DirectionCenter))

        assertEquals(listOf("install v0.1.2-beta"), pressed)
    }

    // Stable is a separate app, so it says what there is to do again before it installs.
    @Test
    fun theStableAppIsPickedFromTheChannelsAndSaysItStartsFresh() {
        show(state(available = null, others = listOf(stable)))

        press(listOf(Key.DirectionRight, Key.DirectionDown, Key.DirectionCenter, Key.DirectionDown, Key.DirectionDown))
        compose.onNodeWithTag(updateChannelChoiceTag(ReleaseChannel.STABLE)).assertIsFocused()
        press(listOf(Key.DirectionCenter))
        compose.onNodeWithText("Install the stable app?").assertExists()
        compose.onNodeWithText("Add your sources again").assertExists()
        assertEquals(emptyList<String>(), pressed)
        press(listOf(Key.DirectionCenter))

        assertEquals(listOf("install v1.0.0"), pressed)
        back()
        compose.onNodeWithTag(UPDATE_CHANNEL_TAG).assertIsFocused()
    }

    @Test
    fun anInstallShowsOnItsOwnRow() {
        show(state(others = listOf(beta), step = UpdateStep.Downloading(1, 2), target = beta))

        val inRow = { tag: String -> hasText("Downloading 50%") and hasAnyAncestor(hasTestTag(tag)) }
        compose.onNode(inRow(otherVersionTag(beta)), useUnmergedTree = true).assertExists()
        compose.onNode(inRow(UPDATE_ACTION_TAG), useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun anUpdateOffersInstallWithItsNotes() {
        show(state())

        compose.onNodeWithText("0.2.0 Alpha is out", useUnmergedTree = true).assertExists()
        openUpdate()
        compose.onNodeWithText("Update to 0.2.0 Alpha").assertExists()
        compose.onNodeWithText("Faster start (#621)", substring = true).assertExists()
        compose.onNodeWithText("Built from", substring = true).assertDoesNotExist()
        press(listOf(Key.DirectionCenter))

        assertEquals(listOf("install"), pressed)
    }

    @Test
    fun backFromAnUpdateReturnsToItsRow() {
        show(state())
        openUpdate()

        back()

        compose.onNodeWithTag(UPDATE_DIALOG_TAG).assertDoesNotExist()
        compose.onNodeWithTag(UPDATE_ACTION_TAG).assertIsFocused()
        assertEquals(emptyList<String>(), pressed)
    }

    @Test
    fun upToDateSaysSo() {
        show(state(available = null))

        compose.onNodeWithText("Up to date", substring = true).assertExists()
        compose.onNodeWithTag(UPDATE_ACTION_TAG).assertDoesNotExist()
        press(listOf(Key.DirectionRight, Key.DirectionCenter))

        assertEquals(listOf("check"), pressed)
    }

    @Test
    fun aFailedCheckSaysSo() {
        show(state(available = null, checkFailed = true))

        compose.onNodeWithText("Couldn’t check for updates", substring = true).assertExists()
    }

    @Test
    fun aDownloadCarriesOnUnlessItsCancelled() {
        show(state(step = UpdateStep.Downloading(4_600_000, 10_800_000)))

        openUpdate()
        compose.onNodeWithText("Downloading 0.2.0 Alpha").assertExists()
        press(listOf(Key.DirectionCenter))
        compose.onNodeWithTag(UPDATE_DIALOG_TAG).assertDoesNotExist()
        assertEquals(emptyList<String>(), pressed)

        press(listOf(Key.DirectionCenter, Key.DirectionRight, Key.DirectionCenter))
        assertEquals(listOf("cancel"), pressed)
    }

    @Test
    fun withoutPermissionItOpensTheScreen() {
        show(state(step = UpdateStep.NeedsPermission(screenOpened = null)))

        openUpdate()
        press(listOf(Key.DirectionCenter))

        assertEquals(listOf("permission"), pressed)
    }

    @Test
    fun withNoPermissionScreenItGivesTheSteps() {
        show(state(step = UpdateStep.NeedsPermission(screenOpened = false)))

        openUpdate()
        compose.onNodeWithText("Install unknown apps", substring = true).assertExists()
    }

    @Test
    fun aMismatchIsNeverQuiet() {
        show(state(step = UpdateStep.Mismatch))

        compose.onNodeWithText("Didn’t install", useUnmergedTree = true).assertExists()
        openUpdate()
        compose.onNodeWithText("didn’t match", substring = true).assertExists()
        press(listOf(Key.DirectionCenter))

        assertEquals(listOf("install"), pressed)
    }

    @Test
    fun updatesAreHiddenWithoutChecks() {
        compose.setContent {
            NeoTheme {
                SettingsScreen(Settings(), onChoose = {
                    _,
                    _,
                    ->
                }, start = SettingsCategory.ABOUT, about = testAbout)
            }
        }

        compose.onNodeWithTag(UPDATE_CHECK_TAG).assertDoesNotExist()
        compose.onNodeWithTag(UPDATE_CHANNEL_TAG).assertDoesNotExist()
    }
}
