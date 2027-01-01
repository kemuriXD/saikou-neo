package ani.saikou.neo.tv.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import ani.saikou.neo.shared.catalogue.preferred
import ani.saikou.neo.shared.library.EditDraft
import ani.saikou.neo.shared.library.EntryEditor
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
import ani.saikou.neo.tv.ui.keepsArrowsIn
import ani.saikou.neo.tv.ui.listStatusTag
import ani.saikou.neo.tv.ui.statusName

/**
 * The side panel for changing a show's entry (ADR 0106). Changes save themselves, so there's no Save: [editor] sends them
 * once they've been left alone, and at once when the panel closes or the TV leaves the app. OK on List opens the lists;
 * left and right change the episodes watched and the score. [onOpen] opens the show's Details, where the panel isn't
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
    var choosingList by remember { mutableStateOf(false) }
    val list = remember { FocusRequester() }
    val score = remember { FocusRequester() }
    var start by remember { mutableStateOf(if (startOnScore) score else list) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { editor.flush() }
    BackHandler {
        if (choosingList) {
            choosingList = false
        } else {
            // Once it has said that saving failed, Back gives the change up.
            if (!failed) editor.flush()
            onClose()
        }
    }
    // The panel is on screen a frame later, and a focus request before that finds nothing.
    LaunchedEffect(choosingList) {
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
            if (choosingList) {
                PanelHeading(stringResource(R.string.library_edit_list), eyebrow = title)
                ListStatuses.forEach { status ->
                    NeoOptionRow(
                        name = statusName(status),
                        ticked = status == draft.status,
                        onClick = {
                            editor.edit(draft.copy(status = status))
                            choosingList = false
                        },
                        modifier =
                            Modifier
                                .then(if (status == draft.status) Modifier.focusRequester(list) else Modifier)
                                .testTag(listStatusTag(status)),
                    )
                }
                return@NeoPanel
            }
            PanelHeading(title, stringResource(if (malConnected) R.string.library_edit_saves_both else R.string.library_edit_saves_anilist))
            NeoOptionRow(
                name = stringResource(R.string.library_edit_list),
                value = statusName(draft.status),
                icon = NeoIcons.Library,
                onClick = {
                    start = list
                    choosingList = true
                },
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
            PanelDivider()
            onOpen?.let { open ->
                NeoOptionRow(
                    name = stringResource(R.string.library_edit_open),
                    icon = NeoIcons.Info,
                    onClick = {
                        editor.flush()
                        open()
                    },
                    modifier = Modifier.testTag(EDIT_OPEN_TAG),
                )
            }
            NeoOptionRow(
                name = stringResource(R.string.library_edit_remove),
                icon = NeoIcons.Remove,
                onClick = { editor.remove(onRemoved) },
                modifier = Modifier.testTag(EDIT_REMOVE_TAG),
            )
        }
    }
}

/** A row whose value left and right change by one, with arrows round it while it has focus. */
@Composable
private fun Stepper(
    name: String,
    value: String,
    icon: ImageVector,
    onStep: (Int) -> Unit,
    modifier: Modifier = Modifier,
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
            Modifier.heightIn(min = StepperHeight).padding(horizontal = StepperPadding),
            horizontalArrangement = Arrangement.spacedBy(StepperPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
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

// As tall and as far in as the option rows beside it.
private val StepperHeight = 42.dp
private val StepperPadding = 14.dp
