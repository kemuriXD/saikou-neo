package ani.saikou.neo.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import ani.saikou.neo.shared.account.ListButtonState
import ani.saikou.neo.shared.account.ListStatus
import ani.saikou.neo.shared.library.EditDraft
import ani.saikou.neo.shared.library.EntryEditor
import ani.saikou.neo.shared.settings.Settings
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.library.EditEntryPanel
import ani.saikou.neo.tv.theme.NeoTheme

const val LIST_BUTTON_TAG = "list-button"
const val LIST_PANEL_TAG = "list-panel"
const val LIST_SCORE_TAG = "list-score"
const val LIST_MORE_TAG = "list-more"

/** The test tag of [status]'s row in the list panel. */
fun listStatusTag(status: ListStatus): String = "list-${status.name.lowercase()}"

// From the design.
internal val ListStatuses =
    listOf(ListStatus.WATCHING, ListStatus.PLANNING, ListStatus.COMPLETED, ListStatus.PAUSED, ListStatus.DROPPED, ListStatus.REWATCHING)

/** The show's status on your list with a tick, or Add to list. OK opens the list panel (ADR 0051). */
@Composable
fun ListButton(
    state: ListButtonState.Shown,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconOnly: Boolean = false,
) {
    val status = state.status
    val icon = if (status != null) NeoIcons.Tick else NeoIcons.Add
    val name = status?.let { statusName(it) } ?: stringResource(R.string.home_add_to_list)
    if (iconOnly) {
        NeoIconButton(icon, name, onClick = onClick, modifier = modifier.testTag(LIST_BUTTON_TAG))
        return
    }
    NeoSurface(onClick, CircleShape, NeoTheme.dimensions.focusScale, modifier.height(44.dp).testTag(LIST_BUTTON_TAG)) {
        Row(
            Modifier.fillMaxHeight().padding(start = 16.dp, end = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = name,
                style = NeoTheme.typography.labelLarge,
                maxLines = 1,
            )
        }
    }
}

/**
 * The side panel for a show on your list, with focus on the status it has. [onChange] gets the status picked, or null for
 * Remove, and closes the panel. A show on the list also has its score and More options, which both open the edit panel,
 * with Remove in it. [onSave] gets each change made there, with the panel still open. Back calls [onClose], or comes back
 * here from the edit panel.
 */
@Composable
fun YourListPanel(
    state: ListButtonState.Shown,
    onChange: (ListStatus?) -> Unit,
    onSave: (EditDraft) -> Unit,
    malConnected: Boolean,
    onClose: () -> Unit,
) {
    // The entry while it's being edited, and whether its score was picked.
    var editing by remember { mutableStateOf<EntryEditor?>(null) }
    val scope = rememberCoroutineScope()
    val save by rememberUpdatedState(onSave)
    var onScore by remember { mutableStateOf<Boolean?>(null) }
    editing?.let { editor ->
        EditEntryPanel(
            editor,
            malConnected = malConnected,
            onRemoved = { onChange(null) },
            onClose = { editing = null },
            startOnScore = onScore == true,
        )
        return
    }
    BackHandler(onBack = onClose)
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocus() }
    Box(Modifier.fillMaxSize().testTag(LIST_PANEL_TAG)) {
        PanelDim()
        NeoPanel(Modifier.keepsArrowsIn()) {
            PanelHeading(
                stringResource(R.string.list_title),
                stringResource(if (malConnected) R.string.list_saves_both else R.string.list_saves_anilist),
            )
            // Every row fits on a TV with the usual text size. With larger text the rows scroll.
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(TightPanelGap),
            ) {
                val starts = state.status ?: ListStatuses.first()
                ListStatuses.forEach { status ->
                    NeoOptionRow(
                        name = statusName(status),
                        ticked = status == state.status,
                        onClick = { onChange(status) },
                        modifier =
                            Modifier
                                .testTag(listStatusTag(status))
                                .then(if (status == starts && onScore == null) Modifier.focusRequester(first) else Modifier),
                    )
                }
                val entry = state.entry
                if (entry != null) {
                    fun edit(score: Boolean) {
                        onScore = score
                        // What's picked shows straight away and goes back if AniList refuses it, so nothing fails in the panel.
                        editing =
                            EntryEditor(
                                entry,
                                scope,
                                ::today,
                                save = {
                                    save(it)
                                    true
                                },
                                remove = { true },
                            )
                    }
                    PanelDivider()
                    NeoOptionRow(
                        name = stringResource(R.string.library_edit_score),
                        value = entry.scoreFormat.show(entry.score) ?: stringResource(R.string.library_edit_no_score),
                        icon = NeoIcons.Star,
                        onClick = { edit(score = true) },
                        modifier = Modifier.testTag(LIST_SCORE_TAG).then(if (onScore == true) Modifier.focusRequester(first) else Modifier),
                    )
                    NeoOptionRow(
                        name = stringResource(R.string.list_more),
                        icon = NeoIcons.Settings,
                        onClick = { edit(score = false) },
                        modifier = Modifier.testTag(LIST_MORE_TAG).then(if (onScore == false) Modifier.focusRequester(first) else Modifier),
                    )
                }
            }
        }
    }
}

@Composable
internal fun statusName(status: ListStatus): String =
    stringResource(
        when (status) {
            ListStatus.WATCHING -> R.string.list_watching
            ListStatus.PLANNING -> R.string.list_planning
            ListStatus.COMPLETED -> R.string.list_completed
            ListStatus.REWATCHING -> R.string.list_rewatching
            ListStatus.PAUSED -> R.string.list_paused
            ListStatus.DROPPED -> R.string.list_dropped
        },
    )
