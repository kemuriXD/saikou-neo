package ani.saikou.neo.tv.settings

import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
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
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.SoftwareKeyboardControllerCompat
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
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
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoConfirmButtons
import ani.saikou.neo.tv.ui.NeoDialogButton
import ani.saikou.neo.tv.ui.NeoDialogButtons
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.SourceLogo
import ani.saikou.neo.tv.ui.forText
import java.io.File

internal const val ADD_SOURCE_TAG = "add-source"
internal const val SOURCE_FIELD_TAG = "source-field"

internal fun sourceTag(id: String) = "source-$id"

internal fun removeTag(id: String) = "remove-$id"

internal fun choiceTag(id: String) = "choice-$id"

internal const val FROM_PHONE_ENTRY_TAG = "add-from-phone"

internal fun updateTag(id: String) = "update-$id"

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
)

/** The panels Sources opens: adding a source, or asking before one is removed. */
internal sealed interface SourcePanel {
    data object Add : SourcePanel

    data class Remove(
        val source: InstalledSource,
    ) : SourcePanel
}

/** What the Sources pane and its panels share: the open panel, and where focus goes once one closes. */
internal class SourcesUi {
    var panel by mutableStateOf<SourcePanel?>(null)
    val addSource = FocusRequester()
    val fromPhone = FocusRequester()
    val checkAll = FocusRequester()

    /** Whether Add a source is to take focus once it shows, until it has. */
    var toAdd by mutableStateOf(false)

    /** Sends focus to Add a source while it's still to take it. Whether it did. */
    fun enterAdd(): Boolean = toAdd && runCatching { addSource.requestFocus() }.getOrDefault(false)

    val checks = mutableStateMapOf<String, FocusRequester>()

    /** The source whose check is open, and the one whose Check takes focus once it closes. */
    var checking by mutableStateOf<InstalledSource?>(null)
    var focusCheck by mutableStateOf<String?>(null)
    val rows = mutableStateMapOf<String, FocusRequester>()

    /** The source to focus next, or "" for Add a source, once [waitingFor] has left the list. */
    var focusNext by mutableStateOf<String?>(null)
    var waitingFor by mutableStateOf<String?>(null)

    fun row(id: String) = rows.getOrPut(id) { FocusRequester() }

    fun check(id: String) = checks.getOrPut(id) { FocusRequester() }

    val updates = mutableStateMapOf<String, FocusRequester>()

    fun update(id: String) = updates.getOrPut(id) { FocusRequester() }

    /** The heading's progress while updates install, where focus waits as the rows rest. */
    val progress = FocusRequester()
    var progressFocused by mutableStateOf(false)
}

// From the design: Add a source is 60 dp tall, each source 68 dp with a 40 dp logo or letter. The add panel is 376 dp.
private val AddRowHeight = 60.dp
private val SourceRowHeight = 68.dp
private val RowPadding = 18.dp
private val RowRadius = 14.dp
private val RowSpacing = 14.dp
private val Badge = 40.dp
private val BadgeRadius = 10.dp
private val RowPillHeight = 36.dp
internal val SourcePanelWidth = 376.dp
private val FieldHeight = 52.dp
private val EmptyIcon = 72.dp
internal val EmptyHeight = 400.dp
internal val ButtonHeight = 52.dp
private val ButtonPadding = 26.dp
private val EmptyTextWidth = 430.dp
private val ChoiceHeight = 56.dp
private val ChoiceBadge = 36.dp
private val FocusGlowColor = Color.White.copy(alpha = 0.3f)

internal val Overline
    @Composable get() =
        NeoTheme.typography.caption.copy(
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.6.sp,
        )

internal val Small
    @Composable get() = NeoTheme.typography.caption.copy(fontSize = 12.sp, lineHeight = 16.sp)

internal val Body
    @Composable get() = NeoTheme.typography.caption.copy(fontSize = 14.sp, lineHeight = 20.sp)

private val FieldText
    @Composable get() = NeoTheme.typography.body.copy(fontSize = 16.sp)

internal val RowTitle
    @Composable get() = NeoTheme.typography.label.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)

