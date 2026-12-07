package ani.saikou.neo.tv.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme
import ani.saikou.neo.shared.settings.TextSize

private val LocalNeoColors = staticCompositionLocalOf { NeoColors() }
private val LocalNeoTypography = staticCompositionLocalOf { NeoTypography() }
private val LocalNeoDimensions = staticCompositionLocalOf { NeoDimensions() }

/**
 * Applies the Saikou Neo design system, and maps it onto TV Material so its components match. Text follows
 * [textSize] on top of the TV's font size.
 */
@Composable
fun NeoTheme(
    textSize: TextSize = TextSize.DEFAULT,
    content: @Composable () -> Unit,
) {
    val colors = NeoColors()
    val typography = NeoTypography()
    val dimensions = NeoDimensions()
    // The TV's own density, with its curve for large text, stays unless the scale changes.
    val system = LocalDensity.current
    val scale = textSize.scaleOn(system.fontScale)
    val density = if (scale == system.fontScale) system else Density(system.density, scale)
    CompositionLocalProvider(
        LocalDensity provides density,
        LocalNeoColors provides colors,
        LocalNeoTypography provides typography,
        LocalNeoDimensions provides dimensions,
    ) {
        MaterialTheme(
            colorScheme =
                darkColorScheme(
                    primary = colors.pink,
                    onPrimary = colors.ink,
                    background = colors.ink,
                    onBackground = colors.paper,
                    surface = colors.ink,
                    onSurface = colors.paper,
                    surfaceVariant = colors.surface,
                    onSurfaceVariant = colors.textMuted,
                    // TV Material fills focused controls with the inverse surface.
                    inverseSurface = colors.focus,
                    inverseOnSurface = colors.onFocus,
                    border = colors.focus,
                    borderVariant = colors.line,
                ),
            typography =
                Typography(
                    displaySmall = typography.display,
                    headlineMedium = typography.headline,
                    headlineSmall = typography.titleLarge,
                    titleMedium = typography.title,
                    bodyLarge = typography.bodyLarge,
                    bodyMedium = typography.body,
                    labelLarge = typography.label,
                    bodySmall = typography.caption,
                ),
            content = content,
        )
    }
}

/** Reads the current Saikou Neo tokens. */
object NeoTheme {
    val colors: NeoColors
        @Composable @ReadOnlyComposable
        get() = LocalNeoColors.current

    val typography: NeoTypography
        @Composable @ReadOnlyComposable
        get() = LocalNeoTypography.current

    val dimensions: NeoDimensions
        @Composable @ReadOnlyComposable
        get() = LocalNeoDimensions.current
}
