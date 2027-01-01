package ani.saikou.neo.tv.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Text
import ani.saikou.neo.shared.sources.AddError
import ani.saikou.neo.shared.sources.Adding
import ani.saikou.neo.shared.sources.Choice
import ani.saikou.neo.shared.sources.ChoiceStatus
import ani.saikou.neo.shared.sources.InstalledSource
import ani.saikou.neo.shared.sources.SourceCheck
import ani.saikou.neo.shared.sources.SourceProblem
import ani.saikou.neo.shared.sources.SourceUpdate
import ani.saikou.neo.shared.sources.SourcesState
import ani.saikou.neo.shared.sources.UpdateStatus
import ani.saikou.neo.shared.sources.UpdatesState
import ani.saikou.neo.shared.sources.canPick
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.IconTile
import ani.saikou.neo.tv.ui.ListTileRadius
import ani.saikou.neo.tv.ui.ListTileSize
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoDialogButtons
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.NeoListRow
import ani.saikou.neo.tv.ui.NeoMessage
import ani.saikou.neo.tv.ui.NeoOptionRow
import ani.saikou.neo.tv.ui.NeoRow
import ani.saikou.neo.tv.ui.NeoRowState
import ani.saikou.neo.tv.ui.PanelHeading
import ani.saikou.neo.tv.ui.SourceLogo
import ani.saikou.neo.tv.ui.TvTextField
import java.io.File

internal const val ADD_SOURCE_TAG = "add-source"
internal const val SOURCE_FIELD_TAG = "source-field"

internal fun sourceTag(id: String) = "source-$id"

internal fun removeTag(id: String) = "remove-$id"

internal fun choiceTag(id: String) = "choice-$id"

internal const val FROM_PHONE_ENTRY_TAG = "add-from-phone"

internal fun updateTag(id: String) = "update-$id"

internal const val TYPE_LINK_TAG = "type-link"

internal const val REMOVE_SOURCE_DIALOG_TAG = "remove-source-dialog"

internal const val WAITING_FOR_PHONE_TAG = "waiting-for-phone"

internal const val UPDATE_ALL_TAG = "update-all"

internal const val UPDATE_PROGRESS_TAG = "update-progress"

/**
 * What Settings > Sources does when you add a source from [onAdd]'s text, close a panel, remove a source by id, tick
 * a source in a list by id, add the ticked ones, check a source, check them all, or stop the checks. It also checks
 * sources for updates, and updates one by id or all of them (ADR 0046). [onFromPhone] opens Add from my phone (ADR 0042).
 */
class SourceActions(
    val onAdd: (text: String) -> Unit = {},
    val onDismiss: () -> Unit = {},
    val onRemove: (id: String) -> Unit = {},
    val onToggle: (id: String) -> Unit = {},
    val onAddTicked: () -> Unit = {},
    val onCheck: (InstalledSource) -> Unit = {},
    val onCheckAll: () -> Unit = {},
    val onStopChecks: () -> Unit = {},
    val onFromPhone: () -> Unit = {},
    val onCheckUpdates: () -> Unit = {},
    val onUpdate: (id: String) -> Unit = {},
    val onUpdateAll: () -> Unit = {},
    // How a source is to be added as Settings opens, picked on an episode with none to play it, and when that has started.
    val adding: AddBy? = null,
    val onAdding: () -> Unit = {},
)

/** The two ways to add a source: from a phone, or by typing its link. */
enum class AddBy { PHONE, LINK }

/** What Sources opens: how to add one, typing a link, what can be done with one, or asking before one is removed. */
internal sealed interface SourcePanel {
    data object How : SourcePanel

    data object Add : SourcePanel

    data class One(
        val source: InstalledSource,
    ) : SourcePanel

    data class Remove(
        val source: InstalledSource,
    ) : SourcePanel
}

/** What the Sources pane and its panels share: the open panel, and where focus goes once one closes. */
internal class SourcesUi {
    var panel by mutableStateOf<SourcePanel?>(null)

    /** Add a source, or with no sources yet, Add from my phone. */
    val addSource = FocusRequester()

    /** Type a link, which only has a button of its own with no sources yet. */
    val typeLink = FocusRequester()
    val checkAll = FocusRequester()

    /** The button that started adding a source, which focus goes back to. */
    var addedFrom = addSource