/**
 * The installed sources, under a line on what sources are and Add a source. With none, a short explanation and Add a
 * source on their own. Left goes back to [category]. Each source can be checked, or all at once; while [checks] run,
 * the rows rest and focus stays on Stop checks. Leaving Sources stops them. Opening Sources checks for [updates], and
 * a source with one gets Update, with Update all on the heading. While updates install the rows rest too, and focus
 * waits on the heading's progress.
 */
@Composable
internal fun SourcesPane(
    state: SourcesState,
    ui: SourcesUi,
    category: FocusRequester,
    checks: Map<String, SourceCheck>,
    actions: SourceActions,
    updates: UpdatesState = UpdatesState(),
) {
    DisposableEffect(Unit) { onDispose(actions.onStopChecks) }
    LaunchedEffect(Unit) { actions.onCheckUpdates() }
    val progress = updates.progress
    val updating = progress != null
    // Read before the progress leaves the heading, which takes its focus with it.
    val onProgress = ui.progressFocused
    var wasUpdating by remember { mutableStateOf(updating) }
    // Update and Update all go once updates start and the rows rest, so focus waits on the progress. Once updates finish
    // it goes to Check all, where the progress was. Showing Sources while updates install doesn't take focus.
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
        (if (going) ui.checkAll else ui.check(id)).requestFocus()
        ui.focusCheck = null
    }
    val installed = state.installed ?: return
    LaunchedEffect(Unit) { if (ui.toAdd) ui.addSource.requestFocus() }
    // Focus moves at once, so it never falls back to the categories, and again once a removed source has gone.
    LaunchedEffect(ui.focusNext, installed) {
        val next = ui.focusNext ?: return@LaunchedEffect
        (if (next.isEmpty()) ui.addSource else ui.row(next)).requestFocus()
        if (installed.none { it.id == ui.waitingFor }) {
            ui.focusNext = null
            ui.waitingFor = null
        }
    }
    val toCategory = Modifier.focusProperties { left = category }
    val empty = installed.isEmpty()
    val colors = NeoTheme.colors
    // One column for both looks, so Add a source stays the same node and keeps focus when the last source goes.
    Column(
        if (empty) Modifier.fillMaxWidth().height(EmptyHeight) else Modifier,
        verticalArrangement = if (empty) Arrangement.spacedBy(16.dp, Alignment.CenterVertically) else Arrangement.spacedBy(12.dp),
        horizontalAlignment = if (empty) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        if (empty) {
            EmptyHeader(NeoIcons.Puzzle, R.string.sources_empty_title, R.string.sources_empty_body)
        } else {
            Text(stringResource(R.string.settings_sources_intro), style = Body, color = colors.textMuted)
        }
        val openAdd = { ui.panel = SourcePanel.Add }
        val added = Modifier.onFocusChanged { if (it.isFocused) ui.toAdd = false }
        if (empty) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AddSource(true, onClick = openAdd, modifier = toCategory.focusRequester(ui.addSource).then(added))
                FromPhoneEntry(true, actions.onFromPhone, Modifier.focusRequester(ui.fromPhone))
            }
        } else {
            AddSource(false, onClick = openAdd, modifier = toCategory.focusRequester(ui.addSource).then(added))
            FromPhoneEntry(false, actions.onFromPhone, toCategory.focusRequester(ui.fromPhone))
        }
        if (empty) {
            EmptyNote(R.string.sources_trust)
        } else {
            Row(
                Modifier.fillMaxWidth().padding(end = RowPadding),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.sources_installed).uppercase(),
                    style = Overline,
                    color = colors.textFaint,
                    modifier = Modifier.weight(1f),
                )
                if (updating) {
                    // A pill that does nothing when pressed, so focus waiting here shows like it does anywhere else.
                    val text = stringResource(R.string.sources_updating, progress.done + 1, progress.total)
                    RowPill(
                        text,
                        NeoIcons.Busy,
                        text,
                        onClick = {},
                        toCategory
                            .testTag(UPDATE_PROGRESS_TAG)
                            .focusRequester(ui.progress)
                            .onFocusChanged { ui.progressFocused = it.isFocused },
                    )
                } else {
                    if (updates.updates > 0) {
                        val text = stringResource(R.string.sources_update_all, updates.updates)
                        // Down goes to the first Update, not the Check under it.
                        val first =
                            updates.sources
                                .firstOrNull { it.status is UpdateStatus.Available }
                                ?.source
                                ?.id
                        val down = Modifier.focusProperties { first?.let { down = ui.update(it) } }
                        // It rests while sources are checked.
                        val idle = Modifier.focusProperties { canFocus = !going }
                        RowPill(
                            text,
                            NeoIcons.Download,
                            text,
                            actions.onUpdateAll,
                            toCategory.then(down).then(idle).testTag(UPDATE_ALL_TAG),
                        )
                    }
                    CheckAllPill(
                        going,
                        onCheckAll = actions.onCheckAll,
                        onStop = actions.onStopChecks,
                        modifier = toCategory.testTag(CHECK_ALL_TAG).focusRequester(ui.checkAll),
                    )
                }
            }
        }
        // The rows rest while sources are checked or updates install.
        val resting = Modifier.focusProperties { canFocus = !going && !updating }
        val found = updates.sources.associateBy { it.source.id }
        installed.forEach { source ->
            key(source.id) {
                SourceRow(
                    source,
                    checks[source.id],
                    found[source.id],
                    canUpdate = !updating,
                    onUpdate = { actions.onUpdate(source.id) },
                    updateModifier = toCategory.then(resting).focusRequester(ui.update(source.id)),
                    onCheck = {
                        ui.checking = source
                        actions.onCheck(source)
                    },
                    onRemove = { ui.panel = SourcePanel.Remove(source) },
                    modifier = toCategory.then(resting).focusRequester(ui.check(source.id)),
                    removeModifier = resting.focusRequester(ui.row(source.id)),
                )
            }
        }
    }
}

