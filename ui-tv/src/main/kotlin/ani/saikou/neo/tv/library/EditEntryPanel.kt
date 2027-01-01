package ani.saikou.neo.tv.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import ani.saikou.neo.shared.account.EntryDate
import ani.saikou.neo.shared.account.ListDate
import ani.saikou.neo.shared.catalogue.preferred
import ani.saikou.neo.shared.library.DatePart
import ani.saikou.neo.shared.library.EditDraft
import ani.saikou.neo.shared.library.EntryEditor
import ani.saikou.neo.shared.library.moved
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.ListStatuses
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.NeoOptionRow
import ani.saikou.neo.tv.ui.NeoPanel
import ani.saikou.neo.tv.ui.NeoRow
import ani.saikou.neo.tv.ui.PanelDim
import ani.saikou.neo.tv.ui.PanelDivider
import ani.saikou.neo.tv.ui.PanelHeading
import ani.saikou.neo.tv.ui.ThinLine
import ani.saikou.neo.tv.ui.TightPanelGap
import ani.saikou.neo.tv.ui.keepsArrowsIn
import ani.saikou.neo.tv.ui.listStatusTag
import ani.saikou.neo.tv.ui.monthName
import ani.saikou.neo.tv.ui.shown
import ani.saikou.neo.tv.ui.statusName

/**
 * The side panel for changing a show's entry (ADR 0106). Changes save themselves, so there's no Save: [editor] sends them
 * once they've been left alone, and at once when the panel closes or the TV leaves the app. OK on List opens the lists, and
 * on a date its day, month and year; left and right change a number. [onOpen] opens the show's Details, where the panel isn't
 * already over them, and [onRemoved] is called once the show is off your list.
 */