    /** Whether adding a source is to take focus once it shows, until it has. */
    var toAdd by mutableStateOf(false)

    /** Sends focus to adding a source while it's still to take it. Whether it did. */
    fun enterAdd(): Boolean = toAdd && runCatching { addSource.requestFocus() }.getOrDefault(false)

    /** The source whose check is open, and the one whose row takes focus once it closes. */
    var checking by mutableStateOf<InstalledSource?>(null)
    var focusCheck by mutableStateOf<String?>(null)
    val rows = mutableStateMapOf<String, FocusRequester>()

    /** The source to focus next, or "" for where adding started, once [waitingFor] has left the list. */
    var focusNext by mutableStateOf<String?>(null)
    var waitingFor by mutableStateOf<String?>(null)

    /** Whether the pane waits for a source from a paired phone, and the button that has focus then. */
    var waiting by mutableStateOf(false)
    val showCode = FocusRequester()

    /** Add from my phone: a [paired] phone can send a source as it is, and any other needs the code. */
    fun fromPhone(
        paired: Boolean,
        actions: SourceActions,
    ) {
        panel = null
        if (paired) waiting = true else actions.onFromPhone()
    }

    /** Starts adding a source [by] one of the two ways, as its button does. With [any] already added, both are under Add a source. */
    fun add(
        by: AddBy,
        any: Boolean,
        paired: Boolean,
        actions: SourceActions,
    ) {
        addedFrom = if (by == AddBy.LINK && !any) typeLink else addSource
        if (by == AddBy.LINK) panel = SourcePanel.Add else fromPhone(paired, actions)
    }

    fun row(id: String) = rows.getOrPut(id) { FocusRequester() }

    /** The button's progress while updates install, where focus waits as the rows rest. */
    val progress = FocusRequester()
    var progressFocused by mutableStateOf(false)

    /** Where Right from the category goes: the first source, or what's running while the sources rest. */
    fun entry(
        state: SourcesState,
        checks: Map<String, SourceCheck>,
        updates: UpdatesState,
    ): FocusRequester =
        when {
            waiting -> {
                showCode
            }

            state.installed.isNullOrEmpty() -> {
                addSource
            }

            updates.progress != null -> {
                progress
            }

            checks.values.any { it.going } -> {
                checkAll
            }

            else -> {
                row(
                    state.installed
                        .orEmpty()
                        .first()
                        .id,
                )
            }
        }
}

private val FieldHeight = 52.dp
private val ChoiceHeight = 60.dp
private val ChoiceBadge = 36.dp

internal val Overline
    @Composable get() = NeoTheme.typography.captionStrong

internal val Small
    @Composable get() = NeoTheme.typography.caption

internal val Body
    @Composable get() = NeoTheme.typography.body

private val FieldText
    @Composable get() = NeoTheme.typography.bodyLarge

internal val RowTitle
    @Composable get() = NeoTheme.typography.labelLarge

/**
 * Your sources, where OK on one opens what can be done with it, and under them Add a source, Check all and Update all.
 * With none, a short explanation with Add from my phone and Type a link. Left goes back to [category]. While [checks]
 * run, the sources rest and focus stays on Stop checking. Leaving Sources stops them. Opening Sources checks for
 * [updates]. While updates install the sources rest too, and focus waits on how far it's got.
 */