/** The add, remove and can't-use panels, over the whole screen. */
@Composable
internal fun BoxScope.SourcesPanels(
    state: SourcesState,
    ui: SourcesUi,
    actions: SourceActions,
    checks: Map<String, SourceCheck>,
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
    SlidingPanel(open) { panel, active, motion ->
        when (panel) {
            SourcePanel.Add -> {
                AddPanel(adding, active, onAdd = actions.onAdd, onClose = closeAdd, onReset = actions.onDismiss, modifier = motion)
            }

            is SourcePanel.Remove -> {
                val keep = {
                    ui.panel = null
                    ui.focusNext = panel.source.id
                }
                RemovePanel(
                    panel.source,
                    active,
                    onRemove = {
                        val installed = state.installed.orEmpty()
                        val index = installed.indexOfFirst { it.id == panel.source.id }
                        ui.panel = null
                        ui.waitingFor = panel.source.id
                        ui.focusNext = (installed.getOrNull(index + 1) ?: installed.getOrNull(index - 1))?.id ?: ""
                        actions.onRemove(panel.source.id)
                    },
                    onKeep = keep,
                    modifier = motion,
                )
            }
        }
    }
    // Closing it clears the panel at once, so focus can leave before the list does.
    SlidingPanel(choosing?.takeIf { ui.panel == SourcePanel.Add }) { list, active, motion ->
        ChoosePanel(list, state.icons, active, actions, onClose = closeAdd, modifier = motion)
    }
    SlidingPanel((adding as? Adding.CantUse)?.source) { source, active, motion ->
        CantUsePanel(source, active, onClose = closeAdd, modifier = motion)
    }
}

/** An empty pane's top: [icon] in a round tile, [title] and [body], centred. Sources with none, Account signed out. */
@Composable
internal fun EmptyHeader(
    icon: ImageVector,
    @StringRes title: Int,
    @StringRes body: Int,
) {
    val colors = NeoTheme.colors
    Box(
        Modifier
            .size(EmptyIcon)
            .background(colors.surface, CircleShape)
            .border(1.dp, colors.line, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = colors.pink, modifier = Modifier.size(34.dp))
    }
    Text(
        stringResource(title),
        style = NeoTheme.typography.headline.copy(fontSize = 24.sp, lineHeight = 32.sp),
        color = colors.paper,
    )
    Text(
        stringResource(body),
        style = Body,
        color = colors.textMuted,
        textAlign = TextAlign.Center,
        modifier = Modifier.widthIn(max = EmptyTextWidth),
    )
}

