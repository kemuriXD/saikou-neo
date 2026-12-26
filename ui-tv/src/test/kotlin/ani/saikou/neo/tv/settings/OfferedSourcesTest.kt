package ani.saikou.neo.tv.settings

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import ani.saikou.neo.shared.pairing.IdentityKey
import ani.saikou.neo.shared.pairing.PairedPhone
import ani.saikou.neo.shared.sources.ChoiceStatus
import ani.saikou.neo.shared.sources.FromPhoneState
import ani.saikou.neo.shared.sources.InstalledSource
import ani.saikou.neo.shared.sources.ListedSource
import ani.saikou.neo.shared.sources.PickedSources
import ani.saikou.neo.shared.sources.SourceDownloads
import ani.saikou.neo.shared.sources.SourceStore
import ani.saikou.neo.shared.sources.SourcesFromPhoneViewModel
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoButton
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Sources a paired phone sent without a code (#773). */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class OfferedSourcesTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val phone = PairedPhone("phone-1", "Pixel 9", IdentityKey(ByteArray(65)), 100)
    private val other = PairedPhone("phone-2", "Old phone", IdentityKey(ByteArray(65)), 100)
    private val picked =
        PickedSources.FromList(
            "https://example.com/list.json",
            listOf(ListedSource("com.example.fresh", "Fresh source", "1.0.0", 1, "https://example.com/fresh.apk")),
        )

    @Test
    fun onlyOnePhonesSourcesShowAndTheyNeverChangeOnScreen() {
        val host = OfferedSourcesHost().apply { busy = false }

        assertTrue(host.offer(phone, picked))
        val shown = host.open

        assertFalse(host.offer(other, picked))
        assertFalse(host.offer(phone, PickedSources.OneApk("https://example.com/other.apk")))
        // The phone missed the answer and sent them again.
        assertTrue(host.offer(phone, picked))
        assertEquals(shown, host.open)

        host.close()
        assertTrue(host.offer(other, picked))
    }

    @Test
    fun nothingShowsWhileTheTvIsBusyOrTheBoardIsInUse() {
        val host = OfferedSourcesHost()
        assertFalse(host.offer(phone, picked))

        host.busy = false
        host.boardInUse = true
        assertFalse(host.offer(phone, picked))
        assertNull(host.open)

        host.boardInUse = false
        assertTrue(host.offer(phone, picked))
    }

    @Test
    fun aBoardIsInUseOnlyWhileAPhoneIsOnIt() {
        val without = listOf(FromPhoneState.Starting, FromPhoneState.Waiting("", "ABC234", 600), FromPhoneState.Expired("ABC234"))
        val with = listOf(FromPhoneState.Connecting, FromPhoneState.Picking("123456"), FromPhoneState.Confirm(picked, listOf(null)))
        assertTrue(without.none { it.hasPhone })
        assertTrue(with.all { it.hasPhone })
    }

    @Test
    fun aPhoneWhoseSourcesKeepBeingCancelledWaitsLongerEachTime() {
        var now = 0L
        val host = OfferedSourcesHost { now }.apply { busy = false }

        repeat(2) {
            assertTrue(host.offer(phone, picked))
            host.decline()
        }
        assertFalse(host.offer(phone, picked))
        assertTrue("Other phones don't wait", host.offer(other, picked))
        host.close()

        now += 60_000
        assertTrue(host.offer(phone, picked))
        host.decline()
        now += 60_000
        assertFalse(host.offer(phone, picked))
        now += 60_000
        assertTrue(host.offer(phone, picked))

        // Install starts it afresh.
        host.accept()
        host.close()
        assertTrue(host.offer(phone, picked))
        host.decline()
        assertTrue(host.offer(phone, picked))
    }

    @Test
    fun onceEverySourceWasTriedTheSameListOpensAgain() {
        val host = OfferedSourcesHost().apply { busy = false }
        assertTrue(host.offer(phone, picked))
        val first = host.open
        host.finished = true

        assertTrue(host.offer(phone, picked))

        assertNotSame(first, host.open)
        assertFalse(host.finished)
    }

    @Test
    fun itTakesTheRemoteFromAnOpenSidePanelAndGivesItBackWhereItWas() {
        val host = OfferedSourcesHost()
        val chosen = FocusRequester()
        compose.setContent {
            NeoTheme {
                Box(Modifier.fillMaxSize()) {
                    SidePanel("Under", 300.dp, active = true, onClose = {}, modifier = Modifier) {
                        NeoButton("First", onClick = {})
                        NeoButton("Second", onClick = {}, modifier = Modifier.focusRequester(chosen))
                    }
                    OfferedSourcesPanel(host, busy = false, newModel = ::model)
                }
            }
        }
        compose.runOnIdle { chosen.requestFocus() }
        compose.runOnIdle { assertTrue(host.offer(phone, picked)) }
        compose.waitForIdle()

        compose.onNodeWithText("From Pixel 9", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Cancel").assertIsFocused()

        settle()
        press(Key.DirectionCenter)
        settle()

        assertNull(host.open)
        compose.onNodeWithText("From Pixel 9", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("Second").assertIsFocused()
    }

    @Test
    fun pressesMeantForTheScreenUnderneathDoNothingUntilTheRemoteIsStill() {
        val host = OfferedSourcesHost()
        compose.setContent { NeoTheme { OfferedSourcesPanel(host, busy = false, newModel = ::model) } }
        compose.runOnIdle { host.offer(phone, picked) }
        compose.waitForIdle()

        // Up is Install from Cancel.
        press(Key.DirectionUp)
        press(Key.DirectionCenter)
        press(Key.Back)
        compose.onNodeWithText("Cancel").assertIsFocused()
        assertNotNull(host.open)

        settle()
        press(Key.DirectionUp)
        compose.onNodeWithText("Install 1 source").assertIsFocused()
    }

    @Test
    fun backPressedBeforeThePanelHasFocusDoesNotCloseIt() {
        val state = FromPhoneState.Confirm(picked, listOf(ChoiceStatus.New))
        var closed = 0
        compose.setContent {
            NeoTheme {
                Box(Modifier.fillMaxSize()) { FromPhonePanel(FromPhone(state, onClose = { closed++ }), pairedPhone = "Pixel 9") }
            }
        }

        // Back that no button had focus to see goes to the window's own handling.
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertEquals(0, closed)

        settle()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertEquals(1, closed)
    }

    @Test
    fun itClosesWhenThePlayerOpensOrNobodyAnswers() {
        val host = OfferedSourcesHost()
        var busy by mutableStateOf(false)
        compose.setContent { NeoTheme { OfferedSourcesPanel(host, busy, newModel = ::model) } }
        compose.runOnIdle { assertTrue(host.offer(phone, picked)) }
        compose.waitForIdle()

        busy = true
        compose.waitForIdle()
        assertNull(host.open)

        busy = false
        compose.waitForIdle()
        compose.runOnIdle { assertTrue(host.offer(phone, picked)) }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(301_000)
        compose.waitForIdle()
        assertNull(host.open)
    }

    @Test
    fun aSourceFromAnotherSiteThanItsListSaysWhich() {
        val list =
            PickedSources.FromList(
                "https://lists.example/list.json",
                listOf(
                    ListedSource("com.example.near", "Near", "1.0.0", 1, "https://lists.example/near.apk"),
                    ListedSource("com.example.far", "Far", "2.0.0", 1, "https://files.example/far.apk"),
                    ListedSource("com.example.long", "Long", "3.0.0", 1, "https://lists.example.${"a".repeat(50)}.bad.example/l.apk"),
                ),
            )
        compose.setContent {
            NeoTheme {
                Box(Modifier.fillMaxSize()) {
                    FromPhonePanel(FromPhone(FromPhoneState.Confirm(list, List(3) { ChoiceStatus.New })))
                }
            }
        }

        compose.onNodeWithText("New, version 1.0.0", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("files.example · New, version 2.0.0", useUnmergedTree = true).assertIsDisplayed()
        // A long site keeps its end, which says whose it is.
        compose.onNodeWithText("…${"a".repeat(20)}.bad.example · New, version 3.0.0", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun anApksNameLosesHiddenCharacters() {
        val apk = PickedSources.OneApk("https://files.example/Good%E2%80%AE%0Asource.apk")
        compose.setContent {
            NeoTheme {
                Box(Modifier.fillMaxSize()) { FromPhonePanel(FromPhone(FromPhoneState.Confirm(apk, listOf(ChoiceStatus.New)))) }
            }
        }

        compose.onNodeWithText("Goodsource.apk from files.example", useUnmergedTree = true).assertIsDisplayed()
    }

    private fun settle() {
        compose.mainClock.advanceTimeBy(SETTLE_MILLIS + 100)
        compose.waitForIdle()
    }

    /** Presses [key] in the panel's window, which has the remote while it's open. */
    private fun press(key: Key) {
        compose.onNode(isFocused() and hasAnyAncestor(isDialog())).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun model(picked: PickedSources) =
        SourcesFromPhoneViewModel(
            open = { error("No board for a paired phone") },
            store = NoSources,
            downloads = SourceDownloads(),
            api = 1..1,
            arrived = picked,
        )
}

private object NoSources : SourceStore {
    override val installed = MutableStateFlow<List<InstalledSource>?>(emptyList())

    override fun problemFor(builtFor: Int) = null

    override suspend fun install(
        apk: ByteArray,
        id: String?,
        list: String?,
    ) = null

    override suspend fun remove(id: String) = Unit
}