@Composable
internal fun SourcesPane(
    state: SourcesState,
    ui: SourcesUi,
    category: FocusRequester,
    checks: Map<String, SourceCheck>,
    actions: SourceActions,
    updates: UpdatesState = UpdatesState(),
    paired: Boolean = false,
) {
    DisposableEffect(Unit) {
        onDispose {
            ui.waiting = false
            actions.onStopChecks()
        }
    }
    LaunchedEffect(Unit) { actions.onCheckUpdates() }
    val progress = updates.progress
    val updating = progress != null
    // Read before the progress leaves the buttons, which takes its focus with it.
    val onProgress = ui.progressFocused
    var wasUpdating by remember { mutableStateOf(updating) }
    // The sources rest once updates start and Update all goes, so focus waits on the progress. Once updates finish it
    // goes to Check all, where the progress was. Showing Sources while updates install doesn't take focus.
    LaunchedEffect(updating) {
        if (updating == wasUpdating) return@LaunchedEffect
        wasUpdating = updating
        if (updating) {
            ui.progress.requestFocus()
        } else if (onProgress) {
            ui.checkAll.requestFocus()
        }
    }
    val going = checks.values.any { it.going }
    LaunchedEffect(ui.focusCheck) {
        val id = ui.focusCheck ?: return@LaunchedEffect
        (if (going) ui.checkAll else ui.row(id)).requestFocus()
        ui.focusCheck = null
    }
    val installed = state.installed ?: return
    LaunchedEffect(Unit) {
        if (!ui.toAdd) return@LaunchedEffect
        // Adding a source rests while checks run.
        if (going) ui.toAdd = false
        (if (going) ui.checkAll else ui.addSource).requestFocus()
    }
    // Focus moves at once, so it never falls back to the categories, and again once a removed source has gone.
    LaunchedEffect(ui.focusNext, installed) {
        val next = ui.focusNext ?: return@LaunchedEffect
        (if (next.isEmpty()) ui.addedFrom else ui.row(next)).requestFocus()
        if (installed.none { it.id == ui.waitingFor }) {
            ui.focusNext = null
            ui.waitingFor = null
        }
    }
    val toCategory = Modifier.focusProperties { left = category }
    // While the sources rest there's nothing above the button that's left, so Up stays on it rather than the categories.
    val alone =
        Modifier.focusProperties {
            left = category
            up = FocusRequester.Cancel
        }
    if (ui.waiting) {
        WaitingForPhone(installed, ui, actions, category)
        return
    }
    val add = toCategory.focusRequester(ui.addSource).onFocusChanged { if (it.isFocused) ui.toAdd = false }
    if (installed.isEmpty()) {
        NeoMessage(
            NeoIcons.Puzzle,
            stringResource(R.string.sources_empty_title),
            stringResource(R.string.sources_empty_body),
            Modifier.padding(top = EmptyTop),
            note = stringResource(R.string.sources_trust),
            noteIcon = null,
        ) {
            NeoButton(
                stringResource(R.string.from_phone_card),
                onClick = {
                    ui.addedFrom = ui.addSource
                    ui.fromPhone(paired, actions)
                },
                icon = NeoIcons.Phone,
                modifier = add.testTag(FROM_PHONE_ENTRY_TAG),
            )
            NeoButton(
                stringResource(R.string.sources_type_link),
                onClick = {
                    ui.addedFrom = ui.typeLink
                    ui.panel = SourcePanel.Add
                },
                icon = NeoIcons.Link,
                modifier = Modifier.focusRequester(ui.typeLink).testTag(TYPE_LINK_TAG),
            )
        }
        return
    }
    val found = updates.sources.associateBy { it.source.id }
    SettingsGroups {
        SettingsListGroup(
            stringResource(R.string.sources_yours),
            buttons = {
                NeoDialogButtons(Modifier.padding(top = 11.dp)) {
                    if (progress != null) {
                        // A button that does nothing when pressed, so focus waiting here shows like it does anywhere else.
                        NeoButton(
                            stringResource(R.string.sources_updating, progress.done + 1, progress.total),
                            onClick = {},
                            icon = NeoIcons.Busy,
                            modifier =
                                alone
                                    .testTag(UPDATE_PROGRESS_TAG)
                                    .focusRequester(ui.progress)
                                    .onFocusChanged { ui.progressFocused = it.isFocused },
                        )
                        return@NeoDialogButtons
                    }
                    if (!going) {
                        NeoButton(
                            stringResource(R.string.sources_add),
                            onClick = {
                                ui.addedFrom = ui.addSource
                                ui.panel = SourcePanel.How
                            },
                            icon = NeoIcons.Add,
                            modifier = add.testTag(ADD_SOURCE_TAG),
                        )
                    }
                    NeoButton(
                        stringResource(if (going) R.string.checks_stop_all else R.string.checks_check_all),
                        onClick = if (going) actions.onStopChecks else actions.onCheckAll,
                        icon = if (going) NeoIcons.Stop else NeoIcons.Reset,
                        modifier =
                            (if (going) alone else Modifier).testTag(CHECK_ALL_TAG).focusRequester(ui.checkAll),
                    )
                    if (!going && updates.updates > 0) {
                        NeoButton(
                            stringResource(R.string.sources_update_all, updates.updates),
                            onClick = actions.onUpdateAll,
                            icon = NeoIcons.Download,
                            modifier = Modifier.testTag(UPDATE_ALL_TAG),
                        )
                    }
                }
            },
        ) {
            // The sources rest while they're checked or updates install.
            val resting = Modifier.focusProperties { canFocus = !going && !updating }
            installed.forEach { source ->
                key(source.id) {
                    val status = rowStatus(source, checks[source.id], found[source.id])
                    NeoListRow(
                        source.name,
                        status.first,
                        onClick = { ui.panel = SourcePanel.One(source) },
                        modifier =
                            toCategory
                                .then(resting)
                                // Straight down from the wide row would land on Check all.
                                .then(if (source == installed.last()) Modifier.focusProperties { down = ui.addSource } else Modifier)
                                .focusRequester(ui.row(source.id))
                                .testTag(sourceTag(source.id)),
                        state = status.second,
                    ) { focused ->
                        SourceLogo(
                            source.name,
                            source.icon?.let(::File),
                            ListTileSize,
                            ListTileRadius,
                            if (focused) NeoTheme.colors.focusSoft else NeoTheme.colors.glassMid,
                        )
                    }
                }
            }
        }
    }
}