/** The faint note under an empty pane's button. */
@Composable
internal fun EmptyNote(
    @StringRes note: Int,
) {
    Text(
        stringResource(note),
        style = Small,
        color = NeoTheme.colors.textFaint,
        textAlign = TextAlign.Center,
        modifier = Modifier.widthIn(max = EmptyTextWidth).padding(top = 10.dp),
    )
}

/** A wide row that turns paper with a glow on focus, without growing. */
@Composable
internal fun WideRow(
    onClick: () -> Unit,
    height: Dp,
    container: Color,
    modifier: Modifier,
    button: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = NeoTheme.colors
    Surface(
        onClick = onClick,
        modifier =
            modifier
                .then(if (button) Modifier else Modifier.fillMaxWidth())
                .heightIn(min = height),
        shape = ClickableSurfaceDefaults.shape(if (button) CircleShape else RoundedCornerShape(RowRadius)),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = container,
                contentColor = colors.paper,
                focusedContainerColor = colors.focus,
                focusedContentColor = colors.onFocus,
                pressedContainerColor = colors.focus,
                pressedContentColor = colors.onFocus,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = if (button) NeoTheme.dimensions.focusScaleButton else 1f),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow(FocusGlowColor, NeoTheme.dimensions.glowFocus)),
    ) {
        Row(
            Modifier
                .heightIn(min = height)
                .padding(horizontal = if (button) ButtonPadding else RowPadding, vertical = if (button) 0.dp else 8.dp),
            horizontalArrangement = Arrangement.spacedBy(RowSpacing),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            content()
        }
    }
}

/** Add a source: a wide row over the list, or with no sources, a button of its own. */
@Composable
private fun AddSource(
    empty: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val colors = NeoTheme.colors
    WideRow(
        onClick,
        if (empty) ButtonHeight else AddRowHeight,
        if (empty) colors.fillTonal else colors.surfaceRaised,
        modifier.testTag(ADD_SOURCE_TAG).padding(top = if (empty) 4.dp else 0.dp),
        button = empty,
    ) {
        Icon(NeoIcons.Add, contentDescription = null, modifier = Modifier.size(if (empty) 20.dp else 22.dp))
        if (empty) {
            Text(stringResource(R.string.sources_add), style = RowTitle.copy(fontSize = 16.sp))
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.sources_add), style = RowTitle)
                Text(stringResource(R.string.sources_add_help), style = Small, color = LocalContentColor.current.copy(alpha = 0.72f))
            }
        }
    }
}

/** Add from my phone: a wide row under Add a source, or with no sources, a button beside it. */
@Composable
private fun FromPhoneEntry(
    empty: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val colors = NeoTheme.colors
    WideRow(
        onClick,
        if (empty) ButtonHeight else AddRowHeight,
        if (empty) colors.fillTonal else colors.surfaceRaised,
        modifier.testTag(FROM_PHONE_ENTRY_TAG).padding(top = if (empty) 4.dp else 0.dp),
        button = empty,
    ) {
        Icon(NeoIcons.Phone, contentDescription = null, modifier = Modifier.size(if (empty) 20.dp else 22.dp))
        if (empty) {
            Text(stringResource(R.string.from_phone_card), style = RowTitle.copy(fontSize = 16.sp))
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.from_phone_card), style = RowTitle)
                Text(stringResource(R.string.from_phone_card_help), style = Small, color = LocalContentColor.current.copy(alpha = 0.72f))
            }
        }
    }
}

/**
 * A source: its letter, name, and version, why it can't be used, how its check went or what its [update] is, with
 * Update, when it has one and [canUpdate], Check and Remove pills at the end. The row is a card; focus goes to a pill,
 * which turns paper, and the row lifts to the raised surface around it. [modifier] is the Check pill's. TalkBack reads
 * the source with each pill.
 */
