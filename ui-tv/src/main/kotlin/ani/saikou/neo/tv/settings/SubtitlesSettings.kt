package ani.saikou.neo.tv.settings

import android.view.accessibility.CaptioningManager
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import ani.saikou.neo.shared.settings.BandColour
import ani.saikou.neo.shared.settings.BoxColour
import ani.saikou.neo.shared.settings.BuiltInLook
import ani.saikou.neo.shared.settings.Edge
import ani.saikou.neo.shared.settings.EdgeColour
import ani.saikou.neo.shared.settings.EdgeThickness
import ani.saikou.neo.shared.settings.LookId
import ani.saikou.neo.shared.settings.LookPart
import ani.saikou.neo.shared.settings.LookStyle
import ani.saikou.neo.shared.settings.StyledSubtitles
import ani.saikou.neo.shared.settings.SubtitleDrawing
import ani.saikou.neo.shared.settings.SubtitleFont
import ani.saikou.neo.shared.settings.SubtitleOption
import ani.saikou.neo.shared.settings.SubtitleSettings
import ani.saikou.neo.shared.settings.TextColour
import ani.saikou.neo.shared.settings.WhileWatching
import ani.saikou.neo.shared.settings.canChange
import ani.saikou.neo.shared.settings.drawing
import ani.saikou.neo.shared.settings.drawingFor
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.player.LookSubtitles
import ani.saikou.neo.tv.player.LookTile
import ani.saikou.neo.tv.player.lookLike
import ani.saikou.neo.tv.player.lookName
import ani.saikou.neo.tv.player.positionName
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.NeoPanel
import ani.saikou.neo.tv.ui.NeoRow
import ani.saikou.neo.tv.ui.PanelHeading
import ani.saikou.neo.tv.ui.focusLift
import ani.saikou.neo.tv.ui.staysInView

internal const val SUBTITLES_ENTRY_TAG = "settings-subtitles"
internal const val SUBS_NEW_LOOK_TAG = "subs-new-look"
internal const val SUBS_HEAD_TAG = "subs-head-action"

internal fun subsRowTag(row: SubsRow) = "subs-${row.name.lowercase()}"

internal fun lookPartTag(part: LookPart) = "subs-part-${part.name.lowercase()}"

internal fun subsShowTag(id: Int) = "subs-show-$id"

/** What Settings > Subtitles tells its ViewModel. [addLook] returns the look it added, or null with three already. */
class SubtitleActions(
    val step: (SubtitleOption, by: Int) -> Unit = { _, _ -> },
    val use: (LookId) -> Unit = {},
    val addLook: () -> LookId? = { null },
    val edit: (LookId, LookPart, by: Int) -> Unit = { _, _, _ -> },
    val reset: (BuiltInLook) -> Unit = {},
    val delete: (number: Int) -> Unit = {},
    val clearShow: (showId: Int) -> Unit = {},
    val resetAll: () -> Unit = {},
)

/** The rows of the main page, top to bottom, with the option each one steps. */
internal enum class SubsRow(
    val option: SubtitleOption? = null,
) {
    LOOK,
    SIZE(SubtitleOption.SIZE),
    START_FROM_TV(SubtitleOption.START_FROM_TV),
    POSITION(SubtitleOption.POSITION),
    FINE_TUNE(SubtitleOption.FINE_TUNE),
    STYLED(SubtitleOption.STYLED),
    MY_SIZE(SubtitleOption.MY_SIZE_ON_STYLED),
    WHILE_WATCHING(SubtitleOption.WHILE_WATCHING),
    SHOWS,
    HDR(SubtitleOption.HDR),
    RESET,
}

private sealed interface Page {
    data class Main(
        val focus: SubsRow,
    ) : Page

    /** The tiles, with focus on [focus]. */
    data class Looks(
        val focus: LookId,
    ) : Page

    data class Editor(
        val look: LookId,
    ) : Page

    data object Shows : Page
}

/** What a side panel asks before it's done. */
private sealed interface Ask {
    data class ResetLook(
        val look: BuiltInLook,
    ) : Ask

    data class DeleteLook(
        val number: Int,
    ) : Ask

    data object ResetAll : Ask
}

/** What the preview draws: the look in use, another look, or a show's own look. */
private sealed interface Preview {
    data class Look(
        val look: LookId?,
    ) : Preview

    data class Show(
        val showId: Int,
    ) : Preview
}