/**
 * What to do on a paired phone to send a source here. What it sends opens by itself (#773). Show a code is for a phone
 * that isn't paired. It goes once a source arrives, or with Cancel or Back.
 */
@Composable
private fun WaitingForPhone(
    installed: List<InstalledSource>,
    ui: SourcesUi,
    actions: SourceActions,
    category: FocusRequester,
) {
    val leave = {
        ui.waiting = false
        ui.focusNext = ""
    }
    val before = remember { installed }
    LaunchedEffect(installed) {
        if (installed != before) {
            ui.addedFrom = ui.addSource
            leave()
        }
    }
    LaunchedEffect(Unit) { ui.showCode.requestFocus() }
    BackHandler(onBack = leave)
    NeoMessage(
        NeoIcons.Phone,
        stringResource(R.string.from_phone_waiting_title),
        stringResource(R.string.from_phone_waiting_body),
        Modifier.padding(top = EmptyTop).testTag(WAITING_FOR_PHONE_TAG),
        tint = NeoTheme.colors.accentText,
    ) {
        NeoButton(
            stringResource(R.string.from_phone_show_code),
            onClick = {
                ui.waiting = false
                actions.onFromPhone()
            },
            modifier = Modifier.focusProperties { left = category }.focusRequester(ui.showCode),
        )
        NeoButton(stringResource(R.string.sign_in_cancel), onClick = leave)
    }
}

