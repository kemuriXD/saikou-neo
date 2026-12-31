package ani.saikou.neo.phone.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import ani.saikou.neo.phone.BuildConfig
import ani.saikou.neo.phone.R

private val White = Color(0xFFF7F6F3)
private val Night = Color(0xFF0F0F17)

/**
 * The colour tokens from the design's Foundations (ADR 0099), named as the TV's are. The phone has one dark theme. White
 * fills the main button; the accent only marks progress, what's selected and what's new.
 */
internal object PhoneColors {
    /** The page behind everything. */
    val bgBase = Color(0xFF0A0A10)
    val bgRaised = Color(0xFF14141C)

    /** Behind artwork until it loads, and a menu. */
    val bgHigh = Color(0xFF1F1F2A)

    /** A card, a group of rows and a chip. */
    val glassLow = Color.White.copy(alpha = 0.06f)

    /** A button, a text field and an icon's tile. */
    val glassMid = Color.White.copy(alpha = 0.11f)

    /** A switch that's off, and the track under progress. */
    val glassHigh = Color.White.copy(alpha = 0.18f)
    val lineSoft = Color.White.copy(alpha = 0.1f)
    val lineStrong = Color.White.copy(alpha = 0.24f)
    val textPrimary = White
    val textSecondary = White.copy(alpha = 0.9f)
    val textTertiary = White.copy(alpha = 0.76f)

    /** The main button, and the words on it. */
    val focusFill = White
    val focusText = Night

    /** The accent as a shape: progress, a tick, a switch. Pink in stable, green in alpha and beta. See [Accent]. */
    val accentFill = Accent.current.fill

    /** The accent as words or an icon, where [accentFill] is too dark to read. */
    val accentText = Accent.current.text
    val accentSoft = Accent.current.fill.copy(alpha = 0.2f)
    val onAccent = Night
    val good = Color(0xFF7BD9A0)
    val warning = Color(0xFFFFC46B)
    val error = Color(0xFFFF8080)

    /** A sheet. It's in a window of its own, which can't blur the screen behind it, so it's solid. */
    val sheet = Color(0xFF21202D)

    /** Over the screen behind a sheet. */
    val scrim = Color(0xFF050509).copy(alpha = 0.72f)

    /** The bottom bar over blurred content, and [barSolid] where the phone can't blur. */
    val bar = Color(0xFF1A1A24).copy(alpha = 0.82f)
    val barSolid = Color(0xFF1A1A24).copy(alpha = 0.97f)

    /** The selected tab on the bar. */
    val barSelected = Color.White.copy(alpha = 0.13f)
}