// From the design: the list is a panel on the right, over the preview, which fills the rest of the screen.
private val PreviewWidth = 573.dp
private val RowHeight = 42.dp
private val RowPadding = 14.dp
private val RowPaddingY = 10.dp
private val RowGap = 6.dp
private val TileRadius = 12.dp
private val TileHeight = 84.dp
private val TileSwatch = 56.dp
private val TileName = 28.dp
private val TileGap = 8.dp
private val Swatch = 18.dp
private const val GREYED = 0.45f
private const val LOOKS_A_ROW = 3
private val PreviewSky = listOf(Color(0xFF1C2C3A), Color(0xFF3B2A55), Color(0xFF6A2E4E))
private val PreviewGlow = Color(0xD9FFD68C)
private const val GLOW_X = 0.3f
private const val GLOW_Y = 0.92f
private const val GLOW_RADIUS = 0.4f

/**
 * Settings > Subtitles: the options in a panel over a preview that fills the screen, the looks, the look editor and the
 * shows with their own look. Back goes up a page, and from the first page calls [onClose].
 */
@Composable
internal fun SubtitlesPage(
    settings: SubtitleSettings,
    actions: SubtitleActions,
    onClose: () -> Unit,
) {
    val colors = NeoTheme.colors
    var page by remember { mutableStateOf<Page>(Page.Main(SubsRow.LOOK)) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    var preview by remember { mutableStateOf<Preview>(Preview.Look(null)) }
    // Where focus goes back to when a question is answered No.
    val asker = remember { FocusRequester() }
    var answered by remember { mutableStateOf(false) }
    LaunchedEffect(answered) {
        if (answered) {
            val _ = runCatching { asker.requestFocus() }
        }
        answered = false
    }
    // A deleted look's editor goes back to the looks, and an empty list of shows back to the first page.
    LaunchedEffect(settings.myLooks.keys) {
        val editing = (page as? Page.Editor)?.look
        if (editing != null && settings.style(editing) == null) page = Page.Looks(settings.look)
    }
    LaunchedEffect(settings.shows.isEmpty()) {
        if (page == Page.Shows && settings.shows.isEmpty()) page = Page.Main(SubsRow.WHILE_WATCHING)
    }
    BackHandler(enabled = ask == null) {
        when (val now = page) {
            is Page.Main -> onClose()
            is Page.Looks -> page = Page.Main(SubsRow.LOOK)
            is Page.Editor -> page = Page.Looks(now.look)
            Page.Shows -> page = Page.Main(SubsRow.SHOWS)
        }
    }
    val askFrom = { question: Ask ->
        ask = question
    }
    Box(Modifier.fillMaxSize().background(colors.bgBase)) {
        val now = page
        PreviewPane(
            when (val shown = preview) {
                is Preview.Look -> settings.drawing(shown.look)
                is Preview.Show -> settings.drawingFor(shown.showId)
            },
        )
        val (crumb, title) =
            when (now) {
                is Page.Main -> stringResource(R.string.subs_crumb) to stringResource(R.string.settings_subtitles)
                is Page.Looks -> stringResource(R.string.subs_crumb_subtitles) to stringResource(R.string.subs_look)
                is Page.Editor -> stringResource(R.string.subs_crumb_look) to lookName(now.look)
                Page.Shows -> stringResource(R.string.subs_crumb_subtitles) to stringResource(R.string.subs_shows)
            }
        NeoPanel(Modifier.fillMaxHeight()) {
            PanelHeading(title, stringResource(R.string.subs_straight_away), eyebrow = crumb)
            val pane = Modifier.weight(1f)
            when (now) {
                is Page.Main -> {
                    MainPage(
                        settings,
                        actions,
                        first = now.focus,
                        open = { page = it },
                        onFocus = { preview = Preview.Look(null) },
                        askResetAll = { ask = Ask.ResetAll },
                        asker = asker,
                        modifier = pane,
                    )
                }

                is Page.Looks -> {
                    LooksPage(
                        settings,
                        first = now.focus,
                        onFocus = { look -> preview = Preview.Look(look) },
                        onPick = { look -> if (look == settings.look) page = Page.Editor(look) else actions.use(look) },
                        onNew = { actions.addLook()?.let { page = Page.Editor(it) } },
                        modifier = pane,
                    )
                }

                is Page.Editor -> {
                    val style = settings.style(now.look)
                    if (style != null) {
                        EditorPage(
                            now.look,
                            style,
                            actions,
                            onFocus = { preview = Preview.Look(now.look) },
                            onAsk = { ask = it },
                            asker = asker,
                            modifier = pane,
                        )
                    }
                }

                Page.Shows -> {
                    ShowsPage(
                        settings,
                        onFocus = { id -> preview = Preview.Show(id) },
                        onClear = actions.clearShow,
                        modifier = pane,
                    )
                }
            }
        }
        SlidingPanel(ask) { question, active, _ ->
            val close = { yes: Boolean ->
                ask = null
                if (!yes || question !is Ask.DeleteLook) answered = true
            }
            AskPanel(question, settings, active, onYes = {
                when (question) {
                    is Ask.ResetLook -> actions.reset(question.look)
                    is Ask.DeleteLook -> actions.delete(question.number)
                    Ask.ResetAll -> actions.resetAll()
                }
                close(true)
            }, onNo = { close(false) })
        }
    }
}

/** The first page: every option in four groups, steps with Left and Right, and the pages they open. */
@Composable
private fun MainPage(
    settings: SubtitleSettings,
    actions: SubtitleActions,
    first: SubsRow,
    open: (Page) -> Unit,
    onFocus: () -> Unit,
    askResetAll: () -> Unit,
    asker: FocusRequester,
    modifier: Modifier,
) {
    val rows = remember { SubsRow.entries.associateWith { FocusRequester() } }
    LaunchedEffect(Unit) { val _ = runCatching { rows.getValue(first).requestFocus() } }
    val scroll = rememberScrollState()
    ScrolledList(scroll, stringResource(R.string.subs_more_above), stringResource(R.string.subs_more_below), modifier) {
        @Composable
        fun row(
            row: SubsRow,
            @StringRes name: Int,
            @StringRes about: Int,
            kind: Kind,
            enabled: Boolean = true,
        ) {
            OptionRow(
                stringResource(name),
                subsRowTag(row),
                kind,
                onFocused = onFocus,
                modifier =
                    Modifier
                        .focusRequester(rows.getValue(row))
                        .then(if (row == SubsRow.RESET) Modifier.focusRequester(asker) else Modifier),
                help = stringResource(about),
                enabled = enabled,
                onClick = {
                    when (row) {
                        SubsRow.LOOK -> open(Page.Looks(settings.look))
                        SubsRow.SHOWS -> open(Page.Shows)
                        SubsRow.RESET -> askResetAll()
                        else -> if (kind is Kind.Switch) row.option?.let { actions.step(it, 1) }
                    }
                },
                onStep = if (kind is Kind.Step) row.option?.let { option -> { by: Int -> actions.step(option, by) } } else null,
            )
        }
        Group(R.string.subs_group_look, first = true)
        row(SubsRow.LOOK, R.string.subs_look, R.string.subs_look_about, Kind.Nav(lookName(settings.look)))
        row(
            SubsRow.SIZE,
            R.string.player_look_size,
            R.string.subs_size_about,
            Kind.Step(stringResource(R.string.player_look_percent, settings.size.percent)),
        )
        row(SubsRow.START_FROM_TV, R.string.subs_tv_size, R.string.subs_tv_size_about, Kind.Switch(settings.startFromTvTextSize))
        Group(R.string.subs_group_position)
        row(SubsRow.POSITION, R.string.player_look_position, R.string.subs_position_about, Kind.Step(positionName(settings.position)))
        row(
            SubsRow.FINE_TUNE,
            R.string.subs_fine_tune,
            R.string.subs_fine_tune_about,
            Kind.Step(stringResource(R.string.subs_fine_tune_value, settings.fineTunePercent)),
        )
        Group(R.string.subs_group_styled)
        val keep = settings.styledSubtitles == StyledSubtitles.KEEP_THEIR_LOOK
        val styled = if (keep) R.string.subs_styled_keep else R.string.subs_styled_mine
        row(SubsRow.STYLED, R.string.subs_styled, R.string.subs_styled_about, Kind.Step(stringResource(styled)))
        row(SubsRow.MY_SIZE, R.string.subs_my_size, R.string.subs_my_size_about, Kind.Switch(settings.mySizeOnStyled))
        Group(R.string.subs_group_more)
        val watching = if (settings.changesWhileWatching == WhileWatching.EVERY_SHOW) R.string.subs_every_show else R.string.subs_this_show
        row(SubsRow.WHILE_WATCHING, R.string.subs_while_watching, R.string.subs_while_watching_about, Kind.Step(stringResource(watching)))
        val shows = if (settings.shows.isEmpty()) stringResource(R.string.subs_none) else settings.shows.size.toString()
        row(SubsRow.SHOWS, R.string.subs_shows, R.string.subs_shows_about, Kind.Nav(shows), enabled = settings.shows.isNotEmpty())
        row(
            SubsRow.HDR,
            R.string.subs_hdr,
            R.string.subs_hdr_about,
            Kind.Step(stringResource(R.string.player_look_percent, settings.hdrBrightness.percent)),
        )
        row(SubsRow.RESET, R.string.subs_reset_all, R.string.subs_reset_all_about, Kind.Nav(""))
    }
}

/** Rows in a column that scrolls to the focused one, with a line above or below while there's more that way. */
@Composable
private fun ScrolledList(
    scroll: ScrollState,
    above: String?,
    below: String?,
    modifier: Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val hint = NeoTheme.typography.caption
    Column(modifier, verticalArrangement = Arrangement.spacedBy(RowGap)) {
        if (above != null && scroll.canScrollBackward) Text(above, style = hint, color = NeoTheme.colors.textSecondary)
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(RowGap),
            content = content,
        )
        if (below != null && scroll.canScrollForward) Text(below, style = hint, color = NeoTheme.colors.textSecondary)
    }
}