@Composable
private fun SourceRow(
    source: InstalledSource,
    sourceCheck: SourceCheck?,
    update: SourceUpdate?,
    canUpdate: Boolean,
    onUpdate: () -> Unit,
    onCheck: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier,
    updateModifier: Modifier,
    removeModifier: Modifier,
) {
    val colors = NeoTheme.colors
    val status = rowStatus(source, sourceCheck, update)
    val detail = status.first
    var focused by remember { mutableStateOf(false) }
    val lift by animateColorAsState(if (focused) colors.surfaceRaised else colors.surface, label = "row")
    Row(
        Modifier
            .testTag(sourceTag(source.id))
            .fillMaxWidth()
            .heightIn(min = SourceRowHeight)
            .background(lift, RoundedCornerShape(RowRadius))
            .padding(horizontal = RowPadding, vertical = 8.dp)
            .onFocusChanged { focused = it.hasFocus },
        horizontalArrangement = Arrangement.spacedBy(RowSpacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SourceBadge(source.name, source.icon?.let(::File), if (focused) colors.line else colors.surfaceRaised)
        Column(Modifier.weight(1f).clearAndSetSemantics {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(source.name, style = RowTitle, color = colors.paper, maxLines = 1)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                status.second?.let { (icon, tint) ->
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
                }
                Text(detail, style = Small, color = colors.textMuted)
            }
        }
        val out = (update?.status as? UpdateStatus.Available)?.version
        if (out != null && canUpdate) {
            val updateText = stringResource(R.string.sources_update_button)
            RowPill(
                updateText,
                NeoIcons.Download,
                "${source.name}, $detail. $updateText",
                onUpdate,
                updateModifier.testTag(updateTag(source.id)),
            )
        }
        val checkText = stringResource(R.string.checks_check)
        val removeText = stringResource(R.string.sources_remove)
        RowPill(checkText, NeoIcons.Pulse, "${source.name}, $detail. $checkText", onCheck, modifier.testTag(checkTag(source.id)))
        RowPill(removeText, NeoIcons.Remove, "${source.name}, $detail. $removeText", onRemove, removeModifier.testTag(removeTag(source.id)))
    }
}

/**
 * A source row's second line, with an icon in its colour or none: why it can't be used, then an update installing,
 * waiting or failed, then its check, then what the last update check found, and otherwise its version.
 */
@Composable
private fun rowStatus(
    source: InstalledSource,
    check: SourceCheck?,
    update: SourceUpdate?,
): Pair<String, Pair<ImageVector, Color>?> {
    val colors = NeoTheme.colors
    source.problem?.let { return stringResource(it.reason) to null }
    val found = update?.status
    val out = (found as? UpdateStatus.Available)?.version
    val updatedTo = update?.updatedTo
    return when {
        update?.installing == true && out != null -> {
            stringResource(R.string.sources_update_installing, out) to (NeoIcons.Busy to colors.pink)
        }

        update?.waiting == true && out != null -> {
            stringResource(R.string.sources_update_waiting, out) to (NeoIcons.Waiting to colors.textMuted)
        }

        update?.failed == true -> {
            stringResource(R.string.sources_update_failed, source.version) to (NeoIcons.Warning to colors.warning)
        }

        check != null -> {
            checkStatus(check)
        }

        // A version out after an update matters more than the update.
        out != null -> {
            stringResource(R.string.sources_update_out, source.version, out) to (NeoIcons.UpdateOut to colors.pink)
        }

        updatedTo != null -> {
            stringResource(R.string.sources_updated, updatedTo) to (NeoIcons.Passed to colors.paper)
        }

        found is UpdateStatus.NeedsNewerApp -> {
            stringResource(R.string.sources_update_newer_app, source.version, found.version) to (NeoIcons.Info to colors.textMuted)
        }

        found == UpdateStatus.NotChecked -> {
            stringResource(R.string.sources_update_no_list) to (NeoIcons.Info to colors.textMuted)
        }

        else -> {
            stringResource(R.string.sources_version, source.version) to null
        }
    }
}

/** A small pill with an icon and words, read out as [description]. It turns paper and grows on focus. */
@Composable
internal fun RowPill(
    text: String,
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val colors = NeoTheme.colors
    Surface(
        onClick = onClick,
        modifier = modifier.height(RowPillHeight).semantics { contentDescription = description },
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = colors.surfaceRaised,
                contentColor = colors.textMuted,
                focusedContainerColor = colors.focus,
                focusedContentColor = colors.onFocus,
                pressedContainerColor = colors.focus,
                pressedContentColor = colors.onFocus,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = NeoTheme.dimensions.focusScaleButton),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow(FocusGlowColor, NeoTheme.dimensions.glowFocus)),
    ) {
        Row(
            Modifier.height(RowPillHeight).padding(horizontal = 14.dp).clearAndSetSemantics {},
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Text(text, style = Body.copy(fontWeight = FontWeight.SemiBold))
        }
    }
}

