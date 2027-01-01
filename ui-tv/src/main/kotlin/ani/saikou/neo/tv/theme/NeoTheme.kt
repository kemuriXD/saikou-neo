package ani.saikou.neo.tv.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme

private val LocalNeoColors = staticCompositionLocalOf { NeoColors() }
private val LocalNeoTypography = staticCompositionLocalOf { NeoTypography() }
private val LocalNeoDimensions = staticCompositionLocalOf { NeoDimensions() }

/**
 * Applies the Saikou Neo design system, and maps it onto TV Material so its components match. [look] is what the viewer
 * chose in Settings.
 */
@Composable
fun NeoTheme(
    look: Look = Look(),
    content: @Composable () -> Unit,
) {
    val colors = NeoColors()
    val typography = NeoTypography()
    val dimensions = NeoDimensions()
    CompositionLocalProvider(
        LocalNeoColors provides colors,
        LocalNeoTypography provides typography,
        LocalNeoDimensions provides dimensions,
        LocalLook provides look,
    ) {
        MaterialTheme(
            colorScheme =
                darkColorScheme(
                    primary = colors.accentFill,
                    onPrimary = colors.onAccent,
                    background = colors.bgBase,
                    onBackground = colors.textPrimary,
                    surface = colors.bgBase,
                    onSurface = colors.textPrimary,
                    surfaceVariant = colors.bgRaised,
                    onSurfaceVariant = colors.textSecondary,
                    error = colors.error,
                    // TV Material fills focused controls with the inverse surface.
                    inverseSurface = colors.focusFill,
                    inverseOnSurface = colors.focusText,
                    border = colors.focusFill,
                    borderVariant = colors.lineSoft,
                ),
            typography =
                Typography(
                    displaySmall = typography.display,
                    headlineMedium = typography.headline,
                    headlineSmall = typography.panelTitle,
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