/** A group's name over its rows. */
@Composable
private fun Group(
    @StringRes name: Int,
    first: Boolean = false,
) = Text(
    stringResource(name),
    style = NeoTheme.typography.captionStrong,
    color = NeoTheme.colors.textSecondary,
    modifier = Modifier.padding(start = RowPadding, top = if (first) 4.dp else 10.dp, bottom = 2.dp),
)

/** What a row shows on its right. */
private sealed interface Kind {
    /** Left and Right step the value. */
    data class Step(
        val value: String,
    ) : Kind

    /** OK opens another page or asks. */
    data class Nav(
        val value: String,
        val opens: Boolean = true,
    ) : Kind

    /** OK flips it. */
    data class Switch(
        val on: Boolean,
    ) : Kind

    /** Left and Right step through colours. */
    data class Swatches(
        val value: String,
        val colours: List<Pair<String, Color>>,
        val chosen: Int,
    ) : Kind

    /** Left and Right step through named choices. */
    data class Chips(
        val labels: List<String>,
        val chosen: Int,
    ) : Kind
}

private val Kind.steps get() = this is Kind.Step || this is Kind.Swatches || this is Kind.Chips

/**
 * A row: its name on the left and its value on the right. With focus it opens out to show its [help], and every choice
 * when they can all be in view. Greyed out, it can't be focused.
 */
