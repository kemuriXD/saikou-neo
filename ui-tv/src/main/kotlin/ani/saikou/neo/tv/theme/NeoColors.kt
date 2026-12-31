package ani.saikou.neo.tv.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import ani.saikou.neo.tv.BuildConfig

private val White = Color(0xFFF7F6F3)
private val Night = Color(0xFF0F0F17)

/**
 * The colour tokens from the design's Foundations (ADR 0099). TV has one dark theme. White fills whatever has focus and
 * nothing else; the accent only marks progress, what's selected and what's new.
 */
@Immutable
data class NeoColors(
    /** The page behind everything. */
    val bgBase: Color = Color(0xFF0A0A10),
    val bgRaised: Color = Color(0xFF14141C),
    /** Behind artwork until it loads. */
    val bgHigh: Color = Color(0xFF1F1F2A),
    val bgPlayer: Color = Color(0xFF040407),
    /** A chip, a card of text and a control that's off. */
    val glassLow: Color = Color.White.copy(alpha = 0.06f),
    /** A button, a value and an icon's tile. */
    val glassMid: Color = Color.White.copy(alpha = 0.11f),
    /** The selected tab or chip, and the track under progress. */
    val glassHigh: Color = Color.White.copy(alpha = 0.18f),
    val lineSoft: Color = Color.White.copy(alpha = 0.1f),
    val lineStrong: Color = Color.White.copy(alpha = 0.24f),
    val textPrimary: Color = White,
    val textSecondary: Color = White.copy(alpha = 0.9f),
    val textTertiary: Color = White.copy(alpha = 0.76f),
    val focusFill: Color = White,
    val focusText: Color = Night,
    val focusTextMuted: Color = Night.copy(alpha = 0.7f),
    /** A box on a focused row, such as a setting's value. */
    val focusSoft: Color = Night.copy(alpha = 0.1f),
    /** The accent as a shape: progress, a tick, a switch. Pink in stable, green in alpha and beta. */
    val accentFill: Color = Accent.current.fill,
    /** The accent as words or an icon, where [accentFill] is too dark to read. */
    val accentText: Color = Accent.current.text,
    val accentSoft: Color = Accent.current.fill.copy(alpha = 0.2f),
    val onAccent: Color = Night,
    val good: Color = Color(0xFF7BD9A0),
    val warning: Color = Color(0xFFFFC46B),
    val error: Color = Color(0xFFFF8080),
    /** A side panel. The Fire TV can't blur what's behind it, so it's nearly solid. */
    val panel: Color = Color(0xFF16161F).copy(alpha = 0.94f),
    val dialog: Color = Color(0xFF16161F).copy(alpha = 0.97f),
    /** A row in a panel, and a group of settings. */
    val row: Color = Color.White.copy(alpha = 0.05f),
    /** Over the screen behind a dialog. */
    val scrim: Color = Color(0xFF050509).copy(alpha = 0.72f),
    /** The shadow under whatever has focus. */
    val lift: Color = Color.Black.copy(alpha = 0.55f),
) {
    // The old design's names, for screens that haven't moved to the new one. Use the tokens above in new code, and drop
    // a name here with its last use.
    val ink get() = bgBase
    val paper get() = textPrimary
    val pink get() = accentFill
    val pinkLight get() = accentText
    val surface get() = bgRaised
    val surfaceScrim get() = bgRaised.copy(alpha = 0.85f)
    val surfaceRaised get() = bgHigh
    val line get() = lineSoft
    val textMuted get() = textSecondary
    val textFaint get() = textTertiary
    val fillTonal get() = glassMid
    val outline get() = lineStrong
    val onFocus get() = focusText
    val onFocusMuted get() = focusTextMuted
    val onFocusTonal get() = focusSoft
    val focus get() = focusFill
    val done get() = good
    val scrimPlayer get() = bgPlayer
}

/** The accent: the Saikou logo's pink in stable, and green in alpha and beta, whose icon is green. */
@Immutable
data class Accent(
    val fill: Color,
    val text: Color,
) {
    companion object {
        val Stable = Accent(fill = Color(0xFFFF0080), text = Color(0xFFFF6BB5))
        val Preview = Accent(fill = Color(0xFF00B45A), text = Color(0xFF5BF0A0))

        /** This build's accent. */
        val current: Accent = if (BuildConfig.FLAVOR == "stable") Stable else Preview
    }
}
