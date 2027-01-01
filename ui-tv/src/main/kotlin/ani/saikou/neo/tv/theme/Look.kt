package ani.saikou.neo.tv.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** What the viewer chose under Look in Settings, for every screen. */
data class Look(
    /** A show's logo is its title, where it has one. */
    val titleArtwork: Boolean = true,
    /** No slow zoom on artwork, and no large slides. */
    val moveLess: Boolean = false,
)

val LocalLook = staticCompositionLocalOf { Look() }

/** How far something slides as it comes in: this far, or not at all with Move less. */
@Composable
internal fun Dp.unlessMovingLess(): Dp = if (LocalLook.current.moveLess) 0.dp else this