/** A source's logo, [icon], on its own, or else the first letter of its [name] on a square of [background]. Decoration only. */
@Composable
internal fun SourceBadge(
    name: String,
    icon: Any?,
    background: Color = NeoTheme.colors.surfaceRaised,
    size: Dp = Badge,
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
    // The field only starts its text session, which tells the keyboard it's a link field with Go, once OK asks to
    // type. Without one, a keyboard like Fire TV's types into a plain view and sends Enter for Go (#355). After that,
    // OK reopens a keyboard that Back closed.
    val view = LocalView.current
    val keyboard = remember(view) { SoftwareKeyboardControllerCompat(view) }
    var focused by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val checking = adding == Adding.Checking
    val add = { if (!checking) onAdd(text.text.toString()) }
    LaunchedEffect(Unit) {
        field.requestFocus()
        // An error from before belongs to an earlier panel. One can go without closing itself, such as when Settings
        // is left while it slides in, so the panel drops it as it opens (#363).
        if (adding is Adding.Failed) onReset()
    }
    val title = stringResource(R.string.sources_add)
    SidePanel(title, SourcePanelWidth, active, onClose, modifier) {
        Text(title, style = PaneTitle, color = colors.paper)
        Text(stringResource(R.string.sources_add_body), style = Body, color = colors.textMuted)
        Text(
            stringResource(R.string.sources_field_label).uppercase(),
            style = Overline,
            color = colors.textMuted,
            modifier = Modifier.padding(top = 4.dp),
        )
        val label = stringResource(R.string.sources_field_label)
        val ring = if (focused) BorderStroke(NeoTheme.dimensions.focusRing, colors.focus) else BorderStroke(1.dp, colors.line)
        // Fire TV's keyboard always has a Previous key, which Back presses. With one field, it closes the keyboard.
        InterceptPlatformTextInput({ request, next ->
            next.startInputMethod { info -> PreviousCloses(request.createInputConnection(info), keyboard::hide) }
        }) {
            BasicTextField(
                state = text,
                modifier =
                    Modifier
                        .testTag(SOURCE_FIELD_TAG)
                        .focusRequester(field)
                        .onFocusChanged {
                            focused = it.isFocused
                            if (!it.isFocused) typing = false
                        }
                        // OK opens the keyboard, so moving through the panel doesn't. The field is one line, so Down
                        // goes to Add even when the cursor isn't at the end.
                        .onPreviewKeyEvent { event ->
                            val ok = event.key == Key.DirectionCenter || event.key == Key.Enter
                            if (ok && event.type == KeyEventType.KeyUp) {
                                if (typing) keyboard.show() else typing = true
                            }
                            val down = event.key == Key.DirectionDown
                            if (down && event.type == KeyEventType.KeyDown) focusManager.moveFocus(FocusDirection.Down)
                            ok || down
                        }.semantics { contentDescription = label },
                textStyle = FieldText.copy(color = colors.paper),
                keyboardOptions =
                    KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Go,
                        autoCorrectEnabled = false,
                        showKeyboardOnFocus = typing,
                    ),
                onKeyboardAction = {
                    keyboard.hide()
                    add()
                },
                lineLimits = TextFieldLineLimits.SingleLine,
                cursorBrush = SolidColor(colors.paper),
                decorator = { inner ->
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(FieldHeight)
                            .background(colors.ink, RoundedCornerShape(12.dp))
                            .border(
                                ring,
                                RoundedCornerShape(12.dp),
                            ).padding(horizontal = 16.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (text.text.isEmpty()) Text(label, style = FieldText, color = colors.textFaint)
                        inner()
                    }
                },
            )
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

/** Sends every editor action on, except Previous, which only runs [close]. */
private class PreviousCloses(
    target: InputConnection,
    private val close: () -> Unit,
) : InputConnectionWrapper(target, false) {
    override fun performEditorAction(editorAction: Int): Boolean {
        if (editorAction != EditorInfo.IME_ACTION_PREVIOUS) return super.performEditorAction(editorAction)
        close()
        return true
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
    val title = stringResource(R.string.sources_choose_title)
    SidePanel(title, SourcePanelWidth, active, onClose = { if (progress == null) onClose() }, modifier) {
        Text(title, style = PaneTitle, color = colors.paper)
        Text(stringResource(R.string.sources_choose_body), style = Body, color = colors.textMuted)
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
            described.fillMaxWidth().heightIn(min = ChoiceHeight.forText()).padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SourceBadge(source.name, icon, colors.surfaceRaised, ChoiceBadge, dimmed = true)
            ChoiceText(source.name, detail, colors.textMuted, if (warn) colors.warning else colors.textMuted)
        }
        return
    }
    var focused by remember { mutableStateOf(false) }
    // A tick box for TalkBack, though it's drawn as a row.
    val tick =
        Modifier.semantics {
            role = Role.Checkbox
            toggleableState = ToggleableState(choice.ticked)
        }
    Surface(
        onClick = onToggle,
        modifier =
            modifier
                .then(described)
                .then(tick)
                .fillMaxWidth()
                .heightIn(min = ChoiceHeight.forText())
                .onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = colors.surfaceRaised,
                contentColor = colors.paper,
                focusedContainerColor = colors.focus,
                focusedContentColor = colors.onFocus,
                pressedContainerColor = colors.focus,
                pressedContentColor = colors.onFocus,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow(FocusGlowColor, NeoTheme.dimensions.glowFocus)),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = ChoiceHeight.forText())
                .padding(horizontal = 14.dp)
                .clearAndSetSemantics {},
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val content = LocalContentColor.current
            SourceBadge(source.name, icon, colors.line, ChoiceBadge)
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
            .then(if (ticked) Modifier.background(colors.pink, shape) else Modifier.border(2.dp, outline, shape)),
        contentAlignment = Alignment.Center,
    ) {
        if (ticked) Icon(NeoIcons.Tick, contentDescription = null, tint = colors.ink, modifier = Modifier.size(16.dp))
    }
}

