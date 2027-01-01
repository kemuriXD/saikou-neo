package ani.saikou.neo.tv.settings

import android.content.Context
import android.text.InputType
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import ani.saikou.neo.shared.pairing.PairedPhoneRow
import ani.saikou.neo.shared.pairing.PairedPhonesState
import ani.saikou.neo.shared.settings.Settings
import ani.saikou.neo.shared.sources.AddError
import ani.saikou.neo.shared.sources.Adding
import ani.saikou.neo.shared.sources.Choice
import ani.saikou.neo.shared.sources.ChoiceStatus
import ani.saikou.neo.shared.sources.InstalledSource
import ani.saikou.neo.shared.sources.ListedSource
import ani.saikou.neo.shared.sources.Progress
import ani.saikou.neo.shared.sources.SourceProblem
import ani.saikou.neo.shared.sources.SourcesState
import ani.saikou.neo.tv.theme.NeoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private val example = InstalledSource("ani.saikou.neo.example", "Example source", "1.4.0")
private val demo = InstalledSource("ani.saikou.neo.demo", "Demo source", "0.9.0")
private const val URI_TYPE_MASK = InputType.TYPE_MASK_CLASS or InputType.TYPE_MASK_VARIATION

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SourcesSettingsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val state = mutableStateOf(SourcesState(emptyList()))
    private val added = mutableListOf<String>()
    private val removed = mutableListOf<String>()
    private var dismissed = 0
    private val toggled = mutableListOf<String>()
    private var addedTicked = 0

    private fun show(sources: SourcesState) {
        state.value = sources
        compose.setContent {
            NeoTheme {
                SettingsScreen(
                    Settings(),
                    onChoose = { _, _ -> },
                    sources = state.value,
                    sourceActions =
                        SourceActions(
                            onAdd = { added += it },
                            onDismiss = { dismissed++ },
                            onRemove = { removed += it },
                            onToggle = { toggled += it },
                            onAddTicked = { addedTicked++ },
                        ),
                )
            }
        }
        // Down to Sources, after Browsing, Schedule, Playback and Subtitles, then into it.
        press(Key.DirectionDown, times = 4)
        press(Key.DirectionRight)
    }

    private fun press(
        key: Key,
        times: Int = 1,
    ) = repeat(times) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun addSource() = compose.onNodeWithTag(ADD_SOURCE_TAG)

    private fun row(source: InstalledSource) = compose.onNodeWithTag(sourceTag(source.id))

    private fun fromPhone() = compose.onNodeWithTag(FROM_PHONE_ENTRY_TAG)

    /** Opens the field for a link: with Type a link, or past Add from my phone in Add a source. */
    private fun openAdd() {
        val sources = state.value.installed.orEmpty()
        if (sources.isEmpty()) {
            press(Key.DirectionRight)
        } else {
            press(Key.DirectionDown, times = sources.size)
            addSource().assertIsFocused()
            press(Key.DirectionCenter)
            press(Key.DirectionDown)
        }
        compose.onNodeWithTag(TYPE_LINK_TAG).assertIsFocused()
        press(Key.DirectionCenter)
    }

    /** Opens what can be done with the first source, and goes down to Remove. */
    private fun toRemove(source: InstalledSource) {
        row(source).assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithTag(checkTag(source.id)).assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithTag(removeTag(source.id)).assertIsFocused()
        press(Key.DirectionCenter)
    }

    private fun update(change: SourcesState.() -> SourcesState) {
        state.value = state.value.change()
        compose.waitForIdle()
    }

    @Test
    fun withNoSourcesAddFromMyPhoneHasFocus() {
        show(SourcesState(emptyList()))

        fromPhone().assertIsFocused()
        compose.onNodeWithText("Add your first source").assertIsDisplayed()
        compose.onNodeWithText("Only add sources from people you trust.").assertIsDisplayed()
    }

    @Test
    fun openedOnSourcesWithNoneFocusesAddASource() {
        // As from an episode with no sources to play it (#606).
        compose.setContent {
            NeoTheme {
                SettingsScreen(Settings(), onChoose = { _, _ -> }, sources = SourcesState(emptyList()), start = SettingsCategory.SOURCES)
            }
        }
        compose.waitForIdle()

        fromPhone().assertIsFocused()
    }

    @Test
    fun openedOnSourcesBeforeTheyAreReadFocusesAddASourceOnceTheyAre() {
        val sources = mutableStateOf(SourcesState(installed = null))
        compose.setContent {
            NeoTheme {
                SettingsScreen(Settings(), onChoose = { _, _ -> }, sources = sources.value, start = SettingsCategory.SOURCES)
            }
        }
        compose.waitForIdle()

        sources.value = SourcesState(emptyList())
        compose.waitForIdle()

        fromPhone().assertIsFocused()
    }

    @Test
    fun listsEachSourceWithItsVersion() {
        show(SourcesState(listOf(example, demo)))

        compose.onNodeWithText("Your sources").assertIsDisplayed()
        row(example).assertIsFocused().assertLeftPositionInRootIsEqualTo(312.dp).assertHeightIsEqualTo(77.dp)
        row(example).assertTextContains("Example source").assertTextContains("Version 1.4.0")
        row(demo).assertTextContains("Demo source").assertTextContains("Version 0.9.0")
    }

    @Test
    fun aSourceThatNoLongerFitsSaysWhyInTheList() {
        val older = example.copy(problem = SourceProblem.BUILT_FOR_OLDER_APP)
        show(SourcesState(listOf(older)))

        row(older)
            .assertTextContains("This source was built for an older version of Saikou Neo", substring = true)
            .assertTextContains("Can’t use")
    }

    @Test
    fun downGoesThroughTheSourcesToTheButtonsUnderThem() {
        show(SourcesState(listOf(example, demo)))

        press(Key.DirectionDown)
        row(demo).assertIsFocused()
        press(Key.DirectionDown)
        addSource().assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithTag(CHECK_ALL_TAG).assertIsFocused()

        press(Key.DirectionUp, times = 2)
        row(example).assertIsFocused()
    }

    @Test
    fun backFromEachPanelReturnsToWhatOpenedIt() {
        show(SourcesState(listOf(example, demo)))
        press(Key.DirectionCenter)
        compose.onNodeWithTag(checkTag(example.id)).assertIsFocused()
        back()
        compose.onNodeWithTag(SETTINGS_PANEL_TAG).assertDoesNotExist()
        row(example).assertIsFocused()

        press(Key.DirectionDown, times = 2)
        press(Key.DirectionCenter)
        fromPhone().assertIsFocused()
        back()
        compose.onNodeWithTag(SETTINGS_PANEL_TAG).assertDoesNotExist()
        addSource().assertIsFocused()
    }

    @Test
    fun addingSendsTheLinkTyped() {
        show(SourcesState(emptyList()))

        openAdd()
        compose.onNodeWithTag(SETTINGS_PANEL_TAG).assertLeftPositionInRootIsEqualTo(572.dp).assertWidthIsEqualTo(372.dp)
        compose.onNodeWithTag(SOURCE_FIELD_TAG).assertIsFocused().performTextInput("https://example.com/source.apk")
        compose.onNodeWithText("Add").performClickByKey()

        assertEquals(listOf("https://example.com/source.apk"), added)
    }

    @Test
    @Config(sdk = [29])
    fun okOnTheFieldOpensTheKeyboard() {
        show(SourcesState(emptyList()))
        openAdd()

        val imm = compose.activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        // The field is focused when the panel opens, but the keyboard stays down until OK.
        compose.onNodeWithTag(SOURCE_FIELD_TAG).assertIsFocused()
        assertEquals(false, shadowOf(imm).isSoftInputVisible)

        press(Key.DirectionCenter)

        assertEquals(true, shadowOf(imm).isSoftInputVisible)
    }

    @Test
    @Config(sdk = [29])
    fun okOnTheFieldGivesTheKeyboardALinkFieldWithGo() {
        show(SourcesState(emptyList()))
        openAdd()

        press(Key.DirectionCenter)

        // Without a text session, a keyboard like Fire TV's types into a plain view: its action key sends Enter, which
        // the field takes as OK, so the keyboard never closes (#355).
        val info = EditorInfo()
        connect(info)
        assertEquals(EditorInfo.IME_ACTION_GO, info.imeOptions and EditorInfo.IME_MASK_ACTION)
        assertEquals(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, info.inputType and URI_TYPE_MASK)
    }

    @Test
    @Config(sdk = [29])
    fun previousOnTheKeyboardClosesItAndKeepsTheText() {
        show(SourcesState(emptyList()))
        openAdd()
        compose.onNodeWithTag(SOURCE_FIELD_TAG).performTextInput("abc")
        press(Key.DirectionCenter)
        val imm = compose.activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        assertEquals(true, shadowOf(imm).isSoftInputVisible)

        // Fire TV's keyboard sends Previous for Back.
        val connection = connect(EditorInfo())
        compose.runOnUiThread { connection.performEditorAction(EditorInfo.IME_ACTION_PREVIOUS) }
        compose.waitForIdle()

        assertEquals(false, shadowOf(imm).isSoftInputVisible)
        assertEquals(emptyList<String>(), added)
        compose.onNodeWithTag(SOURCE_FIELD_TAG).assertTextEquals("abc", includeEditableText = true)
    }

    @Test
    fun downFromTheFieldGoesStraightToAdd() {
        show(SourcesState(emptyList()))
        openAdd()
        // Fire TV's keyboard leaves the cursor at the start.
        compose.onNodeWithTag(SOURCE_FIELD_TAG).performTextInput("abc")
        compose.onNodeWithTag(SOURCE_FIELD_TAG).performTextInputSelection(TextRange(0))

        press(Key.DirectionDown)

        compose.onNodeWithText("Add").assertIsFocused()
    }

    /** The keyboard's connection to the focused field, as the TV's keyboard would get it. */
    private fun connect(info: EditorInfo): InputConnection {
        var connection: InputConnection? = null
        compose.runOnUiThread {
            val content = compose.activity.findViewById<ViewGroup>(android.R.id.content)
            connection = (content.getChildAt(0) as ViewGroup).getChildAt(0).onCreateInputConnection(info)
        }
        return connection ?: InputConnectionWrapper(null, false)
    }

    @Test
    @Config(sdk = [29])
    fun doneOnTheKeyboardClosesItAndSendsTheLink() {
        show(SourcesState(emptyList()))
        openAdd()
        compose.onNodeWithTag(SOURCE_FIELD_TAG).performTextInput("abc")

        val imm = compose.activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        press(Key.DirectionCenter)
        assertEquals(true, shadowOf(imm).isSoftInputVisible)

        compose.onNodeWithTag(SOURCE_FIELD_TAG).performImeAction()
        compose.waitForIdle()

        assertEquals(false, shadowOf(imm).isSoftInputVisible)
        assertEquals(listOf("abc"), added)
    }

    @Test
    fun whileCheckingAndAfterAFailureThePanelSaysSoAndKeepsTheText() {
        show(SourcesState(emptyList()))
        openAdd()
        compose.onNodeWithTag(SOURCE_FIELD_TAG).performTextInput("nothing")

        update { copy(adding = Adding.Checking) }
        compose.onNodeWithText("Checking…").assertIsDisplayed()

        update { copy(adding = Adding.Failed(AddError.NO_SUCH_CODE)) }
        compose.onNodeWithText("No source has that code. Check it and try again.").assertIsDisplayed()
        compose.onNodeWithTag(SOURCE_FIELD_TAG).assertTextEquals("nothing", includeEditableText = true)
    }

    @Test
    fun typeALinkOpensWithoutAnErrorLeftFromBefore() {
        // The panel can go without closing itself, such as when Settings is left while it slides in (#363).
        state.value = SourcesState(emptyList(), Adding.Failed(AddError.NOT_SECURE))
        compose.setContent {
            NeoTheme {
                SettingsScreen(
                    Settings(),
                    onChoose = { _, _ -> },
                    sources = state.value,
                    sourceActions =
                        SourceActions(onDismiss = {
                            dismissed++
                            state.value = state.value.copy(adding = Adding.Idle)
                        }),
                )
            }
        }
        press(Key.DirectionDown, times = 4)
        press(Key.DirectionRight)

        openAdd()

        compose.onNodeWithTag(SOURCE_FIELD_TAG).assertIsFocused()
        compose.onNodeWithText("That link isn’t secure. Use one that starts with https://").assertDoesNotExist()
        assertEquals(1, dismissed)
    }

    @Test
    fun backClosesTheAddPanelOntoAddASource() {
        show(SourcesState(listOf(example)))
        openAdd()

        back()

        compose.onNodeWithTag(SETTINGS_PANEL_TAG).assertDoesNotExist()
        addSource().assertIsFocused()
        assertEquals(1, dismissed)
    }

    @Test
    fun anAddedSourceClosesThePanel() {
        show(SourcesState(emptyList()))
        openAdd()

        update { SourcesState(listOf(example), Adding.Added(example)) }

        compose.onNodeWithTag(SETTINGS_PANEL_TAG).assertDoesNotExist()
        row(example).assertIsDisplayed()
        addSource().assertIsFocused()
    }

    @Test
    fun aSourceForAnotherVersionSaysWhyAndCloses() {
        show(SourcesState(emptyList()))
        openAdd()

        update { copy(adding = Adding.CantUse(example.copy(version = "2.0.0", problem = SourceProblem.BUILT_FOR_NEWER_APP))) }

        compose.onNodeWithText("Can’t use this source").assertIsDisplayed()
        compose.onNodeWithText("Version 2.0.0").assertIsDisplayed()
        compose
            .onNodeWithText("This source was built for a newer version of Saikou Neo. Update the app, then add it again.")
            .assertIsDisplayed()
        compose.onNodeWithText("Close").assertIsFocused()
        compose.onNodeWithText("Add").assertDoesNotExist()

        press(Key.DirectionCenter)
        assertEquals(1, dismissed)
    }

    @Test
    fun removeAsksFirstInADialogWithKeepItFocused() {
        show(SourcesState(listOf(example, demo)))
        toRemove(example)

        compose.onNodeWithTag(REMOVE_SOURCE_DIALOG_TAG).assertIsDisplayed()
        compose.onNodeWithText("Remove Example source?").assertIsDisplayed()
        compose.onNodeWithText("Keep it").assertIsFocused()
        press(Key.DirectionCenter)

        assertEquals(emptyList<String>(), removed)
        compose.onNodeWithTag(REMOVE_SOURCE_DIALOG_TAG).assertDoesNotExist()
        row(example).assertIsFocused()
    }

    @Test
    fun removingMovesFocusToTheNextSource() {
        show(SourcesState(listOf(demo, example)))
        toRemove(demo)

        // #609: Keep it comes first, so Remove is right of it.
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        update { copy(installed = listOf(example)) }

        assertEquals(listOf(demo.id), removed)
        row(example).assertIsFocused()
    }

    @Test
    fun removingTheLastSourceMovesFocusToAddASource() {
        show(SourcesState(listOf(example)))
        toRemove(example)

        // #609: Keep it comes first, so Remove is right of it.
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        update { copy(installed = emptyList()) }

        fromPhone().assertIsFocused()
        compose.onNodeWithText("Add your first source").assertIsDisplayed()
    }

    private fun listed(
        source: InstalledSource,
        api: Int = 1,
    ) = ListedSource(source.id, source.name, source.version, api, "https://example.com/${source.id}.apk")

    private val starter = InstalledSource("com.example.starter", "Starter source", "1.2.0")
    private val testSource = InstalledSource("com.example.test", "Test source", "1.0.0")

    private fun choosing(
        ticked: Set<String> = emptySet(),
        progress: Progress? = null,
    ) = Adding.Choosing(
        listOf(
            Choice(listed(starter), ChoiceStatus.New, starter.id in ticked),
            Choice(listed(demo.copy(version = "1.0.0")), ChoiceStatus.Update(from = "0.9.0"), demo.id in ticked),
            Choice(listed(example), ChoiceStatus.Installed),
            Choice(listed(testSource, api = 2), ChoiceStatus.CantUse(SourceProblem.BUILT_FOR_NEWER_APP)),
        ),
        progress,
    )

    private fun choice(source: InstalledSource) = compose.onNodeWithTag(choiceTag(source.id))

    private fun openList(adding: Adding.Choosing = choosing()) {
        show(SourcesState(listOf(example, demo)))
        openAdd()
        update { copy(adding = adding) }
    }

    @Test
    fun aListShowsEachSourceWithTheFirstFocused() {
        openList()

        compose.onNodeWithText("4 sources at this link").assertIsDisplayed()
        choice(starter).assertIsFocused().assertIsOff().assert(described("Starter source, Version 1.2.0"))
        choice(demo).assert(described("Demo source, Update from 0.9.0 to 1.0.0"))
        choice(example).assert(described("Example source, Installed, version 1.4.0"))
        choice(testSource).assert(described("Test source, Needs a newer version of the app"))
        compose.onNodeWithText("Add sources").assertIsDisplayed()
    }

    @Test
    fun okTicksASourceAndAddSaysHowMany() {
        openList()

        press(Key.DirectionCenter)
        assertEquals(listOf(starter.id), toggled)

        update { copy(adding = choosing(ticked = setOf(starter.id, demo.id))) }
        choice(starter).assertIsOn()
        compose.onNodeWithText("Add 2 sources").assertIsDisplayed()
    }

    @Test
    fun focusSkipsSourcesThatCannotBePicked() {
        openList(choosing(ticked = setOf(starter.id)))

        press(Key.DirectionDown)
        choice(demo).assertIsFocused()

        press(Key.DirectionDown)
        compose.onNodeWithText("Add 1 source").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, addedTicked)
    }

    @Test
    fun withNothingTickedAddAsksToTickOne() {
        openList()

        press(Key.DirectionDown, times = 2)
        press(Key.DirectionCenter)

        // The view model says to tick one, and the button keeps focus (#607).
        assertEquals(1, addedTicked)
        compose.onNodeWithText("Tick a source first").assertDoesNotExist()
        update { copy(adding = choosing().copy(tickOne = true)) }
        compose.onNodeWithText("Tick a source first").assertIsDisplayed()
        compose.onNodeWithText("Add sources").assertIsFocused()
    }

    @Test
    fun whileAddingItSaysHowFarItHasGot() {
        openList(choosing(ticked = setOf(starter.id, demo.id), progress = Progress(done = 1, total = 2)))

        compose.onNodeWithText("Adding 2 of 2…").assertIsDisplayed()
    }

    @Test
    fun whileAddingFocusStaysOnAddAndBackWaits() {
        openList(choosing(ticked = setOf(starter.id)))
        press(Key.DirectionDown, times = 2)
        update { copy(adding = choosing(ticked = setOf(starter.id), progress = Progress(done = 0, total = 1))) }

        press(Key.DirectionUp)
        compose.onNodeWithText("Adding 1 of 1…").assertIsFocused()

        back()
        compose.onNodeWithTag(SETTINGS_PANEL_TAG).assertIsDisplayed()
        assertEquals(0, dismissed)
    }

    @Test
    fun aSourceThatFailedSaysSo() {
        val failed = Adding.Choosing(listOf(Choice(listed(starter), ChoiceStatus.Failed, ticked = true)))
        openList(failed)

        choice(starter).assert(described("Starter source, Couldn’t add this source. Try again."))
    }

    @Test
    fun addingEveryTickedSourceClosesThePanel() {
        openList(choosing(ticked = setOf(starter.id)))

        update { SourcesState(listOf(example, demo, starter), Adding.AddedAll(listOf(starter))) }

        compose.onNodeWithTag(SETTINGS_PANEL_TAG).assertDoesNotExist()
        addSource().assertIsFocused()
    }

    @Test
    fun backClosesTheList() {
        openList()

        back()
        assertEquals(1, dismissed)
        // Dismissing clears the list.
        update { copy(adding = Adding.Idle) }

        compose.onNodeWithTag(SETTINGS_PANEL_TAG).assertDoesNotExist()
        addSource().assertIsFocused()
    }

    @Test
    fun aBrokenOrUselessListSaysWhy() {
        show(SourcesState(emptyList()))
        openAdd()

        update { copy(adding = Adding.Failed(AddError.BROKEN_LIST)) }
        compose.onNodeWithText("Couldn’t read the list at that link. Check it and try again.").assertIsDisplayed()

        update { copy(adding = Adding.Failed(AddError.NOTHING_IN_LIST)) }
        compose.onNodeWithText("None of the sources in that list work with this version of the app.").assertIsDisplayed()

        update { copy(adding = Adding.Failed(AddError.ALL_INSTALLED)) }
        compose.onNodeWithText("You already have every source in that list.").assertIsDisplayed()
    }

    private fun described(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text))

    // Select on a focused button, as the remote does.
    private fun androidx.compose.ui.test.SemanticsNodeInteraction.performClickByKey() {
        press(Key.DirectionDown)
        assertIsFocused()
        press(Key.DirectionCenter)
    }

    /** Settings opened from an episode with no source to play it, where [by] was picked. What was asked for, in order. */
    private fun openToAdd(
        by: AddBy,
        sources: SourcesState = SourcesState(emptyList()),
        phones: PairedPhones = PairedPhones(),
    ): List<String> {
        val asked = mutableListOf<String>()
        val adding = mutableStateOf<AddBy?>(by)
        state.value = sources
        compose.setContent {
            NeoTheme {
                SettingsScreen(
                    Settings(),
                    onChoose = { _, _ -> },
                    sources = state.value,
                    sourceActions =
                        SourceActions(
                            onFromPhone = { asked += "code" },
                            adding = adding.value,
                            onAdding = {
                                asked += "started"
                                adding.value = null
                            },
                        ),
                    start = SettingsCategory.SOURCES,
                    phones = phones,
                )
            }
        }
        compose.waitForIdle()
        return asked
    }

    @Test
    fun typeALinkOnAnEpisodeOpensTheLinkField() {
        assertEquals(listOf("started"), openToAdd(AddBy.LINK))

        compose.onNodeWithTag(SOURCE_FIELD_TAG).assertIsFocused()
    }

    @Test
    fun addFromPhoneOnAnEpisodeShowsTheCode() {
        assertEquals(listOf("code", "started"), openToAdd(AddBy.PHONE))
    }

    @Test
    fun addFromPhoneWaitsForThePairedPhonesToBeRead() {
        assertEquals(emptyList<String>(), openToAdd(AddBy.PHONE, phones = PairedPhones(PairedPhonesState(phones = null))))
    }

    @Test
    fun addFromPhoneWithAPhonePairedWaitsForItWithoutACode() {
        val phones = PairedPhones(PairedPhonesState(phones = listOf(PairedPhoneRow("1", "Phone", 1_700_000_000))))
        assertEquals(listOf("started"), openToAdd(AddBy.PHONE, phones = phones))
    }
}
