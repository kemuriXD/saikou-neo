package ani.saikou.neo.phone

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import ani.saikou.neo.phone.theme.PhoneTheme
import ani.saikou.neo.shared.account.AniListProfile
import ani.saikou.neo.shared.update.AppRelease
import ani.saikou.neo.shared.update.AppUpdateState
import ani.saikou.neo.shared.update.ReleaseChannel
import ani.saikou.neo.shared.update.ReleaseVersion
import ani.saikou.neo.shared.update.UpdateStep
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// The design's phone frames are 412 × 917 dp.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h917dp")
class UpdatesScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val kemuri = AniListProfile(5412345, "Kemuri", "https://anilist.co/user/5412345")

    private fun release(
        version: String,
        channel: ReleaseChannel,
    ) = AppRelease(
        tag = "v$version-${channel.name.lowercase()}",
        channel = channel,
        version = ReleaseVersion.parse(version)!!,
        apkUrl = "https://example.com/app.apk",
        apkSize = 31_000_000,
        sha256 = null,
        notes = "Skip the opening",
        publishedAt = "2026-12-04T10:00:00Z",
    )

    private val newer = release("0.2.1", ReleaseChannel.ALPHA)
    private val stable = release("0.1.0", ReleaseChannel.STABLE)
    private val installed = ReleaseVersion(0, 2, 0)

    @Test
    fun homeShowsAReadyUpdateAndOpensUpdates() {
        var opened = 0
        compose.setContent { PhoneTheme { HomeScreen(kemuri, onAccount = {}, update = newer, onOpenUpdate = { opened++ }) } }

        compose.onNodeWithText("Update available · 0.2.1 Alpha").assertIsDisplayed()
        compose.onNodeWithText("See update").performClick()

        assertEquals(1, opened)
    }

    @Test
    fun homeShowsNoUpdateCardWhenUpToDate() {
        compose.setContent { PhoneTheme { HomeScreen(kemuri, onAccount = {}) } }

        compose.onNodeWithText("See update").assertDoesNotExist()
    }

    @Test
    fun accountOpensUpdates() {
        var opened = 0
        compose.setContent {
            PhoneTheme {
                AccountScreen(
                    kemuri,
                    "0.2.0 Alpha",
                    onBack = {},
                    onOpen = {},
                    updates = "0.2.1 Alpha is out",
                    onUpdates = { opened++ },
                )
            }
        }

        compose.onNodeWithText("0.2.1 Alpha is out").performScrollTo().performClick()

        assertEquals(1, opened)
    }

    @Test
    fun accountHasNoUpdatesRowInBuildsThatDontCheck() {
        compose.setContent { PhoneTheme { AccountScreen(kemuri, "0.2.0", onBack = {}, onOpen = {}) } }

        compose.onNodeWithText("Updates").assertDoesNotExist()
    }

    @Test
    fun aNewVersionShowsItsNotesAndInstalls() {
        val installs = mutableListOf<AppRelease>()
        var checks = 0
        val state = AppUpdateState(installed, ReleaseChannel.ALPHA, lastChecked = 1, available = newer)
        compose.setContent {
            PhoneTheme { UpdatesScreen(state, PhoneUpdates(onCheck = { checks++ }, onInstall = { installs += it }), onBack = {}) }
        }

        compose.onNodeWithText("0.2.0 Alpha").assertIsDisplayed()
        compose.onNodeWithText("0.2.1 Alpha is out").assertIsDisplayed()
        compose.onNodeWithText("Skip the opening").assertIsDisplayed()
        compose.onNodeWithText("Check now").performClick()
        compose.onNodeWithTag(UPDATE_INSTALL_TAG).performScrollTo().performClick()

        assertEquals(1, checks)
        assertEquals(listOf(newer), installs)
    }

    @Test
    fun aDownloadShowsProgressAndCancels() {
        var cancels = 0
        val state =
            AppUpdateState(installed, ReleaseChannel.ALPHA, available = newer, step = UpdateStep.Downloading(12_000_000, 31_000_000))
        compose.setContent { PhoneTheme { UpdatesScreen(state, PhoneUpdates(onCancel = { cancels++ }), onBack = {}) } }

        compose.onNodeWithText("Downloading 0.2.1 Alpha").assertIsDisplayed()
        compose.onNodeWithTag(UPDATE_PROGRESS_TAG).assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()

        assertEquals(1, cancels)
    }

    @Test
    fun theFirstInstallAsksToAllowInstalls() {
        var opened = 0
        val state = AppUpdateState(installed, ReleaseChannel.ALPHA, available = newer, step = UpdateStep.NeedsPermission(null))
        compose.setContent { PhoneTheme { UpdatesScreen(state, PhoneUpdates(onOpenPermission = { opened++ }), onBack = {}) } }

        compose.onNodeWithText("Allow Saikou Neo to install apps").assertIsDisplayed()
        compose.onNodeWithText("Open settings").performClick()

        assertEquals(1, opened)
    }

    @Test
    fun aFailedCheckSaysSo() {
        val state = AppUpdateState(installed, ReleaseChannel.ALPHA, checkFailed = true)
        compose.setContent { PhoneTheme { UpdatesScreen(state, PhoneUpdates(), onBack = {}) } }

        compose.onNodeWithText("Couldn’t check for updates. Check your connection and try again.").assertIsDisplayed()
    }

    @Test
    fun aPreviewBuildPicksItsChannel() {
        val followed = mutableListOf<ReleaseChannel>()
        val state = AppUpdateState(installed, ReleaseChannel.ALPHA)
        compose.setContent { PhoneTheme { UpdatesScreen(state, PhoneUpdates(onFollow = { followed += it }), onBack = {}) } }

        compose.onNodeWithText("Update channel").performClick()
        compose.onNodeWithText("Beta only").performClick()

        assertEquals(listOf(ReleaseChannel.BETA), followed)
    }

    @Test
    fun aPreviewBuildInstallsStableAsASeparateApp() {
        val installs = mutableListOf<AppRelease>()
        val state = AppUpdateState(installed, ReleaseChannel.ALPHA, others = listOf(stable))
        compose.setContent { PhoneTheme { UpdatesScreen(state, PhoneUpdates(onInstall = { installs += it }), onBack = {}) } }

        compose.onNodeWithText("0.1.0 Stable").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("A separate app. Sign-in and your TVs don’t carry over.").assertIsDisplayed()
        compose.onNodeWithTag(otherUpdateTag(stable)).performScrollTo().performClick()

        assertEquals(listOf(stable), installs)
    }

    @Test
    fun aStableBuildHasNoChannelOrOtherVersions() {
        val state = AppUpdateState(ReleaseVersion(0, 1, 0), ReleaseChannel.STABLE, lastChecked = 1)
        compose.setContent { PhoneTheme { UpdatesScreen(state, PhoneUpdates(), onBack = {}) } }

        compose.onNodeWithText("Update channel").assertDoesNotExist()
        compose.onNodeWithText("Other versions").assertDoesNotExist()
    }
}
