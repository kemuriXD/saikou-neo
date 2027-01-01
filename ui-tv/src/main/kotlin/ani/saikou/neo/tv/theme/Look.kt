package ani.saikou.neo.tv.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ani.saikou.neo.shared.settings.ClockChoice

/** What the viewer chose in Settings for how every screen looks. */
data class Look(
    /** A show's logo is its title, where it has one. */
    val titleArtwork: Boolean = true,
    /** No slow zoom on artwork, and no large slides. */
    val moveLess: Boolean = false,
    /** How the time of day is written. */
    val clock: ClockChoice = ClockChoice.DEVICE,
)

val LocalLook = staticCompositionLocalOf { Look() }

/** How far something slides as it comes in: this far, or not at all with Move less. */
@Composable
internal fun Dp.unlessMovingLess(): Dp = if (LocalLook.current.moveLess) 0.dp else this
