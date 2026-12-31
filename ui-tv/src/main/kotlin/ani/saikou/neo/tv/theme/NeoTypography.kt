package ani.saikou.neo.tv.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import ani.saikou.neo.tv.R

// Static files, since variable font settings need API 26. Neither has CJK, so Japanese titles fall
// back to the system font.
internal object NeoFonts {
    val geist =
        FontFamily(
            Font(R.font.geist_regular, FontWeight.Normal),
            Font(R.font.geist_medium, FontWeight.Medium),
            Font(R.font.geist_semibold, FontWeight.SemiBold),
            Font(R.font.geist_bold, FontWeight.Bold),
        )

    val geistMono = FontFamily(Font(R.font.geist_mono_medium, FontWeight.Medium))
}

/** [tracking] is in em, a hundredth of the design's percent, so it scales with the text. */
private fun geist(
    size: Float,
    lineHeight: Int,
    weight: FontWeight,
    tracking: Float = 0f,
) = TextStyle(
    fontFamily = NeoFonts.geist,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    fontWeight = weight,
    letterSpacing = tracking.em,
)

/** The design's Neo/TV text styles (ADR 0099), in sp on a 960 × 540 dp screen. */
@Immutable
data class NeoTypography(
    val display: TextStyle = geist(40f, 44, FontWeight.Bold, -0.025f),
    /** A screen's title. */
    val headline: TextStyle = geist(28f, 34, FontWeight.SemiBold, -0.02f),
    /** A panel's or dialog's title. */
    val panelTitle: TextStyle = geist(26f, 32, FontWeight.Bold, -0.015f),
    val title: TextStyle = geist(20f, 26, FontWeight.SemiBold, -0.01f),
    val rowTitle: TextStyle = geist(18f, 24, FontWeight.SemiBold, -0.005f),
    val bodyLarge: TextStyle = geist(17f, 24, FontWeight.Normal),
    val body: TextStyle = geist(15.5f, 22, FontWeight.Normal),
    val labelLarge: TextStyle = geist(16f, 22, FontWeight.SemiBold),
    val label: TextStyle = geist(15f, 20, FontWeight.Medium),
    val caption: TextStyle = geist(14f, 19, FontWeight.Normal),
    val captionStrong: TextStyle = geist(14f, 19, FontWeight.SemiBold),
    // Tabular figures so the player clock doesn't jitter.
    val timecode: TextStyle = geist(14f, 19, FontWeight.Medium).copy(fontFeatureSettings = "tnum"),
    // Sign-in, pairing and report codes. Geist Mono slashes its zero and keeps 1, l and I apart.
    val code: TextStyle = geist(40f, 48, FontWeight.Medium, 0.04f).copy(fontFamily = NeoFonts.geistMono),
) {
    // The old design's names, for screens that haven't moved to the new one.
    val titleLarge get() = panelTitle
    val overline get() = captionStrong
}