/** Asks before [source] is removed, with Keep focused. */
@Composable
private fun BoxScope.RemovePanel(
    source: InstalledSource,
    active: Boolean,
    onRemove: () -> Unit,
    onKeep: () -> Unit,
    modifier: Modifier,
) {
    val title = stringResource(R.string.sources_remove_title, source.name)
    SidePanel(title, SourcePanelWidth, active, onKeep, modifier) {
        Text(title, style = PaneTitle, color = NeoTheme.colors.paper, modifier = Modifier.padding(bottom = 8.dp))
        NeoConfirmButtons(
            stringResource(R.string.sources_keep),
            onKeep,
            stringResource(R.string.sources_remove),
            onRemove,
            riskyIcon = NeoIcons.Remove,
        )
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
    SidePanel(title, SourcePanelWidth, active, onClose, modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(NeoIcons.Warning, contentDescription = null, tint = colors.warning, modifier = Modifier.size(24.dp))
            Text(title, style = PaneTitle, color = colors.paper)
        }
        // The source, between two lines.
        Column {
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
            Row(
                Modifier.padding(vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Not installed, so there's no logo saved for it.
                SourceBadge(source.name, icon = null)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(source.name, style = RowTitle, color = colors.paper)
                    Text(stringResource(R.string.sources_version, source.version), style = Small, color = colors.textMuted)
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
        }
        source.problem?.let { Text(stringResource(it.reason), style = Body, color = colors.textMuted) }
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