@Composable
private fun OptionRow(
    name: String,
    tag: String,
    kind: Kind,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
    help: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    onClick: () -> Unit = {},
    onStep: ((Int) -> Unit)? = null,
) {
    val colors = NeoTheme.colors
    NeoRow(
        onClick = { if (enabled) onClick() },
        modifier =
            modifier
                .testTag(tag)
                .staysInView()
                .focusProperties { canFocus = enabled }
                .onFocusChanged { if (it.isFocused) onFocused() }
                .onKeyEvent { event ->
                    val by =
                        when (event.key) {
                            Key.DirectionLeft -> -1
                            Key.DirectionRight -> 1
                            else -> return@onKeyEvent false
                        }
                    if (onStep == null) return@onKeyEvent false
                    if (event.type == KeyEventType.KeyDown) onStep(by)
                    true
                }.semantics {
                    if (!enabled) disabled()
                    when (kind) {
                        is Kind.Switch -> {
                            role = Role.Switch
                            toggleableState = ToggleableState(kind.on)
                        }

                        is Kind.Step -> {
                            stateDescription = kind.value
                        }

                        is Kind.Swatches -> {
                            stateDescription = kind.value
                        }

                        is Kind.Chips -> {
                            stateDescription = kind.labels[kind.chosen]
                        }

                        // Its value is in its text.
                        is Kind.Nav -> {}
                    }
                },
    ) { focused ->
        Column(
            Modifier
                .heightIn(min = RowHeight)
                .alpha(if (enabled) 1f else GREYED)
                .padding(horizontal = RowPadding, vertical = RowPaddingY),
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(RowPadding), verticalAlignment = Alignment.CenterVertically) {
                icon?.let { Icon(it, contentDescription = null, modifier = Modifier.size(20.dp)) }
                Text(
                    name,
                    style = NeoTheme.typography.label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                RowValue(kind, focused)
            }
            if (focused) {
                help?.let { Text(it, style = NeoTheme.typography.caption, color = colors.focusTextMuted) }
                if (kind is Kind.Swatches) Swatches(kind)
                if (kind is Kind.Chips) Chips(kind)
            }
        }
    }
}

