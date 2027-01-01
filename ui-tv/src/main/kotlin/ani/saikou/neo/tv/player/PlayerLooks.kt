package ani.saikou.neo.tv.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import ani.saikou.neo.shared.settings.AudioDefault
import ani.saikou.neo.shared.settings.BuiltInLook
import ani.saikou.neo.shared.settings.LookId
import ani.saikou.neo.shared.settings.Placement
import ani.saikou.neo.shared.settings.PlayerSubtitles
import ani.saikou.neo.shared.settings.SubtitleLanguage
import ani.saikou.neo.shared.settings.SubtitlePosition
import ani.saikou.neo.shared.settings.SubtitleSettings
import ani.saikou.neo.shared.settings.drawingFor
import ani.saikou.neo.shared.settings.toPaint
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.NeoOptionRow
import ani.saikou.neo.tv.ui.PanelHeading
import ani.saikou.neo.tv.ui.focusLift

internal const val PLAYER_PANEL_LOOK_TAG = "player-panel-look"
internal const val PLAYER_LOOK_SIZE_TAG = "player-look-size"
internal const val PLAYER_LOOK_POSITION_TAG = "player-look-position"
internal const val PLAYER_LOOK_MINE_TAG = "player-look-mine"

internal fun lookTileTag(id: LookId) = "player-look-$id"

/** What the subtitle looks tell their ViewModel. */
internal data class LookActions(
    val preview: (LookId?) -> Unit = {},
    val keep: () -> Unit = {},
    val changeSize: (by: Int) -> Unit = {},
    val changePosition: (by: Int) -> Unit = {},
    val useMyLook: (Boolean) -> Unit = {},
)

/** The subtitles for the player: how they're set now, and what changes them. With the languages set in Settings. */
internal data class Looks(
    val subtitles: PlayerSubtitles = SubtitleSettings().let { PlayerSubtitles(it, it.pickFor(0), null, false, false, it.drawingFor(0)) },
    val actions: LookActions = LookActions(),
    val audioLanguage: AudioDefault = AudioDefault.SERVER,
    val subtitleLanguage: SubtitleLanguage = SubtitleLanguage.SERVER,
)

// From the design.
private val RowRadius = 12.dp
private val TileRadius = 12.dp
private val Swatch = 48.dp
private val SwatchStyled = 40.dp
private val NameHeight = 26.dp
private val TileRing = 3.dp
private val SwatchColors = listOf(Color(0xFF1C2C3A), Color(0xFF5F4BB6), Color(0xFF9C6ADE))
private val NoteInk = Color(0xFFFFE3B0)
private const val TILE_SCALE = 1.06f
private const val TILE_GREYED = 0.35f
private const val NOTE_FILL = 0.14f

// "Aa" in each tile: text 22 px tall in a 48 px swatch, centred.
private const val SWATCH_TEXT = 0.46f
private const val SWATCH_GAP = 0.2f

@Composable
internal fun lookName(id: LookId): String =
    when (id) {
        is LookId.Mine -> {
            stringResource(R.string.subtitle_look_mine, id.number)
        }

        is LookId.BuiltIn -> {
            stringResource(
                when (id.look) {
                    BuiltInLook.CLASSIC -> R.string.subtitle_look_classic
                    BuiltInLook.SOFT_SHADOW -> R.string.subtitle_look_soft_shadow
                    BuiltInLook.BOXED -> R.string.subtitle_look_boxed
                    BuiltInLook.YELLOW -> R.string.subtitle_look_yellow
                    BuiltInLook.HIGH_CONTRAST -> R.string.subtitle_look_high_contrast
                    BuiltInLook.MATCH_TV -> R.string.subtitle_look_match_tv
                },
            )
        }
    }

/**
 * The subtitle looks, in place of the tracks. The look with focus shows on the video, OK keeps it, and Left and Right
 * change the size and the position. Focus starts on the look in use, or on Size when the track keeps its own look.
 */
