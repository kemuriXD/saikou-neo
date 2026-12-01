package ani.saikou.neo.phone.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import ani.saikou.neo.phone.BuildConfig
import ani.saikou.neo.phone.R

/** The design's colour tokens (Foundations), the same as the TV's. The phone has one theme, on ink. */
internal object PhoneColors {
    val ink = Color(0xFF11121C)
    val paper = Color(0xFFF6F5F2)

    /** The accent: the Saikou logo's pink, green in alpha and beta. See [Accent]. */
    val pink = Accent.current.pink

    /** Pink on a light tint, where [pink] is too dark to stand out. */
    val pinkLight = Accent.current.pinkLight
    val surface = Color(0xFF1A1B27)
    val surfaceRaised = Color(0xFF242535)
    val line = Color(0xFF33344A)
    val textMuted = paper.copy(alpha = 0.72f)
    val fillTonal = paper.copy(alpha = 0.2f)
    val outline = paper.copy(alpha = 0.52f)
    val error = Color(0xFFFF8A80)
    val warning = Color(0xFFFFC15E)
}

/**
 * The accent colours, the same as the TV's. Stable uses the Saikou logo's pinks. Alpha and beta have a green icon, so
 * they use greens with the same contrast.
 */
internal data class Accent(
    val pink: Color,
    val pinkLight: Color,
) {
    companion object {
        val Stable = Accent(pink = Color(0xFFFF0080), pinkLight = Color(0xFFFF4BA8))
        val Preview = Accent(pink = Color(0xFF00984C), pinkLight = Color(0xFF4BFFA2))

        /** This build's accent. */
        val current: Accent = if (BuildConfig.FLAVOR == "stable") Stable else Preview
    }
}

// Static font files, since variable font settings need API 26. The TV uses the same files from brand/res.
internal object PhoneFonts {
    val bricolageGrotesque =
        FontFamily(
            Font(R.font.bricolage_grotesque_medium, FontWeight.Medium),
            Font(R.font.bricolage_grotesque_bold, FontWeight.Bold),
        )

    val atkinsonHyperlegibleNext =
        FontFamily(
            Font(R.font.atkinson_hyperlegible_next_regular, FontWeight.Normal),
            Font(R.font.atkinson_hyperlegible_next_medium, FontWeight.Medium),
            Font(R.font.atkinson_hyperlegible_next_bold, FontWeight.Bold),
        )
}

private fun style(
    family: FontFamily,
    weight: FontWeight,
    size: Int,
    lineHeight: Int,
    tracking: Float = 0f,
) = TextStyle(fontFamily = family, fontWeight = weight, fontSize = size.sp, lineHeight = lineHeight.sp, letterSpacing = tracking.sp)

/** Material's type roles in our fonts (the design's Phone text styles): Bricolage for display to title large. */
private val phoneTypography =
    Typography(
        displaySmall = style(PhoneFonts.bricolageGrotesque, FontWeight.Bold, 36, 44),
        headlineMedium = style(PhoneFonts.bricolageGrotesque, FontWeight.Bold, 28, 36),
        headlineSmall = style(PhoneFonts.bricolageGrotesque, FontWeight.Bold, 24, 32),
        titleLarge = style(PhoneFonts.bricolageGrotesque, FontWeight.Bold, 22, 28),
        titleMedium = style(PhoneFonts.atkinsonHyperlegibleNext, FontWeight.Bold, 16, 24, 0.15f),
        titleSmall = style(PhoneFonts.atkinsonHyperlegibleNext, FontWeight.Bold, 14, 20, 0.1f),
        bodyLarge = style(PhoneFonts.atkinsonHyperlegibleNext, FontWeight.Normal, 16, 24, 0.5f),
        bodyMedium = style(PhoneFonts.atkinsonHyperlegibleNext, FontWeight.Normal, 14, 20, 0.25f),
        bodySmall = style(PhoneFonts.atkinsonHyperlegibleNext, FontWeight.Normal, 12, 16, 0.4f),
        labelLarge = style(PhoneFonts.atkinsonHyperlegibleNext, FontWeight.Bold, 14, 20, 0.1f),
        labelMedium = style(PhoneFonts.atkinsonHyperlegibleNext, FontWeight.Medium, 12, 16, 0.5f),
    )

/**
 * Pairing and report codes, the same font as the TV's codes. Atkinson Hyperlegible Next keeps Q, O, 0, 6, 9 and the rest
 * apart, so a code reads the same on both screens.
 */
internal object PhoneCodeType {
    /** A character typed into the code boxes. */
    val typed = style(PhoneFonts.atkinsonHyperlegibleNext, FontWeight.Bold, 24, 32)

    /** The check code to compare with the TV's. */
    val check = style(PhoneFonts.atkinsonHyperlegibleNext, FontWeight.Bold, 56, 64, 4f)

    /** The code shown after sending a report. */
    val report = style(PhoneFonts.atkinsonHyperlegibleNext, FontWeight.Bold, 45, 52)
}

/**
 * Material 3 with every colour role bound to our tokens, as the design's kit frames are: surface is ink, primary is
 * paper on ink, tertiary is pink. No dynamic colour.
 */
private val phoneColorScheme =
    darkColorScheme(
        primary = PhoneColors.paper,
        onPrimary = PhoneColors.ink,
        secondaryContainer = PhoneColors.fillTonal,
        onSecondaryContainer = PhoneColors.paper,
        tertiary = PhoneColors.pink,
        onTertiary = PhoneColors.ink,
        background = PhoneColors.ink,
        onBackground = PhoneColors.paper,
        surface = PhoneColors.ink,
        onSurface = PhoneColors.paper,
        onSurfaceVariant = PhoneColors.textMuted,
        surfaceContainerLow = PhoneColors.surface,
        surfaceContainer = PhoneColors.surface,
        surfaceContainerHigh = PhoneColors.surfaceRaised,
        surfaceContainerHighest = PhoneColors.surfaceRaised,
        outline = PhoneColors.outline,
        outlineVariant = PhoneColors.line,
        error = PhoneColors.error,
    )

@Composable
internal fun PhoneTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = phoneColorScheme, typography = phoneTypography, content = content)
}
