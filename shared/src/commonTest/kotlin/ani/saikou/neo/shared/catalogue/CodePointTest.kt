package ani.saikou.neo.shared.catalogue

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CodePointTest {
    @Test
    fun decimalAndHexNameTheSameCharacter() {
        assertEquals("A", numericEntityText("65"))
        assertEquals("A", numericEntityText("x41"))
        assertEquals("A", numericEntityText("X41"))
    }

    @Test
    fun theBasicPlaneIsOneChar() {
        assertEquals("\uFFFF", numericEntityText("xFFFF"))
    }

    @Test
    fun pastTheBasicPlaneIsTwoHalves() {
        assertEquals("\uD800\uDC00", numericEntityText("x10000"))
        assertEquals("\uD83D\uDE00", numericEntityText("128512"))
        assertEquals("\uDBFF\uDFFF", numericEntityText("x10FFFF"))
    }

    @Test
    fun whatNamesNoCharacterIsNull() {
        assertNull(numericEntityText("0"), "NUL")
        assertNull(numericEntityText("x110000"), "past the last code point")
        assertNull(numericEntityText("xD800"), "a high surrogate")
        assertNull(numericEntityText("xDFFF"), "a low surrogate")
        assertNull(numericEntityText("99999999999"), "too big for an Int")
        assertNull(numericEntityText("x"), "no digits")
        assertNull(numericEntityText(""), "nothing")
    }
}