@Composable
private fun RowValue(
    kind: Kind,
    focused: Boolean,
) {
    val colors = NeoTheme.colors
    val tint = if (focused) colors.focusTextMuted else colors.textSecondary
    val text =
        when (kind) {
            is Kind.Step -> kind.value
            is Kind.Nav -> kind.value
            is Kind.Switch -> stringResource(if (kind.on) R.string.subs_on else R.string.subs_off)
            is Kind.Swatches -> kind.value
            is Kind.Chips -> kind.labels[kind.chosen]
        }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        // The arrows say Left and Right change it, so they only show where the remote is.
        val steps = focused && kind.steps
        if (steps) Icon(NeoIcons.Chevron, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp).rotate(180f))
        if (text.isNotEmpty()) Text(text, style = NeoTheme.typography.label, color = tint, maxLines = 1)
        if (steps || (kind is Kind.Nav && kind.opens)) {
            Icon(NeoIcons.Chevron, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
        }
        if (kind is Kind.Switch) SwitchMark(kind.on, focused)
    }
}

/** Every colour, with the chosen one ringed. */
@Composable
private fun Swatches(kind: Kind.Swatches) =
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        val colors = NeoTheme.colors
        kind.colours.forEachIndexed { index, (name, colour) ->
            val chosen = index == kind.chosen
            val label = if (chosen) stringResource(R.string.subs_chosen, name) else name
            Box(
                Modifier
                    .size(Swatch + 6.dp)
                    .then(if (chosen) Modifier.border(2.dp, colors.focusText, CircleShape) else Modifier)
                    .padding(4.dp)
                    .background(colour, CircleShape)
                    .border(1.dp, colors.focusText.copy(alpha = 0.3f), CircleShape)
                    .semantics { contentDescription = label },
            )
        }
    }

/** Every named choice, with the chosen one filled. */
@Composable
private fun Chips(kind: Kind.Chips) =
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        val colors = NeoTheme.colors
        kind.labels.forEachIndexed { index, label ->
            val on = index == kind.chosen
            Text(
                label,
                style = NeoTheme.typography.captionStrong,
                color = if (on) colors.focusFill else colors.focusTextMuted,
                modifier =
                    Modifier
                        .background(if (on) colors.focusText else Color.Transparent, CircleShape)
                        .padding(horizontal = 9.dp, vertical = 3.dp),
            )
        }
    }

/** An on or off switch: a pink track with the knob right when on, an outline with it left when off. */
@Composable
private fun SwitchMark(
    on: Boolean,
    focused: Boolean,
) {
    val colors = NeoTheme.colors
    val off = if (focused) colors.onFocusMuted else colors.textPrimary.copy(alpha = 0.6f)
    Box(
        Modifier
            .width(34.dp)
            .height(20.dp)
            .then(
                if (on) {
                    Modifier.background(if (focused) colors.focusText else colors.accentFill, CircleShape)
                } else {
                    Modifier.border(2.dp, off, CircleShape)
                },
            ),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(
            Modifier.padding(horizontal = 4.dp).size(12.dp).background(
                if (!on) {
                    off
                } else if (focused) {
                    colors.focusFill
                } else {
                    colors.onAccent
                },
                CircleShape,
            ),
        )
    }
}

/** The looks as tiles, three a row, then New look while there's room for one of your own. */
@Composable
private fun LooksPage(
    settings: SubtitleSettings,
    first: LookId,
    onFocus: (LookId?) -> Unit,
    onPick: (LookId) -> Unit,
    onNew: () -> Unit,
    modifier: Modifier,
) {
    val colors = NeoTheme.colors
    val tiles = remember(settings.looks) { settings.looks.associateWith { FocusRequester() } }
    LaunchedEffect(Unit) { val _ = runCatching { tiles[first]?.requestFocus() } }
    val inUseText = stringResource(R.string.subs_tile_in_use)
    val builtInText = stringResource(R.string.subs_tile_built_in)
    val mineText = stringResource(R.string.subs_tile_mine)
    val newText = stringResource(R.string.subs_new_look_about)
    // What the tile with focus is.
    var about by remember { mutableStateOf("") }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val cells: List<LookId?> = settings.looks + if (settings.canAddLook) listOf(null) else emptyList()
        Column(Modifier.padding(4.dp), verticalArrangement = Arrangement.spacedBy(TileGap)) {
            cells.chunked(LOOKS_A_ROW).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(TileGap)) {
                    row.forEach { id ->
                        if (id == null) {
                            NewLookTile(onNew, {
                                onFocus(null)
                                about = newText
                            }, Modifier.weight(1f))
                        } else {
                            val text =
                                when {
                                    id == settings.look -> inUseText
                                    id is LookId.Mine -> mineText
                                    else -> builtInText
                                }
                            LookTile(
                                id,
                                settings,
                                inUse = id == settings.look,
                                greyed = false,
                                Modifier.weight(1f).focusRequester(tiles.getValue(id)),
                                onFocused = {
                                    onFocus(id)
                                    about = text
                                },
                                onClick = { onPick(id) },
                                swatch = TileSwatch,
                                nameHeight = TileName,
                            )
                        }
                    }
                    repeat(LOOKS_A_ROW - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        Column(Modifier.padding(horizontal = RowPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(about, style = NeoTheme.typography.caption, color = colors.textSecondary)
            val keys = NeoTheme.typography.caption
            val pairs = listOf(R.string.subs_key_ok to R.string.subs_key_use, R.string.subs_key_ok_again to R.string.subs_key_edit)
            pairs.forEach { (key, does) ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(key), style = keys.copy(fontWeight = FontWeight.Bold), color = colors.textPrimary)
                    Text(stringResource(does), style = keys, color = colors.textSecondary)
                }
            }
        }
    }
}