@Composable
internal fun EditEntryPanel(
    editor: EntryEditor,
    malConnected: Boolean,
    onRemoved: () -> Unit,
    onClose: () -> Unit,
    onOpen: (() -> Unit)? = null,
    startOnScore: Boolean = false,
) {
    val draft by editor.draft.collectAsStateWithLifecycle()
    val failed by editor.failed.collectAsStateWithLifecycle()
    var page by remember { mutableStateOf(EditPage.ENTRY) }
    val list = remember { FocusRequester() }
    val started = remember { FocusRequester() }
    val finished = remember { FocusRequester() }
    val score = remember { FocusRequester() }
    var start by remember { mutableStateOf(if (startOnScore) score else list) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { editor.flush() }
    BackHandler {
        if (page != EditPage.ENTRY) {
            page = EditPage.ENTRY
        } else {
            // Once it has said that saving failed, Back gives the change up.
            if (!failed) editor.flush()
            onClose()
        }
    }
    // The panel is on screen a frame later, and a focus request before that finds nothing.
    LaunchedEffect(page) {
        withFrameNanos { }
        val _ = runCatching { start.requestFocus() }
    }
    val title =
        draft.show.title
            .preferred()
            .orEmpty()
    Box(Modifier.fillMaxSize().testTag(EDIT_PANEL_TAG)) {
        PanelDim()
        NeoPanel(Modifier.keepsArrowsIn()) {
            if (page == EditPage.LIST) {
                PanelHeading(stringResource(R.string.library_edit_list), eyebrow = title)
                ListStatuses.forEach { status ->
                    NeoOptionRow(
                        name = statusName(status),
                        ticked = status == draft.status,
                        onClick = {
                            editor.edit(draft.copy(status = status))
                            page = EditPage.ENTRY
                        },
                        modifier =
                            Modifier
                                .then(if (status == draft.status) Modifier.focusRequester(list) else Modifier)
                                .testTag(listStatusTag(status)),
                    )
                }
                return@NeoPanel
            }
            val details = draft.details
            if (page == EditPage.STARTED || page == EditPage.FINISHED) {
                val starting = page == EditPage.STARTED
                PanelHeading(
                    stringResource(if (starting) R.string.library_edit_started else R.string.library_edit_finished),
                    eyebrow = title,
                )
                DateRows(
                    if (starting) details.started else details.finished,
                    editor.today(),
                    onPick = {
                        editor.edit(draft.copy(details = if (starting) details.copy(started = it) else details.copy(finished = it)))
                    },
                    first = if (starting) started else finished,
                )
                return@NeoPanel
            }
            val saves =
                when {
                    !malConnected -> R.string.library_edit_saves_anilist
                    details.private -> R.string.library_edit_saves_private
                    else -> R.string.library_edit_saves_both
                }
            PanelHeading(title, stringResource(saves))
            // Every row fits on a TV with the usual text size. With larger text, or one more to try again, they scroll.
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(TightPanelGap),
            ) {
                NeoOptionRow(
                    name = stringResource(R.string.library_edit_list),
                    value = statusName(draft.status),
                    icon = NeoIcons.Library,
                    onClick = {
                        start = list
                        page = EditPage.LIST
                    },
                    minHeight = EntryRowHeight,
                    modifier = Modifier.focusRequester(list).testTag(EDIT_STATUS_TAG),
                )
                Stepper(
                    name = stringResource(R.string.library_edit_progress),
                    value = progressText(draft),
                    icon = NeoIcons.Episodes,
                    onStep = { editor.edit(draft.progressMoved(it)) },
                    modifier = Modifier.testTag(EDIT_PROGRESS_TAG),
                )
                Stepper(
                    name = stringResource(R.string.library_edit_score),
                    value = scoreText(draft),
                    icon = NeoIcons.Star,
                    onStep = { editor.edit(draft.scoreMoved(it)) },
                    modifier = Modifier.focusRequester(score).testTag(EDIT_SCORE_TAG),
                )
                NeoOptionRow(
                    name = stringResource(R.string.library_edit_started),
                    value = details.started?.shown() ?: stringResource(R.string.library_edit_not_yet),
                    icon = NeoIcons.Schedule,
                    onClick = {
                        start = started
                        page = EditPage.STARTED
                    },
                    minHeight = EntryRowHeight,
                    modifier = Modifier.focusRequester(started).testTag(EDIT_STARTED_TAG),
                )
                NeoOptionRow(
                    name = stringResource(R.string.library_edit_finished),
                    value = details.finished?.shown() ?: stringResource(R.string.library_edit_not_yet),
                    icon = NeoIcons.Schedule,
                    onClick = {
                        start = finished
                        page = EditPage.FINISHED
                    },
                    minHeight = EntryRowHeight,
                    modifier = Modifier.focusRequester(finished).testTag(EDIT_FINISHED_TAG),
                )
                Stepper(
                    name = stringResource(R.string.library_edit_rewatches),
                    value = details.rewatches.toString(),
                    icon = NeoIcons.Reset,
                    onStep = { editor.edit(draft.rewatchesMoved(it)) },
                    modifier = Modifier.testTag(EDIT_REWATCHES_TAG),
                )
                NeoOptionRow(
                    name = stringResource(R.string.library_edit_private),
                    value = stringResource(if (details.private) R.string.settings_on else R.string.settings_off),
                    icon = NeoIcons.Lock,
                    onClick = { editor.edit(draft.copy(details = details.copy(private = !details.private))) },
                    minHeight = EntryRowHeight,
                    modifier = Modifier.testTag(EDIT_PRIVATE_TAG),
                )
                if (failed) {
                    NeoOptionRow(
                        name = stringResource(R.string.try_again),
                        help = stringResource(R.string.library_edit_failed),
                        icon = NeoIcons.Warning,
                        // The row goes as soon as it's pressed, so focus moves off it first.
                        onClick = {
                            list.requestFocus()
                            editor.retry()
                        },
                        modifier = Modifier.testTag(EDIT_RETRY_TAG),
                    )
                }
                ThinLine()
                onOpen?.let { open ->
                    NeoOptionRow(
                        name = stringResource(R.string.library_edit_open),
                        icon = NeoIcons.Info,
                        onClick = {
                            editor.flush()
                            open()
                        },
                        minHeight = EntryRowHeight,
                        modifier = Modifier.testTag(EDIT_OPEN_TAG),
                    )
                }
                NeoOptionRow(
                    name = stringResource(R.string.library_edit_remove),
                    icon = NeoIcons.Remove,
                    onClick = { editor.remove(onRemoved) },
                    minHeight = EntryRowHeight,
                    modifier = Modifier.testTag(EDIT_REMOVE_TAG),
                )
            }
        }
    }
}

private enum class EditPage { ENTRY, LIST, STARTED, FINISHED }

