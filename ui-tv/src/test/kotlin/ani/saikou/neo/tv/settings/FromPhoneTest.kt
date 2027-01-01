package ani.saikou.neo.tv.settings

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import ani.saikou.neo.shared.pairing.PairedPhoneRow
import ani.saikou.neo.shared.pairing.PairedPhonesState
import ani.saikou.neo.shared.settings.Settings
import ani.saikou.neo.shared.sources.ChoiceStatus
import ani.saikou.neo.shared.sources.FromPhoneNote
import ani.saikou.neo.shared.sources.FromPhoneState
import ani.saikou.neo.shared.sources.InstallOutcome
import ani.saikou.neo.shared.sources.InstalledSource
import ani.saikou.neo.shared.sources.ListedSource
import ani.saikou.neo.shared.sources.PickedSources
import ani.saikou.neo.shared.sources.SourceProblem
import ani.saikou.neo.shared.sources.SourcesState
import ani.saikou.neo.tv.setup.SetupChrome
import ani.saikou.neo.tv.theme.NeoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private val demo = InstalledSource("ani.saikou.neo.demo", "Demo source", "0.9.0")
private const val LIST = "https://example.com/list.json"
private val picked =
    PickedSources.FromList(
        LIST,
        listOf(
            ListedSource("ani.saikou.neo.sample", "Sample source", "2.1.0", 1, "https://example.com/sample.apk"),
            ListedSource(demo.id, demo.name, "1.0.0", 1, "https://example.com/demo.apk"),
        ),
    )

