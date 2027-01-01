package ani.saikou.neo.tv.settings

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTopPositionInRootIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import ani.saikou.neo.shared.account.AniListProfile
import ani.saikou.neo.shared.account.SignInCheck
import ani.saikou.neo.shared.account.SignInStanding
import ani.saikou.neo.shared.catalogue.ShowFormat
import ani.saikou.neo.shared.discord.DiscordProfile
import ani.saikou.neo.shared.home.HomeRow
import ani.saikou.neo.shared.pairing.TvDiscord
import ani.saikou.neo.shared.playback.SkipChoice
import ani.saikou.neo.shared.settings.QualityDefault
import ani.saikou.neo.shared.settings.ScheduleRelease
import ani.saikou.neo.shared.settings.ScheduleSettings
import ani.saikou.neo.shared.settings.Setting
import ani.saikou.neo.shared.settings.Settings
import ani.saikou.neo.shared.settings.SpotlightChoice
import ani.saikou.neo.shared.settings.StillWatching
import ani.saikou.neo.shared.settings.SubOrDub
import ani.saikou.neo.shared.settings.SubtitleLanguage
import ani.saikou.neo.shared.settings.SubtitlesDefault
import ani.saikou.neo.shared.settings.TickList
import ani.saikou.neo.shared.settings.UpdateAniList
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
class SettingsScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val chosen = mutableListOf<Pair<Setting, Any>>()
    private val ticks = mutableListOf<Triple<TickList, Any, Boolean>>()

    private var setupRuns = 0

    private fun show(
        settings: Settings = Settings(),
        start: SettingsCategory = SettingsCategory.BROWSING,
    ) = compose.setContent {
        NeoTheme {
            SettingsScreen(
                settings,
                start = start,
                onChoose = { setting, value -> chosen += setting to value },
                onTick = { list, item, on -> ticks += Triple(list, item, on) },
                onRunSetup = { setupRuns++ },
            )
        }
    }

    private fun press(
        key: Key,
        times: Int = 1,
    ) = repeat(times) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun category(category: SettingsCategory) = compose.onNodeWithTag(settingsCategoryTag(category))

    private fun setting(setting: Setting) = compose.onNodeWithTag(settingTag(setting))

    private fun choice(
        setting: Setting,
        value: Any,
    ) = compose.onNodeWithTag(settingChoiceTag(setting, value))

    private fun panel() = compose.onNodeWithTag(SETTINGS_PANEL_TAG)

    // The remote's Back reaches the activity's back handlers, as Details and the navigation use, not just the focused key.
    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    // From Playback, Select on its first setting, Skip openings, which has three choices and so opens a panel.
    private fun openFirstSetting() {
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
    }

    @Test
    fun opensOnBrowsing() {
        show()

        category(SettingsCategory.BROWSING).assertIsFocused().assertIsSelected()
        category(SettingsCategory.PLAYBACK).assertIsNotSelected()
        panel().assertDoesNotExist()
    }

    // #565: Slow TV mode made no difference on a Fire TV, so it and its Display category are gone.
    @Test
    fun hasNoDisplayCategoryOrSlowTvMode() {
        show()

        compose.onNodeWithText("Display").assertDoesNotExist()
        compose.onNodeWithText("Slow TV mode").assertDoesNotExist()
    }

    // Opened from another screen, Settings can lose its first request while that screen fades out. Focus coming in
    // afterwards still lands on the category it opened on.
    @Test
    fun focusComingInLandsOnTheCategoryShown() {
        lateinit var focusManager: FocusManager
        compose.setContent {
            focusManager = LocalFocusManager.current
            // The last category, so the Down that brings focus in can't move it on.
            NeoTheme { SettingsScreen(Settings(), onChoose = { _, _ -> }, start = SettingsCategory.ACCOUNT) }
        }
        compose.runOnIdle { focusManager.clearFocus(force = true) }

        press(Key.DirectionDown)

        category(SettingsCategory.ACCOUNT).assertIsFocused().assertIsSelected()
    }

    @Test
    fun accountOffersSignInWhileSignedOutAndShowsTheNameOnceSignedIn() {
        var signIns = 0
        val account = mutableStateOf(AccountSettings(onSignIn = { signIns++ }))
        compose.setContent {
            NeoTheme { SettingsScreen(Settings(), onChoose = { _, _ -> }, start = SettingsCategory.ACCOUNT, account = account.value) }
        }

        press(Key.DirectionRight)
        compose.onNodeWithTag(SIGN_IN_ENTRY_TAG).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, signIns)

        account.value = AccountSettings(AniListProfile(7, "Hikari", null), onSignIn = { signIns++ })
        compose.onNodeWithTag(accountTag(Service.ANILIST)).assertTextContains("Hikari", substring = true).assertTextContains("Connected")
        compose.onNodeWithTag(SIGN_IN_ENTRY_TAG).assertDoesNotExist()
    }

    // Signing in again is how the TV changes to another account.
    @Test
    fun theAniListPanelSignsInAgainAndBackReturnsToItsRow() {
        var signIns = 0
        val account = AccountSettings(AniListProfile(7, "Hikari", null), onSignIn = { signIns++ })
        compose.setContent {
            NeoTheme { SettingsScreen(Settings(), onChoose = { _, _ -> }, start = SettingsCategory.ACCOUNT, account = account) }
        }
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        compose.onNodeWithTag(SIGN_IN_ENTRY_TAG).assertIsFocused()

        back()
        panel().assertDoesNotExist()
        compose.onNodeWithTag(accountTag(Service.ANILIST)).assertIsFocused()

        press(Key.DirectionCenter, times = 2)
        assertEquals(1, signIns)
    }

    // #458: Playback picks how many episodes play on before Up next asks if you're still watching (ADR 0055).
    @Test
    fun playbackChoosesWhenToAskIfStillWatching() {
        compose.setContent {
            NeoTheme {
                SettingsScreen(Settings(), onChoose = { setting, value -> chosen += setting to value }, start = SettingsCategory.PLAYBACK)
            }
        }
        press(Key.DirectionRight)
        press(Key.DirectionDown, times = 3)
        setting(Setting.STILL_WATCHING).assertIsFocused()
        compose.onNodeWithText("After 2 episodes", useUnmergedTree = true).assertExists()

        press(Key.DirectionCenter)
        compose.onNodeWithText("About 50 minutes of a TV series", useUnmergedTree = true).assertExists()
        choice(Setting.STILL_WATCHING, StillWatching.AFTER_2).assertIsFocused()
        press(Key.DirectionDown, times = 3)
        choice(Setting.STILL_WATCHING, StillWatching.NEVER).assertIsFocused()
        press(Key.DirectionCenter)

        assertEquals(listOf(Setting.STILL_WATCHING to StillWatching.NEVER), chosen)
    }

    // #75: Playback starts with how openings are skipped, and a side panel offers Ask, Skip on its own or Never.
    @Test
    fun playbackChoosesHowOpeningsAreSkipped() {
        compose.setContent {
            NeoTheme {
                SettingsScreen(Settings(), onChoose = { setting, value -> chosen += setting to value }, start = SettingsCategory.PLAYBACK)
            }
        }
        press(Key.DirectionRight)
        setting(Setting.SKIP_OPENINGS).assertIsFocused()

        press(Key.DirectionCenter)
        panel().assertIsDisplayed()
        choice(Setting.SKIP_OPENINGS, SkipChoice.Ask).assertIsFocused().assertIsSelected()
        compose.onNodeWithText("Jumps to its end with nothing to press", useUnmergedTree = true).assertExists()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)

        assertEquals(listOf(Setting.SKIP_OPENINGS to SkipChoice.SkipOnItsOwn), chosen)
        setting(Setting.SKIP_OPENINGS).assertIsFocused()
    }

    // #75: The player's defaults come last, under their own heading, and the list scrolls down to them.
    @Test
    fun playbackScrollsDownToThePlayerDefaults() {
        compose.setContent {
            NeoTheme {
                SettingsScreen(
                    Settings(quality = QualityDefault.P720),
                    onChoose = { setting, value -> chosen += setting to value },
                    start = SettingsCategory.PLAYBACK,
                )
            }
        }
        press(Key.DirectionRight)
        press(Key.DirectionDown, times = 7)

        setting(Setting.QUALITY).assertIsFocused().assertIsDisplayed()
        compose.onNodeWithText("When an episode starts").assertIsDisplayed()
        compose.onNodeWithText("720p", useUnmergedTree = true).assertIsDisplayed()
        press(Key.DirectionCenter)
        press(Key.DirectionUp)
        press(Key.DirectionCenter)

        assertEquals(listOf(Setting.QUALITY to QualityDefault.P1080), chosen)
    }

    // Signed in, Account ends with Watching on this TV (ADR 0053). Update AniList opens its panel; Private mode
    // switches on OK, with no panel.
    @Test
    fun signedInAccountChoosesHowWatchingUpdatesAniList() {
        val account = AccountSettings(AniListProfile(7, "Hikari", null))
        compose.setContent {
            NeoTheme {
                SettingsScreen(
                    Settings(),
                    onChoose = { setting, value -> chosen += setting to value },
                    start = SettingsCategory.ACCOUNT,
                    account = account,
                )
            }
        }
        compose.onNodeWithText("When you watch").assertExists()
        // Crash reports follow the app, so they sit under their own heading, not the watching one.
        compose.onNodeWithText("This app").assertExists()
        press(Key.DirectionRight)
        press(Key.DirectionDown, times = 2)
        setting(Setting.UPDATE_ANILIST).assertIsFocused()

        press(Key.DirectionCenter)
        compose.onNodeWithText("Asks once per show, then remembers").assertExists()
        choice(Setting.UPDATE_ANILIST, UpdateAniList.ALWAYS).assertIsFocused()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        panel().assertDoesNotExist()
        setting(Setting.UPDATE_ANILIST).assertIsFocused()

        press(Key.DirectionDown)
        press(Key.DirectionCenter)

        assertEquals(listOf(Setting.UPDATE_ANILIST to UpdateAniList.ASK, Setting.PRIVATE_MODE to true), chosen)
        panel().assertDoesNotExist()
    }

    @Test
    fun privateModeOnSaysNothingGoesToAniList() {
        compose.setContent {
            NeoTheme {
                SettingsScreen(
                    Settings(privateMode = true, updateAniList = UpdateAniList.OFF),
                    onChoose = { _, _ -> },
                    start = SettingsCategory.ACCOUNT,
                    account = AccountSettings(AniListProfile(7, "Hikari", null)),
                )
            }
        }
        press(Key.DirectionRight)
        press(Key.DirectionDown, times = 3)

        setting(Setting.PRIVATE_MODE)
            .assertIsFocused()
            .assertTextContains("Nothing goes to AniList until you turn it off")
            .assertTextContains("On")
        setting(Setting.UPDATE_ANILIST).assertTextContains("Off")
    }

    @Test
    fun crashReportsAreOnByDefaultAndTurnOffWithASelect() {
        compose.setContent {
            NeoTheme {
                SettingsScreen(
                    Settings(),
                    onChoose = { setting, value -> chosen += setting to value },
                    start = SettingsCategory.ACCOUNT,
                    account = AccountSettings(AniListProfile(7, "Hikari", null)),
                )
            }
        }

        compose.onNodeWithText("Send crash reports", useUnmergedTree = true).assertExists()
        compose
            .onNode(
                hasText("On") and hasAnyAncestor(hasTestTag(settingTag(Setting.CRASH_REPORTS))),
                useUnmergedTree = true,
            ).assertExists()
        press(Key.DirectionRight)
        press(Key.DirectionDown, times = 4)
        setting(Setting.CRASH_REPORTS).assertIsFocused()
        compose
            .onNodeWithText(
                "When the app crashes, send a report so it can be fixed. It includes your AniList name and ID, device details and recent app logs",
                useUnmergedTree = true,
            ).assertExists()
        press(Key.DirectionCenter)

        assertEquals(listOf(Setting.CRASH_REPORTS to false), chosen)
    }

    @Test
    fun crashReportsShowWhenSignedOutToo() {
        compose.setContent {
            NeoTheme { SettingsScreen(Settings(crashReports = false), onChoose = { _, _ -> }, start = SettingsCategory.ACCOUNT) }
        }

        compose.onNodeWithText("Send crash reports", useUnmergedTree = true).assertExists()
        compose
            .onNode(
                hasText("Off") and hasAnyAncestor(hasTestTag(settingTag(Setting.CRASH_REPORTS))),
                useUnmergedTree = true,
            ).assertExists()
        setting(Setting.UPDATE_ANILIST).assertDoesNotExist()
        compose.onNodeWithText("This app").assertExists()

        press(Key.DirectionRight)
        compose.onNodeWithTag(SIGN_IN_ENTRY_TAG).assertIsFocused()
        press(Key.DirectionDown)
        setting(Setting.CRASH_REPORTS).assertIsFocused()
    }

    @Test
    fun signedOutAccountHasNoWatchingSettings() {
        compose.setContent {
            NeoTheme { SettingsScreen(Settings(), onChoose = { _, _ -> }, start = SettingsCategory.ACCOUNT) }
        }

        setting(Setting.UPDATE_ANILIST).assertDoesNotExist()
        setting(Setting.PRIVATE_MODE).assertDoesNotExist()
    }

    /** Opens AniList's panel from the categories and picks Sign out, which asks first. */
    private fun askSignOut() {
        press(Key.DirectionRight)
        compose.onNodeWithTag(accountTag(Service.ANILIST)).assertIsFocused()
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        compose.onNodeWithTag(SIGN_OUT_TAG).assertIsFocused()
        press(Key.DirectionCenter)
    }

    private fun signedIn(onSignOut: () -> Unit) {
        val account = AccountSettings(AniListProfile(7, "Hikari", null), onSignOut = onSignOut)
        compose.setContent {
            NeoTheme { SettingsScreen(Settings(), onChoose = { _, _ -> }, start = SettingsCategory.ACCOUNT, account = account) }
        }
        askSignOut()
    }

    @Test
    fun signOutAsksFirstWithStaySignedInFocused() {
        var signOuts = 0
        signedIn { signOuts++ }

        compose.onNodeWithTag(SIGN_OUT_DIALOG_TAG).assertIsDisplayed()
        compose.onNodeWithText("Stay signed in").assertIsFocused()
        // Focus can't wander out of the dialog.
        press(Key.DirectionLeft)
        press(Key.DirectionUp)
        compose.onNodeWithText("Stay signed in").assertIsFocused()

        press(Key.DirectionCenter)

        assertEquals(0, signOuts)
        compose.onNodeWithTag(SIGN_OUT_DIALOG_TAG).assertDoesNotExist()
        compose.onNodeWithTag(accountTag(Service.ANILIST)).assertIsFocused()
    }

    @Test
    fun backStaysSignedIn() {
        var signOuts = 0
        signedIn { signOuts++ }

        back()

        assertEquals(0, signOuts)
        compose.onNodeWithTag(SIGN_OUT_DIALOG_TAG).assertDoesNotExist()
    }

    @Test
    fun signOutInTheDialogSignsTheTvOut() {
        var signOuts = 0
        signedIn { signOuts++ }

        press(Key.DirectionRight)
        press(Key.DirectionCenter)

        assertEquals(1, signOuts)
    }

    private fun inTrouble(account: AccountSettings) {
        compose.setContent {
            NeoTheme { SettingsScreen(Settings(), onChoose = { _, _ -> }, start = SettingsCategory.ACCOUNT, account = account) }
        }
        press(Key.DirectionRight)
    }

    @Test
    fun aSignInThatRanOutSaysWhatIsWaitingAndOffersToSignInAgain() {
        var signIns = 0
        inTrouble(
            AccountSettings(
                AniListProfile(7, "Hikari", null),
                onSignIn = { signIns++ },
                signIn = SignInCheck(SignInStanding.ENDED, waiting = 3),
            ),
        )

        compose
            .onNodeWithTag(accountTag(Service.ANILIST))
            .assertTextContains("Your sign-in ran out. Changes to 3 shows are waiting here")
            .assertTextContains("Sign in again")
        press(Key.DirectionCenter)
        compose.onNodeWithTag(SIGN_IN_ENTRY_TAG).assertIsFocused().assertTextContains("Sign in again")
        compose.onNodeWithTag(SIGN_OUT_TAG).assertExists()
        press(Key.DirectionCenter)

        assertEquals(1, signIns)
    }

    @Test
    fun aServiceThatDoesNotAnswerCanBeTriedAgain() {
        val tried = mutableListOf<Service>()
        inTrouble(
            AccountSettings(
                AniListProfile(7, "Hikari", null),
                malUser = "kemuri_ml",
                discord = TvDiscord.Connected(discordUser, answered = false),
                signIn = SignInCheck(SignInStanding.NO_ANSWER),
                malDown = true,
                onTryAgain = { tried += it },
            ),
        )

        Service.entries.forEach { service ->
            compose
                .onNodeWithTag(accountTag(service))
                .assertIsFocused()
                .assertTextContains("Didn’t load", substring = true)
                .assertTextContains("Try again")
            press(Key.DirectionCenter)
            compose.onNodeWithTag(TRY_AGAIN_TAG).assertIsFocused()
            press(Key.DirectionCenter)
            compose.onNodeWithTag(accountTag(service)).assertIsFocused()
            press(Key.DirectionDown)
        }
        assertEquals(Service.entries.toList(), tried)
    }

    @Test
    fun updateAniListAndPrivateModeSayHowTheyDiffer() {
        inTrouble(AccountSettings(AniListProfile(7, "Hikari", null)))

        press(Key.DirectionDown)
        press(Key.DirectionDown)
        setting(Setting.UPDATE_ANILIST)
            .assertIsFocused()
            .assertTextContains("Only for finished episodes. Changes you make still go")
        press(Key.DirectionDown)
        setting(Setting.PRIVATE_MODE).assertTextContains("Stops every change to your list, yours too, for when others watch")
    }

    private fun withMal(
        malUser: String?,
        onRemoveMal: () -> Unit = {},
    ) {
        val account = AccountSettings(AniListProfile(7, "Hikari", null), malUser = malUser, onRemoveMal = onRemoveMal)
        compose.setContent {
            NeoTheme { SettingsScreen(Settings(), onChoose = { _, _ -> }, start = SettingsCategory.ACCOUNT, account = account) }
        }
    }

    /** From the categories to MyAnimeList's row, and OK on it. */
    private fun openMal() {
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        compose.onNodeWithTag(accountTag(Service.MAL)).assertIsFocused()
        press(Key.DirectionCenter)
    }

    private fun toRemoveMal() {
        openMal()
        compose.onNodeWithTag(MAL_REMOVE_TAG).assertIsFocused()
        press(Key.DirectionCenter)
    }

    @Test
    fun accountShowsWhoMyAnimeListIsConnectedAs() {
        withMal("kemuri_ml")

        compose
            .onNodeWithTag(accountTag(Service.MAL))
            .assertTextContains("MyAnimeList")
            .assertTextContains("kemuri_ml · Copies every change from AniList")
            .assertTextContains("Connected")
    }

    @Test
    fun withoutMyAnimeListItsRowSaysHowToConnectIt() {
        withMal(null)
        compose
            .onNodeWithTag(accountTag(Service.MAL))
            .assertTextContains("Connect it from your phone")
            .assertTextContains("Not connected")

        openMal()

        compose.onNodeWithTag(CONNECT_DIALOG_TAG).assertIsDisplayed()
        compose.onNodeWithText("Open Saikou Neo on your phone, then Profile, MyAnimeList, Connect to a TV.").assertIsDisplayed()
        compose.onNodeWithText("Done").assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithTag(CONNECT_DIALOG_TAG).assertDoesNotExist()
        compose.onNodeWithTag(accountTag(Service.MAL)).assertIsFocused()
    }

    @Test
    fun signedOutAccountHasNoMyAnimeList() {
        compose.setContent {
            NeoTheme {
                SettingsScreen(
                    Settings(),
                    onChoose = { _, _ -> },
                    start = SettingsCategory.ACCOUNT,
                    account = AccountSettings(malUser = "kemuri_ml"),
                )
            }
        }

        compose.onNodeWithTag(accountTag(Service.MAL)).assertDoesNotExist()
    }

    @Test
    fun removeMyAnimeListAsksFirstWithKeepFocused() {
        var removed = 0
        withMal("kemuri_ml") { removed++ }
        toRemoveMal()

        compose.onNodeWithTag(MAL_REMOVE_DIALOG_TAG).assertIsDisplayed()
        compose.onNodeWithText("Keep MyAnimeList").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(0, removed)
        compose.onNodeWithTag(MAL_REMOVE_DIALOG_TAG).assertDoesNotExist()
        compose.onNodeWithTag(accountTag(Service.MAL)).assertIsFocused()

        press(Key.DirectionCenter, times = 2)
        compose.onNodeWithTag(MAL_REMOVE_DIALOG_TAG).assertIsDisplayed()
        back()
        assertEquals(0, removed)
        compose.onNodeWithTag(MAL_REMOVE_DIALOG_TAG).assertDoesNotExist()
    }

    @Test
    fun removingMyAnimeListKeepsAniListAndStaysOnItsRow() {
        val account = mutableStateOf(AccountSettings())
        account.value =
            AccountSettings(
                AniListProfile(7, "Hikari", null),
                malUser = "kemuri_ml",
                onRemoveMal = { account.value = account.value.copy(malUser = null) },
            )
        compose.setContent {
            NeoTheme { SettingsScreen(Settings(), onChoose = { _, _ -> }, start = SettingsCategory.ACCOUNT, account = account.value) }
        }
        toRemoveMal()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)

        compose.onNodeWithTag(accountTag(Service.ANILIST)).assertTextContains("Connected")
        compose.onNodeWithTag(accountTag(Service.MAL)).assertIsFocused().assertTextContains("Not connected")
    }

    private val discordUser = DiscordProfile("80351110224678912", "kemuri", "Kemuri", "https://cdn.discordapp.com/embed/avatars/0.png")

    private fun withDiscord(
        discord: TvDiscord?,
        malUser: String? = "kemuri_ml",
        onDisconnect: () -> Unit = {},
    ) {
        val account =
            AccountSettings(
                AniListProfile(7, "Hikari", null),
                malUser = malUser,
                discord = discord,
                onDisconnectDiscord = onDisconnect,
            )
        compose.setContent {
            NeoTheme { SettingsScreen(Settings(), onChoose = { _, _ -> }, start = SettingsCategory.ACCOUNT, account = account) }
        }
    }

    /** From the categories to Discord's row, and OK on it. */
    private fun openDiscord() {
        press(Key.DirectionRight)
        press(Key.DirectionDown, times = 2)
        compose.onNodeWithTag(accountTag(Service.DISCORD)).assertIsFocused()
        press(Key.DirectionCenter)
    }

    private fun toDisconnectDiscord() {
        openDiscord()
        compose.onNodeWithTag(DISCORD_DISCONNECT_TAG).assertIsFocused()
        press(Key.DirectionCenter)
    }

    @Test
    fun accountShowsWhichDiscordUserIsConnected() {
        withDiscord(TvDiscord.Connected(discordUser))

        compose
            .onNodeWithTag(accountTag(Service.DISCORD))
            .assertTextContains("kemuri · Connected from your phone")
            .assertTextContains("Connected")
    }

    @Test
    fun withoutDiscordItsRowSaysHowToConnectIt() {
        withDiscord(TvDiscord.NotConnected(endedByDiscord = false))
        compose.onNodeWithTag(accountTag(Service.DISCORD)).assertTextContains("Not connected")

        openDiscord()

        compose.onNodeWithTag(CONNECT_DIALOG_TAG).assertIsDisplayed()
        compose.onNodeWithText("then Profile, Discord, Connect to a TV.", substring = true).assertIsDisplayed()
        back()
        compose.onNodeWithTag(CONNECT_DIALOG_TAG).assertDoesNotExist()
        compose.onNodeWithTag(accountTag(Service.DISCORD)).assertIsFocused()
    }

    @Test
    fun aGrantDiscordEndedAsksToConnectAgain() {
        withDiscord(TvDiscord.NotConnected(endedByDiscord = true))

        compose
            .onNodeWithTag(accountTag(Service.DISCORD))
            .assertTextContains("Discord disconnected Saikou Neo, so your status stopped")
            .assertTextContains("Connect again")
        openDiscord()
        compose.onNodeWithTag(CONNECT_DIALOG_TAG).assertIsDisplayed()
    }

    @Test
    fun discordStaysOutOfTheWayUntilItIsRead() {
        withDiscord(null)

        compose.onNodeWithTag(accountTag(Service.DISCORD)).assertDoesNotExist()
    }

    @Test
    fun disconnectDiscordAsksFirstWithStayConnectedFocused() {
        var disconnects = 0
        withDiscord(TvDiscord.Connected(discordUser)) { disconnects++ }
        toDisconnectDiscord()

        compose.onNodeWithTag(DISCORD_DISCONNECT_DIALOG_TAG).assertIsDisplayed()
        compose.onNodeWithText("Disconnect Discord?").assertIsDisplayed()
        compose.onNodeWithText("Stay connected").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(0, disconnects)
        compose.onNodeWithTag(DISCORD_DISCONNECT_DIALOG_TAG).assertDoesNotExist()
        compose.onNodeWithTag(accountTag(Service.DISCORD)).assertIsFocused()

        press(Key.DirectionCenter, times = 2)
        back()
        assertEquals(0, disconnects)
        compose.onNodeWithTag(DISCORD_DISCONNECT_DIALOG_TAG).assertDoesNotExist()
    }

    @Test
    fun disconnectingDiscordStaysOnItsRow() {
        var disconnects = 0
        val account = mutableStateOf(AccountSettings())
        account.value =
            AccountSettings(
                AniListProfile(7, "Hikari", null),
                malUser = "kemuri_ml",
                discord = TvDiscord.Connected(discordUser),
                onDisconnectDiscord = {
                    disconnects++
                    account.value = account.value.copy(discord = TvDiscord.NotConnected(endedByDiscord = false))
                },
            )
        compose.setContent {
            NeoTheme { SettingsScreen(Settings(), onChoose = { _, _ -> }, start = SettingsCategory.ACCOUNT, account = account.value) }
        }
        toDisconnectDiscord()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)

        assertEquals(1, disconnects)
        compose.onNodeWithTag(accountTag(Service.DISCORD)).assertIsFocused().assertTextContains("Not connected")
        compose.onNodeWithTag(accountTag(Service.MAL)).assertTextContains("Connected")
    }

    @Test
    fun signedOutAccountIsLaidOutAsDesigned() {
        compose.setContent {
            NeoTheme { SettingsScreen(Settings(), onChoose = { _, _ -> }, start = SettingsCategory.ACCOUNT) }
        }

        compose.onNodeWithText("Sign in with AniList").assertIsDisplayed().assertLeftPositionInRootIsEqualTo(312.dp)
        compose.onNodeWithText("Your list, your place and your ratings, the same on every device.").assertIsDisplayed()
        compose.onNodeWithText("MyAnimeList and Discord connect from your phone after this.", substring = true).assertIsDisplayed()
        compose.onNodeWithTag(SIGN_IN_LOGO_TAG, useUnmergedTree = true).assertExists()
        compose.onNodeWithTag(SIGN_IN_ENTRY_TAG).assertIsDisplayed()
    }

    @Test
    fun signingOutFocusesSignInAndLeftGoesBackToTheCategories() {
        val account = mutableStateOf(AccountSettings())
        account.value = AccountSettings(AniListProfile(7, "Hikari", null), onSignOut = { account.value = AccountSettings() })
        compose.setContent {
            NeoTheme { SettingsScreen(Settings(), onChoose = { _, _ -> }, start = SettingsCategory.ACCOUNT, account = account.value) }
        }
        askSignOut()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)

        compose.onNodeWithText("Sign in with AniList").assertIsDisplayed()
        compose.onNodeWithTag(SIGN_IN_ENTRY_TAG).assertIsFocused()
        press(Key.DirectionLeft)
        category(SettingsCategory.ACCOUNT).assertIsFocused()
    }

    @Test
    fun canOpenOnAnotherCategory() {
        compose.setContent { NeoTheme { SettingsScreen(Settings(), onChoose = { _, _ -> }, start = SettingsCategory.PLAYBACK) } }

        category(SettingsCategory.PLAYBACK).assertIsFocused().assertIsSelected()
        category(SettingsCategory.BROWSING).assertIsNotSelected()
    }

    @Test
    fun laysOutTitleCategoriesAndSettingsAsDesigned() {
        show()

        compose.onNodeWithText("Settings").assertLeftPositionInRootIsEqualTo(48.dp).assertTopPositionInRootIsEqualTo(36.dp)
        category(SettingsCategory.BROWSING)
            .assertLeftPositionInRootIsEqualTo(48.dp)
            .assertTopPositionInRootIsEqualTo(100.dp)
            .assertWidthIsEqualTo(228.dp)
            .assertHeightIsEqualTo(47.dp)
        category(SettingsCategory.SCHEDULE).assertTopPositionInRootIsEqualTo(151.dp)
        category(SettingsCategory.PLAYBACK).assertTopPositionInRootIsEqualTo(202.dp)
        category(SettingsCategory.SUBTITLES).assertTopPositionInRootIsEqualTo(253.dp)
        category(SettingsCategory.SOURCES).assertTopPositionInRootIsEqualTo(304.dp)
        setting(Setting.SPOTLIGHT).assertLeftPositionInRootIsEqualTo(312.dp).assertWidthIsEqualTo(600.dp)
    }

    @Test
    fun thePanelTakesTheRightOfTheScreen() {
        show(start = SettingsCategory.PLAYBACK)

        openFirstSetting()

        panel().assertLeftPositionInRootIsEqualTo(572.dp).assertWidthIsEqualTo(372.dp)
        choice(Setting.SKIP_OPENINGS, SkipChoice.Ask).assertLeftPositionInRootIsEqualTo(590.dp).assertHeightIsEqualTo(57.dp)
    }

    @Test
    fun eachSettingShowsItsValueAndTheFocusedOneItsHelp() {
        show()
        val help = compose.onNodeWithText("The big artwork at the top of Home", substring = true, useUnmergedTree = true)

        compose.onNodeWithText("Spotlight", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Changes by itself", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Move less", useUnmergedTree = true).assertIsDisplayed()
        help.assertDoesNotExist()
        press(Key.DirectionRight)
        help.assertIsDisplayed()
    }

    @Test
    fun browsingHoldsOnlyBrowsingSettings() {
        show()

        compose.onNodeWithTag(RUN_SETUP_TAG).assertDoesNotExist()
    }

    @Test
    fun runSetupAgainSitsUnderThisAppInAccountSignedInOrNot() {
        show(start = SettingsCategory.ACCOUNT)
        compose.onNodeWithText("This app").assertIsDisplayed()
        compose.onNodeWithTag(RUN_SETUP_TAG).assert(hasText("Run setup again"))
        press(Key.DirectionRight)
        press(Key.DirectionDown, times = 2)
        compose.onNodeWithTag(RUN_SETUP_TAG).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, setupRuns)
    }

    @Test
    fun signedInRunSetupAgainComesAfterCrashReports() {
        compose.setContent {
            NeoTheme {
                SettingsScreen(
                    Settings(),
                    onChoose = { setting, value -> chosen += setting to value },
                    start = SettingsCategory.ACCOUNT,
                    account = AccountSettings(AniListProfile(7, "Hikari", null)),
                    onRunSetup = { setupRuns++ },
                )
            }
        }
        press(Key.DirectionRight)
        press(Key.DirectionDown, times = 5)
        compose.onNodeWithTag(RUN_SETUP_TAG).assertIsFocused()
        press(Key.DirectionCenter)

        assertEquals(1, setupRuns)
        assertEquals(emptyList<Pair<Setting, Any>>(), chosen)
    }

    @Test
    fun focusingACategoryShowsItsSettings() {
        show(Settings(stillWatching = StillWatching.NEVER))

        press(Key.DirectionDown, times = 2)

        category(SettingsCategory.PLAYBACK).assertIsFocused().assertIsSelected()
        category(SettingsCategory.BROWSING).assertIsNotSelected()
        compose.onNodeWithText("Still watching?").assertIsDisplayed()
        compose.onNodeWithText("Never").assertIsDisplayed()
        setting(Setting.UNAIRED_ANIME).assertDoesNotExist()
    }

    @Test
    fun selectOpensEveryChoiceWithTheCurrentOneMarked() {
        show(start = SettingsCategory.PLAYBACK)

        openFirstSetting()

        panel().assertIsDisplayed()
        choice(Setting.SKIP_OPENINGS, SkipChoice.Ask).assertIsFocused().assertIsSelected()
        choice(Setting.SKIP_OPENINGS, SkipChoice.Never).assertIsNotSelected()
    }

    @Test
    fun selectingAChoiceSetsItAndClosesThePanel() {
        show(start = SettingsCategory.PLAYBACK)

        openFirstSetting()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)

        assertEquals(listOf(Setting.SKIP_OPENINGS to SkipChoice.SkipOnItsOwn), chosen)
        panel().assertDoesNotExist()
        setting(Setting.SKIP_OPENINGS).assertIsFocused()
    }

    @Test
    fun backClosesThePanelWithoutChangingAnything() {
        show(start = SettingsCategory.PLAYBACK)

        openFirstSetting()
        press(Key.DirectionDown)
        back()

        assertEquals(emptyList<Pair<Setting, Any>>(), chosen)
        panel().assertDoesNotExist()
        setting(Setting.SKIP_OPENINGS).assertIsFocused()
    }

    @Test
    fun focusStaysInThePanelWhileItsOpen() {
        show(start = SettingsCategory.PLAYBACK)

        openFirstSetting()
        press(Key.DirectionLeft)
        press(Key.DirectionUp)

        choice(Setting.SKIP_OPENINGS, SkipChoice.Ask).assertIsFocused()
    }

    @Test
    fun leftFromASettingGoesBackToItsCategory() {
        show()

        press(Key.DirectionDown, times = 2)
        press(Key.DirectionRight)
        setting(Setting.SKIP_OPENINGS).assertIsFocused()
        press(Key.DirectionLeft)

        category(SettingsCategory.PLAYBACK).assertIsFocused()
    }

    // Playback follows Schedule, as on the board.
    @Test
    fun playbackHasSubOrDub() {
        show()

        press(Key.DirectionDown, times = 2)

        category(SettingsCategory.PLAYBACK).assertIsFocused().assertIsSelected()
        compose.onNodeWithText("Sub or dub").assertIsDisplayed()
        compose.onNodeWithText("Both").assertIsDisplayed()
    }

    @Test
    fun subOrDubOffersSubDubAndBoth() {
        show()

        press(Key.DirectionDown, times = 2)
        press(Key.DirectionRight)
        // When you watch comes first (ADR 0055).
        press(Key.DirectionDown, times = 5)
        press(Key.DirectionCenter)

        // Both is last and marked, with Dub and then Sub above it.
        choice(Setting.SUB_OR_DUB, SubOrDub.BOTH).assertIsFocused().assertIsSelected()
        press(Key.DirectionUp)
        choice(Setting.SUB_OR_DUB, SubOrDub.DUB).assertIsFocused().assertIsNotSelected()
        press(Key.DirectionUp)
        choice(Setting.SUB_OR_DUB, SubOrDub.SUB).assertIsFocused().assertIsNotSelected()
        compose.onNodeWithText("Sub").assertIsDisplayed()
    }

    @Test
    fun choosingDubSetsIt() {
        show()

        press(Key.DirectionDown, times = 2)
        press(Key.DirectionRight)
        // When you watch comes first (ADR 0055).
        press(Key.DirectionDown, times = 5)
        press(Key.DirectionCenter)
        press(Key.DirectionUp)
        press(Key.DirectionCenter)

        assertEquals(listOf(Setting.SUB_OR_DUB to SubOrDub.DUB), chosen)
        setting(Setting.SUB_OR_DUB).assertIsFocused()
    }

    @Test
    fun theChosenEditionShowsAsTheValue() {
        show(Settings(subOrDub = SubOrDub.DUB))

        press(Key.DirectionDown, times = 2)

        compose.onNodeWithText("Dub").assertIsDisplayed()
    }

    private fun tickList(list: TickList) = compose.onNodeWithTag(tickListTag(list))

    private fun tickItem(
        list: TickList,
        item: Any,
    ) = compose.onNodeWithTag(tickItemTag(list, item))

    // Schedule comes after Browsing, with Releases, Formats, Donghua and Short episodes.
    @Test
    fun scheduleListsItsRowsWithTheirValues() {
        show()

        press(Key.DirectionDown)

        category(SettingsCategory.SCHEDULE).assertIsFocused().assertIsSelected()
        tickList(TickList.RELEASES).assertTextContains("All")
        tickList(TickList.FORMATS).assertTextContains("All")
        setting(Setting.CHINESE_ANIMATION).assertTextContains("Donghua").assertTextContains("Off")
        setting(Setting.SHORT_EPISODES).assertTextContains("On")
        press(Key.DirectionRight)
        tickList(TickList.RELEASES).assertIsFocused().assertTextContains("Sub always shows. Add raw episodes or dubs")
        press(Key.DirectionDown, times = 3)
        setting(Setting.SHORT_EPISODES).assertIsFocused().assertTextContains("Episodes under 15 minutes")
        press(Key.DirectionDown)
        setting(Setting.CLOCK).assertIsFocused().assertTextContains("This TV’s setting")
        press(Key.DirectionDown)
        setting(Setting.WEEK_START).assertIsFocused().assertTextContains("Monday")
    }

    private fun showSchedule(schedule: ScheduleSettings) {
        show(Settings(schedule = schedule))
        press(Key.DirectionDown)
    }

    @Test
    fun aTickListSaysAllWhenEverythingIsTicked() {
        showSchedule(ScheduleSettings())

        compose.onAllNodesWithText("All").assertCountEquals(2)
    }

    @Test
    fun aTickListNamesOneOrTwoTicked() {
        showSchedule(ScheduleSettings(rawEpisodes = false, formats = setOf(ShowFormat.TV, ShowFormat.MOVIE)))

        compose.onNodeWithText("Dub").assertIsDisplayed()
        compose.onNodeWithText("TV, Movie").assertIsDisplayed()
    }

    @Test
    fun aTickListCountsMoreThanTwo() {
        showSchedule(ScheduleSettings(formats = ShowFormat.entries.toSet() - ShowFormat.TV - ShowFormat.SPECIAL))

        compose.onNodeWithText("4 of 6").assertIsDisplayed()
    }

    @Test
    fun releasesWithNothingTickedReadsSubOnly() {
        showSchedule(ScheduleSettings(rawEpisodes = false, dubs = false))

        compose.onNodeWithText("Sub only").assertIsDisplayed()
    }

    @Test
    fun releasesOpensItsTickListWithRawEpisodesFocused() {
        showSchedule(ScheduleSettings(rawEpisodes = false))

        press(Key.DirectionRight)
        press(Key.DirectionCenter)

        panel().assertIsDisplayed().assertLeftPositionInRootIsEqualTo(572.dp).assertWidthIsEqualTo(372.dp)
        compose.onNodeWithText("Sub always shows. Tick what else to list.").assertIsDisplayed()
        tickItem(TickList.RELEASES, ScheduleRelease.RAW).assertIsFocused().assertIsOff().assertHeightIsEqualTo(60.dp)
        tickItem(TickList.RELEASES, ScheduleRelease.DUB).assertIsOn()
        compose.onNodeWithText("Japanese audio, before subtitles are out", useUnmergedTree = true).assertIsDisplayed()
    }

    // OK ticks or unticks and saves at once; the panel stays open until Back.
    @Test
    fun okTicksAndThePanelStaysOpenUntilBack() {
        showSchedule(ScheduleSettings())

        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)

        assertEquals(listOf(Triple<TickList, Any, Boolean>(TickList.RELEASES, ScheduleRelease.DUB, false)), ticks)
        tickItem(TickList.RELEASES, ScheduleRelease.DUB).assertIsFocused()
        back()
        panel().assertDoesNotExist()
        tickList(TickList.RELEASES).assertIsFocused()
    }

    @Test
    fun theLastTickedFormatCantBeUnticked() {
        showSchedule(ScheduleSettings(formats = setOf(ShowFormat.TV)))

        press(Key.DirectionRight)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        tickItem(TickList.FORMATS, ShowFormat.TV).assertIsFocused().assertIsOn()
        compose.onNodeWithText("Keep at least one ticked", useUnmergedTree = true).assertIsDisplayed()
        // Formats are just their names, with no help lines.
        tickItem(TickList.FORMATS, ShowFormat.ONA).assertHeightIsEqualTo(60.dp)
        compose.onNodeWithText("Made for streaming", useUnmergedTree = true).assertDoesNotExist()
        press(Key.DirectionCenter)

        assertEquals(emptyList<Triple<TickList, Any, Boolean>>(), ticks)
        tickItem(TickList.FORMATS, ShowFormat.TV).assertIsOn()
    }

    @Test
    fun chineseAnimationFlipsWithOneSelectAndShowsItsState() {
        showSchedule(ScheduleSettings())

        press(Key.DirectionRight)
        press(Key.DirectionDown, times = 2)
        press(Key.DirectionCenter)

        panel().assertDoesNotExist()
        assertEquals(listOf(Setting.CHINESE_ANIMATION to true), chosen)
        setting(Setting.CHINESE_ANIMATION).assertIsFocused()
    }

    @Test
    fun everySettingWithTwoValuesFlipsOnSelectAndEveryOtherOpensAPanel() {
        val flipping = Setting.entries.filter { it.choices.size == 2 }
        assertEquals(
            setOf(
                Setting.UNAIRED_ANIME,
                Setting.UPCOMING_EPISODES,
                Setting.HIDE_SPOILERS,
                Setting.CHINESE_ANIMATION,
                Setting.SHORT_EPISODES,
                Setting.PRIVATE_MODE,
                Setting.CRASH_REPORTS,
                Setting.SUBTITLES,
                Setting.TITLE_ARTWORK,
                Setting.MOVE_LESS,
                Setting.WEEK_START,
            ),
            flipping.toSet(),
        )
    }

    @Test
    fun hideSpoilersFlipsOnOneSelectWithNoSheet() {
        show()

        press(Key.DirectionRight)
        press(Key.DirectionDown, times = 7)
        setting(Setting.HIDE_SPOILERS).assertIsFocused()
        press(Key.DirectionCenter)

        panel().assertDoesNotExist()
        assertEquals(listOf(Setting.HIDE_SPOILERS to true), chosen)
    }

    @Test
    fun subtitlesOnOrOffSitsInSubtitlesAndFlipsBetweenItsTwoValues() {
        show(start = SettingsCategory.SUBTITLES)

        press(Key.DirectionRight)
        setting(Setting.SUBTITLES).assertIsFocused()
        press(Key.DirectionCenter)

        panel().assertDoesNotExist()
        assertEquals(listOf(Setting.SUBTITLES to SubtitlesDefault.OFF), chosen)
    }

    @Test
    fun subtitleLanguageOpensItsChoicesUnderSubtitles() {
        show(start = SettingsCategory.SUBTITLES)

        press(Key.DirectionRight)
        press(Key.DirectionDown)
        setting(Setting.SUBTITLE_LANGUAGE).assertIsFocused()
        press(Key.DirectionCenter)
        panel().assertExists()
        press(Key.DirectionDown, times = 2)
        press(Key.DirectionCenter)

        assertEquals(listOf(Setting.SUBTITLE_LANGUAGE to SubtitleLanguage.SPANISH), chosen)
    }

    /** Shows Settings, runs [before], then recreates it as after the app was killed. */
    private fun recreate(
        start: SettingsCategory = SettingsCategory.BROWSING,
        before: () -> Unit,
    ) {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { NeoTheme { SettingsScreen(Settings(), onChoose = { _, _ -> }, start = start) } }
        before()
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
    }

    @Test
    fun focusStaysOnASettingAfterRecreation() {
        recreate {
            press(Key.DirectionDown, times = 2)
            press(Key.DirectionRight)
        }

        setting(Setting.SKIP_OPENINGS).assertIsFocused()
    }

    @Test
    fun focusStaysOnACategoryAfterRecreation() {
        recreate { press(Key.DirectionDown, times = 2) }

        category(SettingsCategory.PLAYBACK).assertIsFocused()
    }

    @Test
    fun anOpenPanelKeepsFocusAfterRecreation() {
        recreate(SettingsCategory.PLAYBACK) {
            openFirstSetting()
            press(Key.DirectionDown)
        }

        choice(Setting.SKIP_OPENINGS, SkipChoice.Ask).assertIsFocused()
    }

    // #860
    @Test
    fun browsingStartsWithHomeAndCountsItsRows() {
        val settings = mutableStateOf(Settings(homeRows = setOf(HomeRow.TRENDING, HomeRow.POPULAR)))
        val ticks = mutableListOf<Triple<TickList, Any, Boolean>>()
        compose.setContent {
            NeoTheme {
                SettingsScreen(
                    settings.value,
                    onChoose = { setting, value -> chosen += setting to value },
                    onTick = { list, item, on -> ticks += Triple(list, item, on) },
                )
            }
        }
        press(Key.DirectionRight)
        setting(Setting.SPOTLIGHT).assertIsFocused()
        press(Key.DirectionCenter)
        choice(Setting.SPOTLIGHT, SpotlightChoice.CHANGES).assertIsFocused()
        press(Key.DirectionDown, times = 2)
        press(Key.DirectionCenter)
        assertEquals(listOf(Setting.SPOTLIGHT to SpotlightChoice.OFF), chosen)

        press(Key.DirectionDown)
        compose.onNodeWithTag(tickListTag(TickList.HOME_ROWS)).assertIsFocused().assertTextContains("2 of 4")
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf(Triple(TickList.HOME_ROWS, HomeRow.TRENDING, false)), ticks.toList<Any>())
        back()
        press(Key.DirectionDown)
        setting(Setting.OPEN_ON).assertIsFocused()
    }
}