/** New look: a dashed outline with a plus, the size of a look's tile. */
@Composable
private fun NewLookTile(
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier,
) {
    val colors = NeoTheme.colors
    Surface(
        onClick = onClick,
        modifier = modifier.testTag(SUBS_NEW_LOOK_TAG).height(TileHeight).onFocusChanged { if (it.isFocused) onFocused() },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(TileRadius)),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = colors.textPrimary,
                focusedContainerColor = colors.focusFill,
                focusedContentColor = colors.focusText,
                pressedContainerColor = colors.focusFill,
                pressedContentColor = colors.focusText,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = focusLift()),
    ) {
        val dash = colors.textPrimary.copy(alpha = 0.45f)
        Column(
            Modifier.fillMaxSize().drawDashedOutline(dash),
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(NeoIcons.Add, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(
                stringResource(R.string.subs_new_look),
                style = NeoTheme.typography.label.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
            )
        }
    }
}

private fun Modifier.drawDashedOutline(color: Color) =
    drawBehind {
        val width = 2.dp.toPx()
        val radius = TileRadius.toPx()
        drawRoundRect(
            color,
            topLeft = Offset(width / 2, width / 2),
            size = Size(size.width - width, size.height - width),
            cornerRadius = CornerRadius(radius),
            style = Stroke(width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))),
        )
    }

