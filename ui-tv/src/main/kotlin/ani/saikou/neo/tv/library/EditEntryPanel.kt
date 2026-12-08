package ani.saikou.neo.tv.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import ani.saikou.neo.shared.catalogue.preferred
import ani.saikou.neo.shared.library.EditDraft
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.keepsArrowsIn
import ani.saikou.neo.tv.ui.statusName

internal const val EDIT_PANEL_TAG = "library-edit-panel"
internal const val EDIT_SAVE_TAG = "library-edit-save"
internal const val EDIT_REMOVE_TAG = "library-edit-remove"
internal const val EDIT_STATUS_TAG = "library-edit-status"
internal const val EDIT_SCORE_TAG = "library-edit-score"
internal const val EDIT_PROGRESS_TAG = "library-edit-progress"

private val PanelWidth = 360.dp
private val FieldShape = RoundedCornerShape(12.dp)
private const val SCRIM_ALPHA = 0.72f
private const val DIMMED = 0.4f

/**
 * The side panel for changing a show's status, score and progress (ADR 0086). Left and right change the focused value, OK
 * on Status moves to the next one, and Save sends what changed. Remove takes the show off your list. Back closes it without
 * sending anything. [saving] holds the buttons while AniList answers, and [failed] says the last try didn't go through.
 */
@Composable
internal fun EditEntryPanel(
    draft: EditDraft,
    onDraft: (EditDraft) -> Unit,
    malConnected: Boolean,
    saving: Boolean,
    failed: Boolean,
    onSave: () -> Unit,
    onRemove: () -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val colors = NeoTheme.colors
    val save = remember { FocusRequester() }
    val status = remember { FocusRequester() }
    // Status is the first thing to change. The panel is on screen a frame later, and a focus request before that finds nothing.
    LaunchedEffect(Unit) {
        withFrameNanos { }
        val _ = runCatching { status.requestFocus() }
    }
    Box(Modifier.fillMaxSize().background(colors.scrimPlayer.copy(alpha = SCRIM_ALPHA)).testTag(EDIT_PANEL_TAG)) {
        Column(
            Modifier
                .align(Alignment.CenterEnd)
                .width(PanelWidth)
                .fillMaxHeight()
                .background(colors.surface)
                .padding(start = 24.dp, end = 24.dp, top = 27.dp, bottom = 24.dp)
                .keepsArrowsIn(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    draft.show.title
                        .preferred()
                        .orEmpty()
                        .uppercase(),
                    style = NeoTheme.typography.overline.copy(fontSize = 12.sp, lineHeight = 16.sp),
                    color = colors.pink,
                    maxLines = 1,
                )
                Text(stringResource(R.string.library_edit_title), style = NeoTheme.typography.titleLarge, color = colors.paper)
                Text(
                    stringResource(if (malConnected) R.string.library_edit_saves_both else R.string.library_edit_saves_anilist),
                    style = NeoTheme.typography.caption.copy(fontSize = 13.sp, lineHeight = 18.sp),
                    color = colors.textMuted,
                )
            }
            Field(
                label = stringResource(R.string.library_edit_status),
                value = statusName(draft.status),
                onStep = { onDraft(draft.statusMoved(it)) },
                onPress = { onDraft(draft.statusMoved(1)) },
                modifier = Modifier.focusRequester(status).testTag(EDIT_STATUS_TAG),
            )
            Field(
                label = stringResource(R.string.library_edit_score),
                value = scoreText(draft),
                onStep = { onDraft(draft.scoreMoved(it)) },
                onPress = {},
                modifier = Modifier.testTag(EDIT_SCORE_TAG),
            )
            Field(
                label = stringResource(R.string.library_edit_progress),
                value = progressText(draft),
                onStep = { onDraft(draft.progressMoved(it)) },
                onPress = {},
                // Straight down is Remove, which is closer to the middle; Save is the one to land on.
                modifier = Modifier.focusProperties { down = save }.testTag(EDIT_PROGRESS_TAG),
            )
            Text(
                stringResource(R.string.library_edit_hint),
                style = NeoTheme.typography.caption.copy(fontSize = 12.sp, lineHeight = 16.sp),
                color = colors.textFaint,
            )
            SavesTo(draft, malConnected)
            if (failed) {
                Text(
                    stringResource(R.string.library_edit_failed),
                    style = NeoTheme.typography.caption.copy(fontSize = 13.sp, lineHeight = 18.sp),
                    color = colors.warning,
                )
            }
            Box(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NeoButton(
                    stringResource(R.string.library_edit_save),
                    onClick = { if (!saving) onSave() },
                    modifier = Modifier.width(120.dp).focusRequester(save).testTag(EDIT_SAVE_TAG),
                )
                NeoButton(
                    stringResource(R.string.library_edit_remove),
                    onClick = { if (!saving) onRemove() },
                    modifier = Modifier.width(120.dp).testTag(EDIT_REMOVE_TAG),
                )
            }
        }
    }
}