/** The rows that set a [date], with [first] on the one focus starts at. No date has the day, month and year empty. */
@Composable
private fun DateRows(
    date: EntryDate?,
    today: ListDate,
    onPick: (EntryDate?) -> Unit,
    first: FocusRequester,
) {
    val none = stringResource(R.string.library_edit_no_part)
    val move = { part: DatePart -> { by: Int -> onPick(date.moved(part, by, today)) } }
    Stepper(
        name = stringResource(R.string.library_edit_day),
        value = date?.day?.toString() ?: none,
        onStep = move(DatePart.DAY),
        modifier = Modifier.focusRequester(first).testTag(EDIT_DAY_TAG),
    )
    Stepper(
        name = stringResource(R.string.library_edit_month),
        value = date?.takeIf { it.month != null }?.monthName() ?: none,
        onStep = move(DatePart.MONTH),
        modifier = Modifier.testTag(EDIT_MONTH_TAG),
    )
    Stepper(
        name = stringResource(R.string.library_edit_year),
        value = date?.year?.toString() ?: none,
        onStep = move(DatePart.YEAR),
        modifier = Modifier.testTag(EDIT_YEAR_TAG),
    )
    PanelDivider()
    val now = EntryDate(today.year, today.month, today.day)
    NeoOptionRow(
        name = stringResource(R.string.library_edit_today),
        ticked = date == now,
        onClick = { onPick(now) },
        modifier = Modifier.testTag(EDIT_TODAY_TAG),
    )
    NeoOptionRow(
        name = stringResource(R.string.library_edit_no_date),
        ticked = date == null,
        onClick = { onPick(null) },
        modifier = Modifier.testTag(EDIT_NO_DATE_TAG),
    )
}

/** A row whose value left and right change by one, with arrows round it while it has focus. */
@Composable
private fun Stepper(
    name: String,
    value: String,
    onStep: (Int) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    NeoRow(
        onClick = {},
        modifier =
            modifier.onPreviewKeyEvent {
                val by =
                    when (it.key) {
                        Key.DirectionLeft -> -1
                        Key.DirectionRight -> 1
                        else -> return@onPreviewKeyEvent false
                    }
                if (it.type == KeyEventType.KeyDown) onStep(by)
                true
            },
    ) { focused ->
        Row(
            Modifier.heightIn(min = EntryRowHeight).padding(horizontal = StepperPadding),
            horizontalArrangement = Arrangement.spacedBy(StepperPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon?.let { Icon(it, contentDescription = null, modifier = Modifier.size(20.dp)) }
            Text(name, style = typography.label, modifier = Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (focused) Icon(NeoIcons.ChevronLeft, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(value, style = typography.label, color = if (focused) colors.focusText else colors.textSecondary, maxLines = 1)
                if (focused) Icon(NeoIcons.Chevron, contentDescription = null, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun scoreText(draft: EditDraft): String {
    val shown = draft.scoreFormat.show(draft.score) ?: return stringResource(R.string.library_edit_no_score)
    val max = draft.scoreFormat.show(draft.scoreFormat.max).orEmpty()
    return stringResource(R.string.library_edit_of, shown, max)
}

@Composable
private fun progressText(draft: EditDraft): String =
    draft.show.episodes?.let { stringResource(R.string.library_edit_of, draft.progress.toString(), it.toString()) }
        ?: draft.progress.toString()

internal const val EDIT_PANEL_TAG = "library-edit-panel"
internal const val EDIT_REMOVE_TAG = "library-edit-remove"
internal const val EDIT_RETRY_TAG = "library-edit-retry"
internal const val EDIT_OPEN_TAG = "library-edit-open"
internal const val EDIT_STATUS_TAG = "library-edit-status"
internal const val EDIT_SCORE_TAG = "library-edit-score"
internal const val EDIT_PROGRESS_TAG = "library-edit-progress"
internal const val EDIT_STARTED_TAG = "library-edit-started"
internal const val EDIT_FINISHED_TAG = "library-edit-finished"
internal const val EDIT_REWATCHES_TAG = "library-edit-rewatches"
internal const val EDIT_PRIVATE_TAG = "library-edit-private"
internal const val EDIT_DAY_TAG = "library-edit-day"
internal const val EDIT_MONTH_TAG = "library-edit-month"
internal const val EDIT_YEAR_TAG = "library-edit-year"
internal const val EDIT_TODAY_TAG = "library-edit-today"
internal const val EDIT_NO_DATE_TAG = "library-edit-no-date"

// From the design, lower than other panels' rows so that all of them fit.
private val EntryRowHeight = 38.dp

// As far in as the option rows beside it.
private val StepperPadding = 14.dp