/** Every part of [look] in three groups, then Start again for a built-in look or Delete for one of your own. */
@Composable
private fun EditorPage(
    look: LookId,
    style: LookStyle,
    actions: SubtitleActions,
    onFocus: () -> Unit,
    onAsk: (Ask) -> Unit,
    asker: FocusRequester,
    modifier: Modifier,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(look) { val _ = runCatching { first.requestFocus() } }
    val scroll = rememberScrollState()
    ScrolledList(scroll, null, null, modifier) {
        @Composable
        fun part(
            part: LookPart,
            @StringRes name: Int,
            @StringRes about: Int,
            kind: Kind,
        ) {
            val noEdge = stringResource(R.string.subs_no_edge)
            val text = stringResource(about).let { if (part == LookPart.EDGE && style.edge == Edge.NONE) "$it $noEdge" else it }
            val enabled = style.canChange(part)
            OptionRow(
                stringResource(name),
                lookPartTag(part),
                kind,
                onFocused = onFocus,
                modifier = if (part == LookPart.TEXT_COLOUR) Modifier.focusRequester(first) else Modifier,
                help = text,
                enabled = enabled,
                onClick = { if (kind is Kind.Switch) actions.edit(look, part, 1) },
                onStep = if (kind.steps) ({ by: Int -> actions.edit(look, part, by) }) else null,
            )
        }
        Group(R.string.subs_group_text, first = true)
        val textColours = TextColour.entries.map { stringResource(it.label) to Color(0xFF000000 or it.rgb.toLong()) }
        part(
            LookPart.TEXT_COLOUR,
            R.string.subs_colour,
            R.string.subs_colour_about,
            Kind.Swatches(stringResource(style.textColour.label), textColours, style.textColour.ordinal),
        )
        part(
            LookPart.OPACITY,
            R.string.subs_opacity,
            R.string.subs_opacity_about,
            Kind.Step(stringResource(R.string.player_look_percent, style.textOpacity.percent)),
        )
        part(LookPart.FONT, R.string.subs_font, R.string.subs_font_about, Kind.Step(stringResource(style.font.label)))
        part(LookPart.BOLD, R.string.subs_bold, R.string.subs_bold_about, Kind.Switch(style.bold))
        Group(R.string.subs_group_edge)
        part(
            LookPart.EDGE,
            R.string.subs_edge,
            R.string.subs_edge_about,
            Kind.Chips(Edge.entries.map { stringResource(it.label) }, style.edge.ordinal),
        )
        part(
            LookPart.THICKNESS,
            R.string.subs_thickness,
            R.string.subs_thickness_about,
            Kind.Chips(EdgeThickness.entries.map { stringResource(it.label) }, style.edgeThickness.ordinal),
        )
        val edgeColours = EdgeColour.entries.map { stringResource(it.label) to Color(0xFF000000 or it.rgb.toLong()) }
        part(
            LookPart.EDGE_COLOUR,
            R.string.subs_edge_colour,
            R.string.subs_edge_colour_about,
            Kind.Swatches(stringResource(style.edgeColour.label), edgeColours, style.edgeColour.ordinal),
        )
        Group(R.string.subs_group_behind)
        val box = style.box?.let { stringResource(R.string.subs_colour_strength, stringResource(it.colour.label), it.opacity.percent) }
        part(LookPart.BOX, R.string.subs_box, R.string.subs_box_about, Kind.Step(box ?: stringResource(R.string.subs_none)))
        val band = style.band?.let { stringResource(R.string.subs_colour_strength, stringResource(it.colour.label), it.opacity.percent) }
        part(LookPart.BAND, R.string.subs_band, R.string.subs_band_about, Kind.Step(band ?: stringResource(R.string.subs_off)))
        val (action, about, icon) =
            when (look) {
                is LookId.BuiltIn -> Triple(R.string.subs_start_again, R.string.subs_reset_look_about, NeoIcons.Reset)
                is LookId.Mine -> Triple(R.string.subs_delete_look, R.string.subs_delete_look_about, NeoIcons.Remove)
            }
        OptionRow(
            stringResource(action),
            SUBS_HEAD_TAG,
            Kind.Nav("", opens = false),
            onFocused = onFocus,
            modifier = Modifier.focusRequester(asker),
            help = stringResource(about),
            icon = icon,
            onClick = {
                onAsk(
                    when (look) {
                        is LookId.BuiltIn -> Ask.ResetLook(look.look)
                        is LookId.Mine -> Ask.DeleteLook(look.number)
                    },
                )
            },
        )
    }
}

/** One row a show with its own look, named with its look and size. OK clears it. */
@Composable
private fun ShowsPage(
    settings: SubtitleSettings,
    onFocus: (Int) -> Unit,
    onClear: (Int) -> Unit,
    modifier: Modifier,
) {
    var cleared by remember { mutableIntStateOf(0) }
    val shows = settings.shows.entries.sortedBy { it.value.title.lowercase() }
    val rows = remember(settings.shows.keys) { settings.shows.keys.associateWith { FocusRequester() } }
    // At first focus goes to the top show, and after a clear to the one that took its place.
    LaunchedEffect(shows.size) {
        val at = shows.getOrNull(cleared.coerceAtMost(shows.lastIndex)) ?: return@LaunchedEffect
        val _ = runCatching { rows.getValue(at.key).requestFocus() }
    }
    val about = stringResource(R.string.subs_shows_list_about)
    ScrolledList(rememberScrollState(), null, null, modifier) {
        shows.forEachIndexed { index, (id, show) ->
            OptionRow(
                show.title,
                subsShowTag(id),
                Kind.Nav(stringResource(R.string.subs_summary, lookName(show.pick.look), show.pick.size.percent), opens = false),
                onFocused = { onFocus(id) },
                modifier = Modifier.focusRequester(rows.getValue(id)),
                help = about,
                onClick = {
                    cleared = index
                    onClear(id)
                },
            )
        }
    }
}

/** The sample line in the look being set up, as big and where it is on the whole screen, over a picture. */
@Composable
private fun PreviewPane(drawing: SubtitleDrawing) {
    val context = LocalContext.current
    val captioning = remember { context.getSystemService(CaptioningManager::class.java) }
    val sample = stringResource(R.string.player_look_sample)
    val label = stringResource(R.string.subs_preview_label)
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.linearGradient(PreviewSky))
            .drawBehind {
                val glow = Offset(size.width * GLOW_X, size.height * GLOW_Y)
                drawRect(Brush.radialGradient(listOf(PreviewGlow, Color.Transparent), glow, size.width * GLOW_RADIUS))
            }.semantics { contentDescription = label },
    ) {
        // The line sits in the middle of what the panel leaves showing.
        AndroidView(
            factory = { LookSubtitles(it) },
            update = {
                it.lookLike(drawing, captioning, scale = 1f)
                it.show(listOf(sample))
            },
            modifier = Modifier.width(PreviewWidth).fillMaxHeight(),
        )
    }
}