/** What Sources opens, over the whole screen. */
@Composable
internal fun BoxScope.SourcesPanels(
    state: SourcesState,
    ui: SourcesUi,
    actions: SourceActions,
    checks: Map<String, SourceCheck> = emptyMap(),
    updates: UpdatesState = UpdatesState(),
    paired: Boolean = false,
) {
    SlidingPanel(ui.checking) { source, active, motion ->
        CheckPanel(
            source,
            checks[source.id],
            active,
            onStop = actions.onStopChecks,
            onAgain = { actions.onCheck(source) },
            onClose = {
                ui.checking = null
                ui.focusCheck = source.id
            },
            modifier = motion,
        )
    }
    val adding = state.adding
    val added = adding is Adding.Added || adding is Adding.AddedAll
    // Once a source is added or can't be used, the add panel has done its job.
    LaunchedEffect(adding) {
        if (added || adding is Adding.CantUse) ui.panel = null
        if (added) {
            actions.onDismiss()
            // Type a link's own button goes once there's a source.
            ui.addedFrom = ui.addSource
            ui.focusNext = ""
        }
    }
    val closeAdd = {
        ui.panel = null
        actions.onDismiss()
        ui.focusNext = ""
    }
    val choosing = adding as? Adding.Choosing
    // Closed in the same frame, so the next panel can take focus. A list gets its own panel, so focus moves straight
    // from the field to the list and never drops out to the categories.
    val open = ui.panel.takeUnless { added || adding is Adding.CantUse || choosing != null }
    SlidingPanel(open.takeUnless { it is SourcePanel.Remove }) { panel, active, motion ->
        when (panel) {
            SourcePanel.How -> {
                HowPanel(
                    active,
                    onPhone = { ui.fromPhone(paired, actions) },
                    onType = { ui.panel = SourcePanel.Add },
                    onClose = closeAdd,
                    modifier = motion,
                )
            }

            SourcePanel.Add -> {
                AddPanel(adding, active, onAdd = actions.onAdd, onClose = closeAdd, onReset = actions.onDismiss, modifier = motion)
            }

            is SourcePanel.One -> {
                val source = panel.source
                val close = {
                    ui.panel = null
                    ui.focusNext = source.id
                }
                OnePanel(
                    source,
                    checks[source.id],
                    updates.sources.firstOrNull { it.source.id == source.id },
                    active,
                    onUpdate = {
                        close()
                        actions.onUpdate(source.id)
                    },
                    onCheck = {
                        ui.panel = null
                        ui.checking = source
                        actions.onCheck(source)
                    },
                    onRemove = { ui.panel = SourcePanel.Remove(source) },
                    onClose = close,
                    modifier = motion,
                )
            }

            is SourcePanel.Remove -> {}
        }
    }
    SlidingPanel((open as? SourcePanel.Remove)?.source) { source, active, _ ->
        ConfirmDialog(
            title = stringResource(R.string.sources_remove_title, source.name),
            body = stringResource(R.string.sources_remove_body),
            stay = stringResource(R.string.sources_keep),
            go = stringResource(R.string.sources_remove),
            active = active,
            onStay = {
                ui.panel = null
                ui.focusNext = source.id
            },
            onGo = {
                val installed = state.installed.orEmpty()
                val index = installed.indexOfFirst { it.id == source.id }
                ui.panel = null
                ui.waitingFor = source.id
                ui.addedFrom = ui.addSource
                ui.focusNext = (installed.getOrNull(index + 1) ?: installed.getOrNull(index - 1))?.id ?: ""
                actions.onRemove(source.id)
            },
            tag = REMOVE_SOURCE_DIALOG_TAG,
            icon = NeoIcons.Remove,
            goIcon = NeoIcons.Remove,
            iconTint = NeoTheme.colors.error,
        )
    }
    // Closing it clears the panel at once, so focus can leave before the list does.
    SlidingPanel(choosing?.takeIf { ui.panel == SourcePanel.Add }) { list, active, motion ->
        ChoosePanel(list, state.icons, active, actions, onClose = closeAdd, modifier = motion)
    }
    SlidingPanel((adding as? Adding.CantUse)?.source) { source, active, motion ->
        CantUsePanel(source, active, onClose = closeAdd, modifier = motion)
    }
}

/** Add a source: send it from a phone, which needs no typing, or type it here. */
@Composable
private fun BoxScope.HowPanel(
    active: Boolean,
    onPhone: () -> Unit,
    onType: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocus() }
    val title = stringResource(R.string.sources_add)
    SidePanel(title, active, onClose, modifier) {
        PanelHeading(title)
        NeoOptionRow(
            stringResource(R.string.sources_send_from_phone),
            onPhone,
            Modifier.focusRequester(first).testTag(FROM_PHONE_ENTRY_TAG),
            help = stringResource(R.string.from_phone_card_help),
            icon = NeoIcons.Phone,
        )
        NeoOptionRow(
            stringResource(R.string.sources_type),
            onType,
            Modifier.testTag(TYPE_LINK_TAG),
            help = stringResource(R.string.sources_type_help),
            icon = NeoIcons.Keyboard,
        )
    }
}

/** One [source]: its update, if there is one, checking it, and removing it. */
@Composable
private fun BoxScope.OnePanel(
    source: InstalledSource,
    check: SourceCheck?,
    update: SourceUpdate?,
    active: Boolean,
    onUpdate: () -> Unit,
    onCheck: () -> Unit,
    onRemove: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocus() }
    val out = (update?.status as? UpdateStatus.Available)?.version
    SidePanel(source.name, active, onClose, modifier) {
        PanelHeading(source.name, rowStatus(source, check, update).first)
        if (out != null) {
            NeoOptionRow(
                stringResource(R.string.sources_update_to, out),
                onUpdate,
                Modifier.focusRequester(first).testTag(updateTag(source.id)),
                help = stringResource(R.string.sources_version, source.version),
                icon = NeoIcons.Download,
            )
        }
        NeoOptionRow(
            stringResource(R.string.checks_check_now),
            onCheck,
            (if (out == null) Modifier.focusRequester(first) else Modifier).testTag(checkTag(source.id)),
            help = stringResource(R.string.checks_check_help),
            icon = NeoIcons.Reset,
        )
        NeoOptionRow(
            stringResource(R.string.sources_remove),
            onRemove,
            Modifier.testTag(removeTag(source.id)),
            icon = NeoIcons.Remove,
        )
    }
}