@Composable
internal fun ColumnScope.LookPage(looks: Looks) {
    val subtitles = looks.subtitles
    val actions = looks.actions
    val preview by rememberUpdatedState(actions.preview)
    // However the page closes, the video goes back to the saved look.
    DisposableEffect(Unit) { onDispose { preview(null) } }
    val greyed = subtitles.keepsItsLook
    val start = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        // The list lays its rows out a frame after it's composed.
        withFrameNanos {}
        start.requestFocus()
    }
    PanelHeading(stringResource(R.string.player_look), stringResource(R.string.player_look_about))
    val all = subtitles.settings.looks
    val inUse = subtitles.pick.look
    PanelList(state = rememberLazyListState(if (greyed) 0 else (all.indexOf(inUse) - 2).coerceAtLeast(0))) {
        if (greyed) {
            item(key = "styled") { StyledNote() }
        } else {
            items(all, key = { lookTileTag(it) }) { id ->
                NeoOptionRow(
                    name = lookName(id),
                    onClick = actions.keep,
                    ticked = id == inUse,
                    modifier =
                        (if (id == inUse) Modifier.focusRequester(start) else Modifier)
                            .onFocusChanged { if (it.isFocused) actions.preview(id) }
                            .testTag(lookTileTag(id)),
                )
            }
        }
        item(key = "size") {
            StepRow(
                name = stringResource(R.string.player_look_size),
                value = stringResource(R.string.player_look_percent, subtitles.pick.size.percent),
                onStep = { actions.changeSize(if (it) 1 else -1) },
                onClick = {},
                modifier =
                    (if (greyed) Modifier.focusRequester(start) else Modifier)
                        .onFocusChanged { if (it.isFocused) actions.preview(null) }
                        .testTag(PLAYER_LOOK_SIZE_TAG),
            )
        }
        if (!greyed) {
            item(key = "position") {
                StepRow(
                    name = stringResource(R.string.player_look_position),
                    value = positionName(subtitles.pick.position),
                    onStep = { actions.changePosition(if (it) 1 else -1) },
                    onClick = {},
                    modifier =
                        Modifier
                            .onFocusChanged { if (it.isFocused) actions.preview(null) }
                            .testTag(PLAYER_LOOK_POSITION_TAG),
                )
            }
        }
        if (subtitles.styledTrack) {
            item(key = "mine") {
                val on = subtitles.myLookOnTrack
                NeoOptionRow(
                    name = stringResource(R.string.player_look_mine),
                    help = stringResource(R.string.player_look_mine_help),
                    value = stringResource(if (on) R.string.player_look_on else R.string.player_panel_off),
                    onClick = { actions.useMyLook(!on) },
                    modifier =
                        Modifier
                            .onFocusChanged { if (it.isFocused) actions.preview(null) }
                            .semantics {
                                role = Role.Switch
                                toggleableState = ToggleableState(on)
                            }.testTag(PLAYER_LOOK_MINE_TAG),
                )
            }
        }
    }
}

@Composable
internal fun positionName(position: SubtitlePosition) =
    stringResource(
        when (position) {
            SubtitlePosition.BOTTOM -> R.string.player_look_bottom
            SubtitlePosition.RAISED -> R.string.player_look_raised
            SubtitlePosition.TOP -> R.string.player_look_top
        },
    )

@Composable
private fun StyledNote() {
    val colors = NeoTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.warning.copy(alpha = NOTE_FILL), RoundedCornerShape(RowRadius))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(NeoIcons.Info, contentDescription = null, tint = colors.warning, modifier = Modifier.size(18.dp))
        Text(
            stringResource(R.string.player_look_styled),
            style = NeoTheme.typography.caption.copy(fontSize = 14.sp, lineHeight = 19.sp),
            color = NoteInk,
        )
    }
}

/**
 * A look's name over "Aa" drawn in it, by the same view that draws the subtitles, ticked when it's [inUse]. Greyed, it
 * can't be focused. The swatch is [swatch] tall, or [SwatchStyled] when greyed, and the name [nameHeight].
 */
@Composable
internal fun LookTile(
    id: LookId,
    settings: SubtitleSettings,
    inUse: Boolean,
    greyed: Boolean,
    modifier: Modifier,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    swatch: Dp = Swatch,
    nameHeight: Dp = NameHeight,
) {
    val colors = NeoTheme.colors
    val paint = settings.style(id)?.toPaint() ?: return
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val shape = RoundedCornerShape(TileRadius)
    Surface(
        onClick = onClick,
        enabled = !greyed,
        modifier =
            modifier
                .focusProperties { canFocus = !greyed }
                .onFocusChanged { if (it.isFocused) onFocused() }
                .alpha(if (greyed) TILE_GREYED else 1f)
                .testTag(lookTileTag(id))
                .semantics {
                    role = Role.RadioButton
                    selected = inUse
                },
        shape = ClickableSurfaceDefaults.shape(shape),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = colors.surface,
                contentColor = colors.paper,
                focusedContainerColor = colors.focus,
                focusedContentColor = colors.onFocus,
                pressedContainerColor = colors.focus,
                pressedContentColor = colors.onFocus,
                disabledContainerColor = colors.surface,
                disabledContentColor = colors.paper,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = TILE_SCALE),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(TileRing, colors.focus), shape = shape)),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = focusLift()),
        interactionSource = interactions,
    ) {
        Column {
            Box(Modifier.fillMaxWidth().height(if (greyed) SwatchStyled else swatch).background(Brush.linearGradient(SwatchColors))) {
                AndroidView(
                    factory = { LookSubtitles(it) },
                    update = {
                        it.look(paint, SWATCH_TEXT, Placement(fromTop = false, fraction = SWATCH_GAP))
                        it.show(listOf("Aa"))
                    },
                    modifier = Modifier.matchParentSize(),
                )
            }
            Row(
                Modifier.fillMaxWidth().height(nameHeight).padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    lookName(id),
                    style = NeoTheme.typography.label.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (inUse) {
                    Icon(
                        NeoIcons.Tick,
                        contentDescription = stringResource(R.string.player_look_in_use),
                        tint = if (focused) colors.onFocus else colors.accentText,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}
