package ani.saikou.neo.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import ani.saikou.neo.shared.account.ListButtonState
import ani.saikou.neo.shared.account.ListStatus
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme

const val LIST_BUTTON_TAG = "list-button"
const val LIST_PANEL_TAG = "list-panel"
const val LIST_REMOVE_TAG = "list-remove"

/** The test tag of [status]'s row in the list panel. */
fun listStatusTag(status: ListStatus): String = "list-${status.name.lowercase()}"

// The order AniList's own list uses.
private val PanelStatuses =
    listOf(ListStatus.WATCHING, ListStatus.PLANNING, ListStatus.COMPLETED, ListStatus.REWATCHING, ListStatus.PAUSED, ListStatus.DROPPED)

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
 * The side panel for picking [show]'s status on your list, with focus on the one it has. [onChange] gets the status
 * picked, or null for Remove, which shows only when the show is on the list. Back calls [onClose].
 */
@Composable
fun YourListPanel(
    show: String,
    state: ListButtonState.Shown,
    onChange: (ListStatus?) -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocus() }
    Box(Modifier.fillMaxSize().testTag(LIST_PANEL_TAG)) {
        PanelDim()
        NeoPanel(Modifier.keepsArrowsIn()) {
            PanelHeading(stringResource(R.string.list_title), stringResource(R.string.list_body), eyebrow = show)
            val focused = state.status ?: PanelStatuses.first()
            PanelStatuses.forEach { status ->
                NeoOptionRow(
                    name = statusName(status),
                    help =
                        state.episodes?.takeIf { status == ListStatus.COMPLETED }?.let {
                            pluralStringResource(
                                R.plurals.list_completed_help,
                                it,
                                it,
                            )
                        },
                    ticked = status == state.status,
                    onClick = { onChange(status) },
                    modifier =
                        Modifier.testTag(listStatusTag(status)).then(
                            if (status ==
                                focused
                            ) {
                                Modifier.focusRequester(first)
                            } else {
                                Modifier
                            },
                        ),
                )
            }
            if (state.status != null) {
                PanelDivider()
                NeoOptionRow(
                    name = stringResource(R.string.list_remove),
                    icon = NeoIcons.Remove,
                    onClick = { onChange(null) },
                    modifier = Modifier.testTag(LIST_REMOVE_TAG),
                )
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
