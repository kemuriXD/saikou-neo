package ani.saikou.neo.phone.theme

import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Test

class PhoneCodeTypeTest {
    // Codes have a font of their own, where O and 0, and 6 and 9, are hard to mix up (#604).
    @Test
    fun codesUseGeistMono() {
        listOf(PhoneCodeType.typed to 24.sp, PhoneCodeType.code to 36.sp).forEach { (style, size) ->
            assertEquals(PhoneFonts.geistMono, style.fontFamily)
            assertEquals(size, style.fontSize)
        }
    }
}
