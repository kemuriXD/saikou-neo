package ani.saikou.neo.tv.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp

/**
 * A size that holds text, grown with the text size so larger text still fits. Text smaller than the default keeps
 * the designed size.
 */
@Composable
internal fun Dp.forText(): Dp = this * LocalDensity.current.fontScale.coerceAtLeast(1f)
