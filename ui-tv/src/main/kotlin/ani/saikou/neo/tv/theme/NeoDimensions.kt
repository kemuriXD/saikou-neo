package ani.saikou.neo.tv.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Spacing, corners, focus and motion from the design's Foundations and Direction and motion pages (ADR 0099). */
@Immutable
data class NeoDimensions(
    val space1: Dp = 4.dp,
    val space2: Dp = 8.dp,
    val space3: Dp = 12.dp,
    val space4: Dp = 16.dp,
    val space5: Dp = 20.dp,
    val space6: Dp = 24.dp,
    val space8: Dp = 32.dp,
    val space12: Dp = 48.dp,
    // The TV safe area: 5% of a 960 × 540 dp screen. Only artwork and scrolling rows run past it.
    val safeX: Dp = 48.dp,
    val safeY: Dp = 27.dp,
    /** Where a screen's content starts beside the sidebar. */
    val contentStart: Dp = 112.dp,
    // Android TV's 12-column grid. Rows, headings and the focus keyline start at the grid margin.
    val gridMargin: Dp = 58.dp,
    val gridColumn: Dp = 52.dp,
    val gridGutter: Dp = 20.dp,
    // Wide cards are 16:9, posters 2:3.
    // The design draws wide cards 208 × 117. Home fits three whole rows of these, so they grow when its layout changes.
    val cardWideWidth: Dp = 196.dp,
    val cardWideHeight: Dp = 110.dp,
    val cardPosterWidth: Dp = 126.dp,
    val cardPosterHeight: Dp = 189.dp,
    /** A picture inside a row. */
    val radiusSm: Dp = 8.dp,
    val radiusMd: Dp = 12.dp,
    /** A card, a poster and a row in a panel. */
    val radiusCard: Dp = 14.dp,
    /** A settings group and its rows, and an icon's tile. */
    val radiusLg: Dp = 16.dp,
    val radiusXl: Dp = 20.dp,
    /** A side panel and a dialog. */
    val radiusPanel: Dp = 28.dp,
    val focusScale: Float = 1.06f,
    val focusRing: Dp = 3.dp,
    val glowFocus: Dp = 24.dp,
    val durationFocusMillis: Int = 150,
    val durationIndicatorMillis: Int = 200,
    val durationBackdropMillis: Int = 400,
    val durationPanelMillis: Int = 250,
    val durationPanelOutMillis: Int = 160,
    val durationDialogMillis: Int = 200,
    val easeStandard: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f),
    /** For anything leaving the screen. */
    val easeExit: Easing = CubicBezierEasing(0.3f, 0f, 1f, 1f),
)