/** Asks before a reset or a delete, with No focused. */
@Composable
private fun BoxScope.AskPanel(
    question: Ask,
    settings: SubtitleSettings,
    active: Boolean,
    onYes: () -> Unit,
    onNo: () -> Unit,
) {
    val title: String
    val detail: String
    val yes: String
    val keep: String
    when (question) {
        is Ask.ResetLook -> {
            title = stringResource(R.string.subs_reset_look_ask, lookName(LookId.BuiltIn(question.look)))
            detail = stringResource(R.string.subs_reset_look_detail)
            yes = stringResource(R.string.subs_reset)
            keep = stringResource(R.string.subs_cancel)
        }

        is Ask.DeleteLook -> {
            title = stringResource(R.string.subs_delete_look_ask, lookName(LookId.Mine(question.number)))
            detail = stringResource(R.string.subs_delete_look_detail)
            yes = stringResource(R.string.subs_delete)
            keep = stringResource(R.string.subs_keep)
        }

        Ask.ResetAll -> {
            title = stringResource(R.string.subs_reset_all_ask)
            detail = stringResource(R.string.subs_reset_all_detail)
            yes = stringResource(R.string.subs_reset)
            keep = stringResource(R.string.subs_cancel)
        }
    }
    val icon = if (question is Ask.DeleteLook) NeoIcons.Remove else NeoIcons.Reset
    ConfirmDialog(
        title = title,
        body = detail,
        stay = keep,
        go = yes,
        active = active,
        onStay = onNo,
        onGo = onYes,
        tag = SETTINGS_PANEL_TAG,
        icon = icon,
        goIcon = icon,
    )
}

@get:StringRes
private val TextColour.label
    get() =
        when (this) {
            TextColour.WHITE -> R.string.subs_white
            TextColour.LIGHT_GREY -> R.string.subs_light_grey
            TextColour.YELLOW -> R.string.subs_yellow
            TextColour.CYAN -> R.string.subs_cyan
            TextColour.GREEN -> R.string.subs_green
            TextColour.PINK -> R.string.subs_pink
            TextColour.RED -> R.string.subs_red
            TextColour.BLACK -> R.string.subs_black
        }

@get:StringRes
private val EdgeColour.label
    get() =
        when (this) {
            EdgeColour.BLACK -> R.string.subs_black
            EdgeColour.DARK_GREY -> R.string.subs_dark_grey
            EdgeColour.WHITE -> R.string.subs_white
        }

@get:StringRes
private val BoxColour.label
    get() =
        when (this) {
            BoxColour.BLACK -> R.string.subs_black
            BoxColour.GREY -> R.string.subs_grey
            BoxColour.WHITE -> R.string.subs_white
        }

@get:StringRes
private val BandColour.label
    get() =
        when (this) {
            BandColour.BLACK -> R.string.subs_black
            BandColour.GREY -> R.string.subs_grey
        }

@get:StringRes
private val SubtitleFont.label
    get() =
        when (this) {
            SubtitleFont.ATKINSON_HYPERLEGIBLE -> R.string.subs_font_atkinson
            SubtitleFont.SANS_SERIF -> R.string.subs_font_sans
            SubtitleFont.SERIF -> R.string.subs_font_serif
            SubtitleFont.MONOSPACE -> R.string.subs_font_mono
            SubtitleFont.CASUAL -> R.string.subs_font_casual
        }

@get:StringRes
private val Edge.label
    get() =
        when (this) {
            Edge.NONE -> R.string.subs_none
            Edge.OUTLINE -> R.string.subs_edge_outline
            Edge.SHADOW -> R.string.subs_edge_shadow
            Edge.RAISED -> R.string.subs_edge_raised
            Edge.SUNKEN -> R.string.subs_edge_sunken
        }

@get:StringRes
private val EdgeThickness.label
    get() =
        when (this) {
            EdgeThickness.THIN -> R.string.subs_thin
            EdgeThickness.MEDIUM -> R.string.subs_medium
            EdgeThickness.THICK -> R.string.subs_thick
        }
