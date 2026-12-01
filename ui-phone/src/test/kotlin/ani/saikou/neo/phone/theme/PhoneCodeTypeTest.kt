package ani.saikou.neo.phone.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Test

class PhoneCodeTypeTest {
    // #604: codes on the phone used Bricolage Grotesque or Roboto, where Q, 6 and 9 are easy to misread. Like the TV,
    // they now use Atkinson Hyperlegible Next, which draws every letter and digit apart.
    @Test
    fun codesUseAtkinsonHyperlegibleNext() {
        assertCode(PhoneCodeType.typed, 24, 32)
        assertCode(PhoneCodeType.check, 56, 64)
        assertCode(PhoneCodeType.report, 45, 52)
    }

    private fun assertCode(
        style: TextStyle,
        size: Int,
        lineHeight: Int,
    ) {
        assertEquals(PhoneFonts.atkinsonHyperlegibleNext, style.fontFamily)
        assertEquals(FontWeight.Bold, style.fontWeight)
        assertEquals(size.sp, style.fontSize)
        assertEquals(lineHeight.sp, style.lineHeight)
    }
}
