package ani.saikou.neo.tv.settings

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import ani.saikou.neo.shared.pairing.PairedPhoneRow
import ani.saikou.neo.shared.pairing.PairedPhonesState
import ani.saikou.neo.shared.settings.Settings
import ani.saikou.neo.tv.theme.NeoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class PairedPhonesTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val pairedAt = 1_795_000_000L
    private val pixel = PairedPhoneRow("phone-1", "Pixel 9", pairedAt)
    private val galaxy = PairedPhoneRow("phone-2", "Galaxy S25", pairedAt - 86_400)
    private val state = mutableStateOf(PairedPhonesState(phones = listOf(pixel, galaxy)))
    private val removed = mutableListOf<String>()
    private var shows = 0
    private var keeps = 0
    private var pairs = 0

    private fun show(start: PairedPhonesState = state.value) {
        state.value = start
        compose.setContent {
            NeoTheme {
                SettingsScreen(
                    Settings(),
                    onChoose = { _, _ -> },
                    start = SettingsCategory.PHONES,
                    phones =
                        PairedPhones(
                            state.value,
                            onShow = { shows++ },
                            onAskRemove = { id -> state.value = state.value.copy(asking = state.value.phones?.first { it.id == id }) },
                            onKeep = {
                                keeps++
                                state.value = state.value.copy(asking = null)
                            },
                            onRemove = {
                                val gone = state.value.asking!!.id
                                removed += gone
                                state.value = PairedPhonesState(phones = state.value.phones!!.filterNot { it.id == gone })
                            },
                            onPairPhone = { pairs++ },
                        ),
                )
            }
        }
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun description(tag: String): String =
        compose
            .onNodeWithTag(tag)
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .config[SemanticsProperties.ContentDescription]
            .single()

    @Test
    fun eachPhoneShowsItsNameAndWhenItPaired() {
        show()

        val day = SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(pairedAt * 1000))
        val spoken = description(phoneRemoveTag("phone-1"))
        assertTrue(spoken, spoken.startsWith("Pixel 9, Paired ") && spoken.contains(day))
        assertTrue(spoken, spoken.endsWith("Remove"))
        assertTrue(description(phoneRemoveTag("phone-2")).startsWith("Galaxy S25, Paired "))
        assertEquals(1, shows)
    }

    @Test
    fun rightFromTheCategoryGoesToTheFirstRemove() {
        show()

        press(Key.DirectionRight)

        compose.onNodeWithTag(phoneRemoveTag("phone-1")).assertIsFocused()
    }

    @Test
    fun removeAsksFirstWithKeepFocused() {
        show()
        press(Key.DirectionRight)

        press(Key.DirectionCenter)

        compose.onNodeWithTag(PHONE_REMOVE_DIALOG_TAG).assertIsDisplayed()
        compose.onNodeWithText("Remove Pixel 9?").assertIsDisplayed()
        compose.onNodeWithText("Keep it").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, keeps)
        assertTrue(removed.isEmpty())
        compose.onNodeWithTag(phoneRemoveTag("phone-1")).assertIsFocused()
    }

    @Test
    fun removeInTheDialogRemovesThePhoneAndFocusMovesOn() {
        show()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)

        press(Key.DirectionRight)
        press(Key.DirectionCenter)

        assertEquals(listOf("phone-1"), removed)
        compose.onNodeWithTag(phoneRemoveTag("phone-1")).assertDoesNotExist()
        compose.onNodeWithTag(phoneRemoveTag("phone-2")).assertIsFocused()
    }

    @Test
    fun removingTheLastPhoneMovesFocusToPairAPhone() {
        show(PairedPhonesState(phones = listOf(pixel)))
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        press(Key.DirectionRight)

        press(Key.DirectionCenter)

        compose.onNodeWithText("No paired phones").assertIsDisplayed()
        compose.onNodeWithTag(PHONES_PAIR_TAG).assertIsFocused()
    }

    @Test
    fun noPhonesOffersPairAPhone() {
        show(PairedPhonesState(phones = emptyList()))

        press(Key.DirectionRight)
        press(Key.DirectionCenter)

        assertEquals(1, pairs)
    }

    @Test
    fun pairAPhoneShowsBelowTheListOfPhones() {
        show()

        val pair =
            compose
                .onNodeWithTag(PHONES_PAIR_TAG)
                .assertIsDisplayed()
                .fetchSemanticsNode()
                .boundsInRoot
        val last = compose.onNodeWithTag(phoneRemoveTag("phone-2")).fetchSemanticsNode().boundsInRoot
        assertTrue("Pair a phone isn’t below the list", pair.top >= last.bottom)
    }

    @Test
    fun downFromTheLastPhoneReachesPairAPhoneAndUpGoesBack() {
        show()
        press(Key.DirectionRight)

        press(Key.DirectionDown)
        press(Key.DirectionDown)
        compose.onNodeWithTag(PHONES_PAIR_TAG).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, pairs)

        press(Key.DirectionUp)
        compose.onNodeWithTag(phoneRemoveTag("phone-2")).assertIsFocused()
    }

    @Test
    fun pairAPhoneWaitsForTheListToBeRead() {
        show(PairedPhonesState(phones = null))

        compose.onNodeWithTag(PHONES_PAIR_TAG).assertDoesNotExist()
    }

    @Test
    fun theCategoryIsHiddenWhenTheScreenHasNoList() {
        compose.setContent { NeoTheme { SettingsScreen(Settings(), onChoose = { _, _ -> }) } }

        compose.onNodeWithTag(settingsCategoryTag(SettingsCategory.PHONES)).assertDoesNotExist()
    }
}