/**
 * A source's second line and how it stands, if that's known: why it can't be used, then an update installing, waiting
 * or failed, then its check, then what the last update check found, and otherwise its version.
 */
@Composable
private fun rowStatus(
    source: InstalledSource,
    check: SourceCheck?,
    update: SourceUpdate?,
): Pair<String, NeoRowState?> {
    val colors = NeoTheme.colors
    source.problem?.let { return stringResource(it.reason) to NeoRowState(stringResource(R.string.sources_state_cant_use), colors.error) }
    val found = update?.status
    val out = (found as? UpdateStatus.Available)?.version
    val updatedTo = update?.updatedTo
    return when {
        update?.installing == true && out != null -> {
            stringResource(R.string.sources_update_installing, out) to
                NeoRowState(stringResource(R.string.sources_state_updating), colors.accentText)
        }

        update?.waiting == true && out != null -> {
            stringResource(R.string.sources_update_waiting, out) to
                NeoRowState(stringResource(R.string.checks_waiting), colors.textSecondary)
        }

        update?.failed == true -> {
            stringResource(R.string.sources_update_failed, source.version) to
                NeoRowState(stringResource(R.string.sources_state_not_updated), colors.warning)
        }

        check != null -> {
            checkStatus(check)
        }

        // A version out after an update matters more than the update.
        out != null -> {
            stringResource(R.string.sources_update_out, source.version, out) to
                NeoRowState(stringResource(R.string.sources_state_update), colors.accentText)
        }

        updatedTo != null -> {
            stringResource(R.string.sources_updated, updatedTo) to NeoRowState(stringResource(R.string.sources_state_updated), colors.good)
        }

        found is UpdateStatus.NeedsNewerApp -> {
            stringResource(R.string.sources_update_newer_app, source.version, found.version) to null
        }

        found == UpdateStatus.NotChecked -> {
            stringResource(R.string.sources_update_no_list) to null
        }

        else -> {
            stringResource(R.string.sources_version, source.version) to null
        }
    }
}

/** A source's logo, [icon], on its own, or else the first letter of its [name] on a square of [background]. Decoration only. */
@Composable
internal fun SourceBadge(
    name: String,
    icon: Any?,
    background: Color = NeoTheme.colors.bgHigh,
    size: Dp = 40.dp,
    dimmed: Boolean = false,
) = SourceLogo(name, icon, size, radius = size / 4, background = background, dimmed = dimmed)

/**
 * Add a source: a field for the link or code, which opens the TV's keyboard on OK, and Add. While the app checks,
 * Add says so; if it fails, the reason shows under the field and the text stays. It opens with [onReset] for an error
 * left from before.
 */
