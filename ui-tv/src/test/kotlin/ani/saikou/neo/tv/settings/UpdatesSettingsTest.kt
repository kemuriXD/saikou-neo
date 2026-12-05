package ani.saikou.neo.tv.settings

import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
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
                    start = SettingsCategory.UPDATES,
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

    // Right goes from the category into Updates, and OK presses what has focus there, which must be [tag].
    private fun pressFrom(tag: String) {
        compose.waitForIdle()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        compose.waitForIdle()
        compose.onNodeWithTag(tag).assertIsFocused()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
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

    @Test
    fun aPreviewPicksItsUpdateChannel() {
        show(state(available = null))
        compose.onNodeWithText("Alpha and beta").assertExists()

        press(listOf(Key.DirectionRight, Key.DirectionDown))
        compose.onNodeWithTag(UPDATE_CHANNEL_TAG).assertIsFocused()
        press(listOf(Key.DirectionCenter))
        compose.onNodeWithTag(updateChannelChoiceTag(ReleaseChannel.ALPHA)).assertIsFocused()
        press(listOf(Key.DirectionDown, Key.DirectionCenter))

        assertEquals(listOf("follow BETA"), pressed)
        compose.onNodeWithTag(UPDATE_CHANNEL_TAG).assertIsFocused()
    }

    @Test
    fun stableHasNoChannelOrOtherVersions() {
        show(state(available = stable, channel = ReleaseChannel.STABLE))

        compose.onNodeWithTag(UPDATE_CHANNEL_TAG).assertDoesNotExist()
        compose.onNodeWithText("Other versions", ignoreCase = true).assertDoesNotExist()
    }

    @Test
    fun otherVersionsInstallTheirOwnBuild() {
        show(state(others = listOf(beta, stable)))

        compose.onNodeWithText("0.1.2 Beta").assertExists()
        compose.onNodeWithText("Sign-in and sources don’t carry over", substring = true).assertExists()
        press(listOf(Key.DirectionRight, Key.DirectionDown))
        compose.onNodeWithTag(otherVersionTag(beta)).assertIsFocused()
        press(listOf(Key.DirectionDown, Key.DirectionCenter))

        assertEquals(listOf("install v1.0.0"), pressed)
    }

    @Test
    fun anInstallShowsOnItsOwnCard() {
        show(state(others = listOf(stable), step = UpdateStep.Downloading(1, 2), target = stable))

        compose.onNodeWithText("Downloading 1.0.0 Stable").assertExists()
        compose.onNodeWithText("0.2.0 Alpha is out").assertExists()
    }

    @Test
    fun anUpdateOffersInstallWithItsNotes() {
        show(state())

        compose.onNodeWithText("0.2.0 Alpha is out").assertExists()
        compose.onNodeWithText("Faster start (#621)", substring = true).assertExists()
        compose.onNodeWithText("Built from", substring = true).assertDoesNotExist()
        pressFrom(UPDATE_ACTION_TAG)
        assertEquals(listOf("install"), pressed)
    }

    @Test
    fun upToDateSaysSo() {
        show(state(available = null))

        compose.onNodeWithText("Up to date", substring = true).assertExists()
        compose.onNodeWithTag(UPDATE_ACTION_TAG).assertDoesNotExist()
        pressFrom(UPDATE_CHECK_TAG)
        assertEquals(listOf("check"), pressed)
    }

    @Test
    fun aFailedCheckSaysSo() {
        show(state(available = null, checkFailed = true))

        compose.onNodeWithText("Couldn’t check for updates", substring = true).assertExists()
    }

    @Test
    fun aDownloadCanBeCancelled() {
        show(state(step = UpdateStep.Downloading(4_600_000, 10_800_000)))

        compose.onNodeWithText("Downloading 0.2.0 Alpha").assertExists()
        pressFrom(UPDATE_ACTION_TAG)
        assertEquals(listOf("cancel"), pressed)
    }

    @Test
    fun withoutPermissionItOpensTheScreen() {
        show(state(step = UpdateStep.NeedsPermission(screenOpened = null)))

        pressFrom(UPDATE_ACTION_TAG)
        assertEquals(listOf("permission"), pressed)
    }

    @Test
    fun withNoPermissionScreenItGivesTheSteps() {
        show(state(step = UpdateStep.NeedsPermission(screenOpened = false)))

        compose.onNodeWithText("Install unknown apps", substring = true).assertExists()
    }

    @Test
    fun aMismatchIsNeverQuiet() {
        show(state(step = UpdateStep.Mismatch))

        compose.onNodeWithText("didn’t match", substring = true).assertExists()
        pressFrom(UPDATE_ACTION_TAG)
        assertEquals(listOf("install"), pressed)
    }

    @Test
    fun updatesIsHiddenWithoutChecks() {
        compose.setContent { NeoTheme { SettingsScreen(Settings(), onChoose = { _, _ -> }) } }

        compose.onNodeWithText("Updates").assertDoesNotExist()
    }
}