private val arriving = listOf(ChoiceStatus.New, ChoiceStatus.Update(from = "0.9.0"))

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class FromPhoneTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val state = mutableStateOf<FromPhoneState?>(null)
    private val installedSources = mutableStateOf(emptyList<InstalledSource>())
    private var opened = 0
    private var matched = 0
    private var installed = 0
    private var closed = 0
    private var noMatch = 0

    private fun show(
        sources: List<InstalledSource> = listOf(demo),
        intoSources: Boolean = true,
        phones: PairedPhones = PairedPhones(),
    ) {
        installedSources.value = sources
        compose.setContent {
            NeoTheme {
                SettingsScreen(
                    Settings(),
                    onChoose = { _, _ -> },
                    sources = SourcesState(installedSources.value),
                    phones = phones,
                    sourceActions = SourceActions(onFromPhone = { opened++ }),
                    fromPhone =
                        FromPhone(
                            state.value,
                            onMatch = { matched++ },
                            onInstall = { installed++ },
                            onNoMatch = { noMatch++ },
                            onClose = {
                                closed++
                                state.value = null
                            },
                        ),
                )
            }
        }
        if (intoSources) {
            // Down to Sources, after Browsing, Schedule, Playback and Subtitles, then into it.
            press(Key.DirectionDown, times = 4)
            press(Key.DirectionRight)
        }
    }

    private fun press(
        key: Key,
        times: Int = 1,
    ) = repeat(times) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun openFromPhone() {
        press(Key.DirectionDown)
        compose.onNodeWithTag(ADD_SOURCE_TAG).assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithTag(FROM_PHONE_ENTRY_TAG).assertIsFocused()
        press(Key.DirectionCenter)
    }

    private fun set(next: FromPhoneState?) {
        state.value = next
        compose.waitForIdle()
    }

    private fun text(text: String) = compose.onNodeWithText(text, useUnmergedTree = true)

    @Test
    fun sendFromMyPhoneIsFirstInAddASourceAndOpensTheBoard() {
        show()
        openFromPhone()

        assertEquals(1, opened)
    }

    // A paired phone can send a source as it is, so there's no code to scan.
    @Test
    fun withAPairedPhoneItWaitsForItAndLeavesOnceASourceArrives() {
        show(phones = PairedPhones(PairedPhonesState(listOf(PairedPhoneRow("phone-1", "Pixel 9", 1_795_000_000)))))
        openFromPhone()

        compose.onNodeWithTag(WAITING_FOR_PHONE_TAG).assertIsDisplayed()
        text("Use a code instead").assertIsDisplayed()
        assertEquals(0, opened)

        installedSources.value = listOf(demo, demo.copy(id = "ani.saikou.neo.sample"))
        compose.waitForIdle()
        compose.onNodeWithTag(WAITING_FOR_PHONE_TAG).assertDoesNotExist()
        compose.onNodeWithTag(ADD_SOURCE_TAG).assertIsFocused()
    }

    @Test
    fun backStopsWaitingForThePhoneAndACodeStillWorks() {
        show(phones = PairedPhones(PairedPhonesState(listOf(PairedPhoneRow("phone-1", "Pixel 9", 1_795_000_000)))))
        openFromPhone()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithTag(WAITING_FOR_PHONE_TAG).assertDoesNotExist()
        compose.onNodeWithTag(ADD_SOURCE_TAG).assertIsFocused()

        press(Key.DirectionCenter, times = 2)
        press(Key.DirectionCenter)
        assertEquals(1, opened)
    }

    @Test
    fun withNoSourcesItIsTheFirstButton() {
        show(sources = emptyList())

        compose.onNodeWithTag(FROM_PHONE_ENTRY_TAG).assertIsFocused()
    }

    @Test
    fun theBoardShowsTheCodeAndBackLeaves() {
        show()
        set(FromPhoneState.Waiting("qr", "K74Q9M", 590))

        text("Pick sources on your phone").assertIsDisplayed()
        text("Get a new code").assertIsDisplayed()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()

        assertEquals(1, closed)
    }

    // The phone has Send a source on Home before any TV is paired, and in a paired TV's options (#753).
    @Test
    fun theStepsSayWhereThePhoneHasSendASource() {
        show()
        set(FromPhoneState.Waiting("qr", "K74Q9M", 590))

        text("Choose Send a source on Home or in this TV’s options, then scan this code.").assertIsDisplayed()
    }

    @Test
    fun eachWayThePhoneLeftHasItsOwnNoteUnderTheCode() {
        show()
        val notes =
            mapOf(
                FromPhoneNote.CodesDontMatch to "Your phone said the codes don’t match. Nothing was sent.",
                FromPhoneNote.ClosedOnPhone to "Send a source was closed on your phone.",
                FromPhoneNote.PhoneTookTooLong to "Your phone took too long to send anything.",
                FromPhoneNote.TvTookTooLong to "It matches wasn’t chosen here in time.",
                FromPhoneNote.CouldntUse to "This TV couldn’t use what your phone sent.",
                FromPhoneNote.LostConnection to "Lost the connection to your phone.",
            )
        notes.forEach { (note, wording) ->
            set(FromPhoneState.Waiting("qr", "K74Q9M", 590, note = note))

            text(wording).assertIsDisplayed()
            text("Scan this code again to try once more.").assertIsDisplayed()
            compose.onAllNodesWithText("Pairing was", substring = true, useUnmergedTree = true).assertCountEquals(0)
        }
    }

    @Test
    fun itMatchesOnTheTvIsFocusedAndConfirms() {
        show()
        set(FromPhoneState.CheckCode("482913"))

        text("482 913").assertIsDisplayed()
        text("Choose It matches on your phone too").assertIsDisplayed()
        press(Key.DirectionCenter)

        assertEquals(1, matched)
    }

    @Test
    fun onceConfirmedItWaitsForThePhone() {
        show()
        set(FromPhoneState.CheckCode("482913", confirmed = true))

        text("Waiting for your phone to confirm too").assertIsDisplayed()
    }

    @Test
    fun whatArrivedShowsNewAndUpdateWithInstallFocused() {
        show()
        set(FromPhoneState.Confirm(picked, arriving))

        text("From your phone").assertIsDisplayed()
        text(
            "Your phone sent 2 sources from example.com. Sources can go online and supply video, so add them only if you know where they came from.",
        ).assertIsDisplayed()
        text("New, version 2.1.0").assertIsDisplayed()
        text("Update from 0.9.0 to 1.0.0").assertIsDisplayed()
        press(Key.DirectionCenter)

        assertEquals(1, installed)
    }

    @Test
    fun okHeldOnCancelWhenPicksArriveDoesNotInstall() {
        show()
        set(FromPhoneState.Picking("482913"))
        compose.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        compose.waitForIdle()

        set(FromPhoneState.Confirm(picked, arriving))
        compose.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        compose.waitForIdle()

        assertEquals(0, installed)
        assertEquals(0, closed)
    }

    @Test
    fun okHeldWhileTheCodeArrivesDoesNotConfirmIt() {
        show()
        set(FromPhoneState.Connecting)
        compose.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        compose.waitForIdle()

        set(FromPhoneState.CheckCode("482913"))
        compose.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        compose.waitForIdle()

        assertEquals(0, matched)
    }

    @Test
    fun cancelOnTheCodeTellsThePhoneItDoesNotMatch() {
        show()
        set(FromPhoneState.CheckCode("482913"))

        press(Key.DirectionRight)
        press(Key.DirectionCenter)

        assertEquals(1, noMatch)
        assertEquals(1, closed)
    }

    @Test
    fun manySourcesStillShowInstallAndEachCanBeReached() {
        val many =
            PickedSources.FromList(
                LIST,
                (1..50).map { ListedSource("ani.saikou.neo.s$it", "Source $it", "1.0.0", 1, "https://example.com/s$it.apk") },
            )
        show()
        set(FromPhoneState.Confirm(many, List(50) { ChoiceStatus.New }))

        text("Add 50 sources").assertIsDisplayed()
        text("No thanks").assertIsDisplayed()
        // Up into the list, then down through it: every source scrolls into view.
        press(Key.DirectionUp)
        press(Key.DirectionDown, times = 49)
        text("Source 50").assertIsDisplayed()
    }

    @Test
    fun theSiteTheSourcesComeFromIsShown() {
        show()
        set(FromPhoneState.Confirm(PickedSources.OneApk("https://files.example.org/x?y/Official.apk"), listOf(null)))

        text("x from files.example.org").assertIsDisplayed()
    }

    @Test
    fun aDowngradeOrAVersionForAnotherAppIsShownAsSuchAndNotCounted() {
        show()
        set(
            FromPhoneState.Confirm(
                picked,
                listOf(ChoiceStatus.CantUse(SourceProblem.BUILT_FOR_NEWER_APP), ChoiceStatus.Installed),
            ),
        )

        text("Needs a newer version of the app").assertIsDisplayed()
        text("Already installed").assertIsDisplayed()
        text("Close").assertIsDisplayed()
        press(Key.DirectionCenter)

        assertEquals(0, installed)
        assertEquals(1, closed)
    }

    @Test
    fun installCountsOnlyWhatCanBeInstalled() {
        show()
        set(FromPhoneState.Confirm(picked, listOf(ChoiceStatus.New, ChoiceStatus.Installed)))

        text("Add it").assertIsDisplayed()
    }

    @Test
    fun whileInstallingEachSourceSaysWhereItIs() {
        show()
        set(FromPhoneState.Installing(picked, listOf(null, null)))

        text("Installing 1 of 2. Keep this screen open.").assertIsDisplayed()
        text("Waiting").assertIsDisplayed()
    }

    @Test
    fun aFailureNamesTheSourceAndSaysWhyThenDoneCloses() {
        show()
        set(
            FromPhoneState.Installing(
                picked,
                listOf(InstallOutcome.Installed(demo.copy(id = "ani.saikou.neo.sample", version = "2.1.0")), InstallOutcome.NotTheSource),
            ),
        )

        text("1 of 2 sources installed.").assertIsDisplayed()
        text("Its file isn’t the source the list names").assertIsDisplayed()
        press(Key.DirectionCenter)

        assertEquals(1, closed)
    }

    @Test
    fun withinSetupTheCheckCodeKeepsSetupsEyebrow() {
        compose.setContent {
            NeoTheme {
                FromPhoneBoard(
                    FromPhone(FromPhoneState.CheckCode("482913")),
                    SetupChrome("Setup · 3 of 3", "Add a source to start watching") {},
                )
            }
        }

        text("SETUP · 3 OF 3").assertIsDisplayed()
        text("482 913").assertIsDisplayed()
        compose.onAllNodesWithText("Add a source to start watching").assertCountEquals(0)
    }
}
