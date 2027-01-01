package ani.saikou.neo.tv.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Test

class NeoTypographyTest {
    private val type = NeoTypography()

    @Test
    fun codesUseGeistMonoAndEverythingElseGeist() {
        listOf(
            type.display,
            type.headline,
            type.panelTitle,
            type.title,
            type.rowTitle,
            type.bodyLarge,
            type.body,
            type.labelLarge,
            type.label,
            type.caption,
            type.captionStrong,
            type.timecode,
        ).forEach { assertEquals(NeoFonts.geist, it.fontFamily) }
        // #604: a code's letters and digits must be easy to tell apart. Geist Mono slashes its zero.
        assertEquals(NeoFonts.geistMono, type.code.fontFamily)
    }

    @Test
    fun stylesMatchTheDesign() {
        assertStyle(type.display, 40f, 44, FontWeight.Bold, -0.025f)
        assertStyle(type.headline, 28f, 34, FontWeight.SemiBold, -0.02f)
        assertStyle(type.panelTitle, 26f, 32, FontWeight.Bold, -0.015f)
        assertStyle(type.title, 20f, 26, FontWeight.SemiBold, -0.01f)
        assertStyle(type.rowTitle, 18f, 24, FontWeight.SemiBold, -0.005f)
        assertStyle(type.bodyLarge, 17f, 24, FontWeight.Normal)
        assertStyle(type.body, 15.5f, 22, FontWeight.Normal)
        assertStyle(type.labelLarge, 16f, 22, FontWeight.SemiBold)
        assertStyle(type.label, 15f, 20, FontWeight.Medium)
        assertStyle(type.caption, 14f, 19, FontWeight.Normal)
        assertStyle(type.captionStrong, 14f, 19, FontWeight.SemiBold)
        assertStyle(type.timecode, 14f, 19, FontWeight.Medium)
        assertStyle(type.code, 40f, 48, FontWeight.Medium, 0.04f)
    }

    @Test
    fun playerTimesUseTabularFigures() {
        assertEquals("tnum", type.timecode.fontFeatureSettings)
    }

    private fun assertStyle(
        style: TextStyle,
        size: Float,
        lineHeight: Int,
        weight: FontWeight,
        tracking: Float = 0f,
    ) {
        assertEquals(size.sp, style.fontSize)
        assertEquals(lineHeight.sp, style.lineHeight)
        assertEquals(weight, style.fontWeight)
        assertEquals(tracking.em, style.letterSpacing)
    }
}