/** A row with its value on the right: left and right call [onStep] with -1 or 1, and OK calls [onPress]. */
@Composable
private fun Field(
    label: String,
    value: String,
    onStep: (Int) -> Unit,
    onPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NeoTheme.colors
    Surface(
        onClick = onPress,
        modifier =
            modifier
                .fillMaxWidth()
                .height(52.dp)
                .onPreviewKeyEvent {
                    val by =
                        when (it.key) {
                            Key.DirectionLeft -> -1
                            Key.DirectionRight -> 1
                            else -> return@onPreviewKeyEvent false
                        }
                    if (it.type == KeyEventType.KeyDown) onStep(by)
                    true
                },
        shape = ClickableSurfaceDefaults.shape(FieldShape),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = colors.fillTonal,
                contentColor = colors.textMuted,
                focusedContainerColor = colors.focus,
                focusedContentColor = colors.onFocus,
                pressedContainerColor = colors.focus,
                pressedContentColor = colors.onFocus,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow(colors.paper.copy(alpha = 0.28f), 9.dp)),
    ) {
        val focused = LocalContentColor.current == colors.onFocus
        Row(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = NeoTheme.typography.label.copy(fontSize = 14.sp), maxLines = 1)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("‹", style = Chevron)
                Text(
                    value,
                    style = NeoTheme.typography.body.copy(fontWeight = FontWeight.Bold),
                    color = if (focused) colors.onFocus else colors.paper,
                    maxLines = 1,
                )
                Text("›", style = Chevron)
            }
        }
    }
}

/** The services the change goes to. MyAnimeList is dimmed, and says why, when only the score changed (ADR 0087). */
@Composable
private fun SavesTo(
    draft: EditDraft,
    malConnected: Boolean,
) {
    val colors = NeoTheme.colors
    val scoreOnly = draft.scoreChanged && !draft.reachesMyAnimeList
    Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.library_edit_saves_to),
                style = NeoTheme.typography.caption.copy(fontSize = 12.sp, lineHeight = 16.sp),
                color = colors.textMuted,
            )
            ServiceChip(stringResource(R.string.library_edit_anilist), Modifier)
            if (malConnected) {
                ServiceChip(stringResource(R.string.library_edit_myanimelist), if (scoreOnly) Modifier.alpha(DIMMED) else Modifier)
            }
        }
        if (malConnected && scoreOnly) {
            Text(
                stringResource(R.string.library_edit_no_score_on_mal),
                style = NeoTheme.typography.caption.copy(fontSize = 12.sp, lineHeight = 16.sp),
                color = colors.textFaint,
            )
        }
    }
}

@Composable
private fun ServiceChip(
    name: String,
    modifier: Modifier,
) {
    val colors = NeoTheme.colors
    Text(
        name,
        style = NeoTheme.typography.label.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
        color = colors.paper,
        modifier = modifier.border(1.5.dp, colors.outline, CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

private val Chevron
    @Composable get() = NeoTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 24.sp)

@Composable
private fun scoreText(draft: EditDraft): String {
    val shown = draft.scoreFormat.show(draft.score) ?: return stringResource(R.string.library_edit_no_score)
    val max = draft.scoreFormat.show(draft.scoreFormat.max).orEmpty()
    return stringResource(R.string.library_edit_score_of, shown, max)
}

@Composable
private fun progressText(draft: EditDraft): String {
    val total = draft.show.episodes
    return if (total != null) {
        pluralStringResource(R.plurals.library_edit_progress_of, total, draft.progress, total)
    } else {
        pluralStringResource(R.plurals.library_edit_progress, draft.progress, draft.progress)
    }
}