@Composable
private fun BoxScope.AddPanel(
    adding: Adding,
    active: Boolean,
    onAdd: (String) -> Unit,
    onClose: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier,
) {
    val colors = NeoTheme.colors
    val text = rememberTextFieldState()
    val field = remember { FocusRequester() }
    val checking = adding == Adding.Checking
    val add = { if (!checking) onAdd(text.text.toString()) }
    LaunchedEffect(Unit) {
        field.requestFocus()
        // An error from before belongs to an earlier panel. One can go without closing itself, such as when Settings
        // is left while it slides in, so the panel drops it as it opens (#363).
        if (adding is Adding.Failed) onReset()
    }
    val title = stringResource(R.string.sources_add)
    SidePanel(title, active, onClose, modifier) {
        PanelHeading(title, stringResource(R.string.sources_add_body))
        Text(
            stringResource(R.string.sources_field_label).uppercase(),
            style = Overline,
            color = colors.textSecondary,
            modifier = Modifier.padding(top = 4.dp),
        )
        val label = stringResource(R.string.sources_field_label)
        TvTextField(
            text = text,
            label = label,
            options = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
            onAction = add,
            style = FieldText.copy(color = colors.textPrimary),
            cursor = colors.textPrimary,
            modifier = Modifier.testTag(SOURCE_FIELD_TAG).focusRequester(field),
        ) { focused, inner ->
            val ring = if (focused) BorderStroke(NeoTheme.dimensions.focusRing, colors.focusFill) else BorderStroke(1.dp, colors.lineSoft)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(FieldHeight)
                    .background(colors.bgBase, RoundedCornerShape(12.dp))
                    .border(ring, RoundedCornerShape(12.dp))
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (text.text.isEmpty()) Text(label, style = FieldText, color = colors.textTertiary)
                inner()
            }
        }
        (adding as? Adding.Failed)?.let {
            Text(stringResource(it.error.message), style = Body, color = colors.warning)
        }
        NeoButton(
            stringResource(if (checking) R.string.sources_checking else R.string.sources_add_button),
            onClick = add,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/**
 * Choose sources: the sources a list names, with the first you can pick focused, and Add for the ticked ones, which
 * asks for one with none ticked. Rows you can't pick say why, and focus skips them. While sources are added, Add says how far it has got and keeps focus, so a
 * row that changes can't take it away, and Back waits for them.
 */
@Composable
private fun BoxScope.ChoosePanel(
    choosing: Adding.Choosing,
    icons: Map<String, ByteArray>,
    active: Boolean,
    actions: SourceActions,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    val colors = NeoTheme.colors
    val first = remember { FocusRequester() }
    val firstId =
        choosing.choices
            .firstOrNull { it.status.canPick }
            ?.source
            ?.id
    LaunchedEffect(Unit) { first.requestFocus() }
    val ticked = choosing.choices.count { it.ticked }
    val progress = choosing.progress
    val title = pluralStringResource(R.plurals.sources_at_link, choosing.choices.size, choosing.choices.size)
    SidePanel(title, active, onClose = { if (progress == null) onClose() }, modifier) {
        PanelHeading(title, stringResource(R.string.sources_choose_body))
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(top = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            choosing.choices.forEach { choice ->
                key(choice.source.id) {
                    ChoiceRow(
                        choice,
                        icons[choice.source.id],
                        onToggle = { actions.onToggle(choice.source.id) },
                        modifier =
                            (if (choice.source.id == firstId) Modifier.focusRequester(first) else Modifier)
                                .focusProperties { canFocus = progress == null },
                    )
                }
            }
        }
        // Add with none ticked says to tick one, and keeps focus, so it's never a button that does nothing (#607).
        if (choosing.tickOne) {
            Text(
                stringResource(R.string.sources_tick_one),
                style = Body,
                color = colors.warning,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        NeoButton(
            when {
                progress != null -> stringResource(R.string.sources_adding, progress.done + 1, progress.total)
                ticked == 0 -> stringResource(R.string.sources_add_none)
                else -> pluralStringResource(R.plurals.sources_add_count, ticked, ticked)
            },
            onClick = { if (progress == null) actions.onAddTicked() },
            modifier = (if (firstId == null) Modifier.focusRequester(first) else Modifier).padding(top = 4.dp),
        )
    }
}

/**
 * A source in a list: a row with a tick box when it can be picked, else a dimmed line that says why. [icon] is the
 * logo the list links to, once it has arrived.
 */
@Composable
private fun ChoiceRow(
    choice: Choice,
    icon: ByteArray?,
    onToggle: () -> Unit,
    modifier: Modifier,
) {
    val colors = NeoTheme.colors
    val source = choice.source
    val status = choice.status
    val detail =
        when (status) {
            ChoiceStatus.New -> stringResource(R.string.sources_version, source.version)
            is ChoiceStatus.Update -> stringResource(R.string.sources_update, status.from, source.version)
            ChoiceStatus.Installed -> stringResource(R.string.sources_installed_version, source.version)
            ChoiceStatus.AddAgain -> stringResource(R.string.sources_add_again)
            is ChoiceStatus.CantUse -> stringResource(status.problem.short)
            ChoiceStatus.Failed -> stringResource(R.string.sources_failed)
        }
    val described = Modifier.testTag(choiceTag(source.id)).semantics { contentDescription = "${source.name}, $detail" }
    val warn = status is ChoiceStatus.CantUse || status == ChoiceStatus.Failed
    if (!status.canPick) {
        Row(
            described.fillMaxWidth().heightIn(min = ChoiceHeight).padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SourceBadge(source.name, icon, colors.bgHigh, ChoiceBadge, dimmed = true)
            ChoiceText(source.name, detail, colors.textSecondary, if (warn) colors.warning else colors.textSecondary)
        }
        return
    }
    // A tick box for TalkBack, though it's drawn as a row.
    val tick =
        Modifier.semantics {
            role = Role.Checkbox
            toggleableState = ToggleableState(choice.ticked)
        }
    NeoRow(onToggle, modifier.then(described).then(tick)) { focused ->
        Row(
            Modifier.heightIn(min = ChoiceHeight).padding(horizontal = 14.dp, vertical = 9.dp).clearAndSetSemantics {},
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val content = LocalContentColor.current
            SourceBadge(source.name, icon, colors.lineSoft, ChoiceBadge)
            ChoiceText(source.name, detail, content, if (warn && !focused) colors.warning else content.copy(alpha = 0.72f))
            TickBox(choice.ticked, outline = content.copy(alpha = if (focused) 1f else 0.6f))
        }
    }
}

@Composable
private fun RowScope.ChoiceText(
    name: String,
    detail: String,
    nameColor: Color,
    detailColor: Color,
) = Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(name, style = RowTitle, color = nameColor, maxLines = 1)
    Text(detail, style = Small, color = detailColor, maxLines = 1)
}

/** Pink with an ink tick when [ticked], else an empty square drawn in [outline]. */
@Composable
internal fun TickBox(
    ticked: Boolean,
    outline: Color,
) {
    val colors = NeoTheme.colors
    val shape = RoundedCornerShape(7.dp)
    Box(
        Modifier
            .size(24.dp)
            .then(if (ticked) Modifier.background(colors.accentFill, shape) else Modifier.border(2.dp, outline, shape)),
        contentAlignment = Alignment.Center,
    ) {
        if (ticked) Icon(NeoIcons.Tick, contentDescription = null, tint = colors.bgBase, modifier = Modifier.size(16.dp))
    }
}

/** Can't use this source: which source, and why. Close is the only button. */
@Composable
private fun BoxScope.CantUsePanel(
    source: InstalledSource,
    active: Boolean,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    val colors = NeoTheme.colors
    val close = remember { FocusRequester() }
    LaunchedEffect(Unit) { close.requestFocus() }
    val title = stringResource(R.string.sources_cant_use)
    SidePanel(title, active, onClose, modifier) {
        IconTile(NeoIcons.Warning, colors.warning)
        PanelHeading(title)
        // The source, between two lines.
        Column {
            Row(
                Modifier.padding(vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Not installed, so there's no logo saved for it.
                SourceBadge(source.name, icon = null)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(source.name, style = RowTitle, color = colors.textPrimary)
                    Text(stringResource(R.string.sources_version, source.version), style = Small, color = colors.textSecondary)
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.lineSoft))
        }
        source.problem?.let { Text(stringResource(it.reason), style = Body, color = colors.textSecondary) }
        Spacer(Modifier.weight(1f))
        NeoButton(stringResource(R.string.sources_close), onClick = onClose, modifier = Modifier.focusRequester(close))
    }
}

private val SourceProblem.reason
    get() =
        when (this) {
            SourceProblem.BUILT_FOR_NEWER_APP -> R.string.sources_built_for_newer_app
            SourceProblem.BUILT_FOR_OLDER_APP -> R.string.sources_built_for_older_app
            SourceProblem.BROKEN -> R.string.sources_broken
        }

internal val SourceProblem.short
    get() =
        when (this) {
            SourceProblem.BUILT_FOR_NEWER_APP -> R.string.sources_needs_newer_app
            SourceProblem.BUILT_FOR_OLDER_APP -> R.string.sources_needs_newer_source
            SourceProblem.BROKEN -> R.string.sources_does_not_work
        }

private val AddError.message
    get() =
        when (this) {
            AddError.NO_SUCH_CODE -> R.string.sources_error_code
            AddError.NOT_SECURE -> R.string.sources_error_not_secure
            AddError.NOT_A_SOURCE -> R.string.sources_error_not_a_source
            AddError.BROKEN_LIST -> R.string.sources_error_broken_list
            AddError.NOTHING_IN_LIST -> R.string.sources_error_nothing_in_list
            AddError.ALL_INSTALLED -> R.string.sources_error_all_installed
        }