/** The accent, the same as the TV's: the Saikou logo's pink in stable, and green in alpha and beta, whose icon is green. */
internal data class Accent(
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

/** Spacing, corner and size tokens. A control you press is at least [touch] high. */
internal object PhoneDimensions {
    val space1 = 4.dp
    val space2 = 8.dp
    val space3 = 12.dp
    val space4 = 16.dp
    val space5 = 20.dp
    val space6 = 24.dp
    val space8 = 32.dp
    val space12 = 48.dp
    val radiusSm = 8.dp
    val radiusMd = 12.dp
    val radiusLg = 16.dp
    val radiusXl = 20.dp

    /** A card and a group of rows. */
    val radiusCard = 24.dp

    /** A text field. */
    val radiusField = 18.dp

    /** A sheet, which floats [sheetInset] in from the screen's edges. */
    val radiusSheet = 34.dp
    val sheetInset = 12.dp

    /** A screen's side margin. */
    val gutter = 20.dp
    val button = 50.dp
    val touch = 48.dp
}

// Static font files, since variable font settings need API 26. The TV uses the same files from brand/res.
internal object PhoneFonts {
    val geist =
        FontFamily(
            Font(R.font.geist_regular, FontWeight.Normal),
            Font(R.font.geist_medium, FontWeight.Medium),
            Font(R.font.geist_semibold, FontWeight.SemiBold),
            Font(R.font.geist_bold, FontWeight.Bold),
        )

    /** Codes only. Every character is as wide as the next, and 0 has a mark through it, so it isn't read as O. */
    val geistMono = FontFamily(Font(R.font.geist_mono_medium, FontWeight.Medium))
}

private fun style(
    weight: FontWeight,
    size: Int,
    lineHeight: Int,
    tracking: Float = 0f,
    family: FontFamily = PhoneFonts.geist,
) = TextStyle(fontFamily = family, fontWeight = weight, fontSize = size.sp, lineHeight = lineHeight.sp, letterSpacing = tracking.em)

/** The design's Phone text styles in Material's roles, each with the design's name beside it. */
private val phoneTypography =
    Typography(
        // Display: a tab's title.
        displaySmall = style(FontWeight.Bold, 32, 37, -0.025f),
        // Headline.
        headlineMedium = style(FontWeight.SemiBold, 26, 32, -0.02f),
        // A sheet's title.
        headlineSmall = style(FontWeight.Bold, 23, 28, -0.02f),
        // Title large: an app bar.
        titleLarge = style(FontWeight.SemiBold, 20, 26, -0.01f),
        // Title: a row, and the heading over a group.
        titleMedium = style(FontWeight.SemiBold, 16, 22, -0.003f),
        titleSmall = style(FontWeight.SemiBold, 16, 22, -0.003f),
        // Body large and Body.
        bodyLarge = style(FontWeight.Normal, 16, 24),
        bodyMedium = style(FontWeight.Normal, 15, 21),
        // Caption.
        bodySmall = style(FontWeight.Normal, 13, 18),
        // Label large: a button.
        labelLarge = style(FontWeight.SemiBold, 15, 20),
        // Label: a chip.
        labelMedium = style(FontWeight.Medium, 14, 19),
        // The bottom bar.
        labelSmall = style(FontWeight.Medium, 12, 16),
    )

/** Pairing and report codes, in the same font as the TV's, so a code reads the same on both screens. */
internal object PhoneCodeType {
    /** A character typed into the code boxes. */
    val typed = style(FontWeight.Medium, 24, 32, family = PhoneFonts.geistMono)

    /** The check code to compare with the TV's, and the code shown after sending a report. */
    val code = style(FontWeight.Medium, 36, 44, 0.04f, PhoneFonts.geistMono)
}

/** Material 3 with every colour role bound to our tokens. No dynamic colour. */
private val phoneColorScheme =
    darkColorScheme(
        primary = PhoneColors.focusFill,
        onPrimary = PhoneColors.focusText,
        secondaryContainer = PhoneColors.glassMid,
        onSecondaryContainer = PhoneColors.textPrimary,
        tertiary = PhoneColors.accentFill,
        onTertiary = PhoneColors.onAccent,
        background = PhoneColors.bgBase,
        onBackground = PhoneColors.textPrimary,
        surface = PhoneColors.bgBase,
        onSurface = PhoneColors.textPrimary,
        onSurfaceVariant = PhoneColors.textSecondary,
        surfaceContainerLow = PhoneColors.bgRaised,
        surfaceContainer = PhoneColors.bgRaised,
        surfaceContainerHigh = PhoneColors.bgHigh,
        surfaceContainerHighest = PhoneColors.bgHigh,
        inverseSurface = PhoneColors.bgHigh,
        inverseOnSurface = PhoneColors.textPrimary,
        inversePrimary = PhoneColors.accentText,
        outline = PhoneColors.lineStrong,
        outlineVariant = PhoneColors.lineSoft,
        error = PhoneColors.error,
        scrim = PhoneColors.scrim,
    )

private val phoneShapes =
    Shapes(
        extraSmall = RoundedCornerShape(PhoneDimensions.radiusMd),
        small = RoundedCornerShape(PhoneDimensions.radiusMd),
        medium = RoundedCornerShape(PhoneDimensions.radiusLg),
        large = RoundedCornerShape(PhoneDimensions.radiusCard),
        extraLarge = RoundedCornerShape(PhoneDimensions.radiusSheet),
    )

@Composable
internal fun PhoneTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = phoneColorScheme, typography = phoneTypography, shapes = phoneShapes, content = content)
}
