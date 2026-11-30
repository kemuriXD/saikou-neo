import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ReleaseVersionCodeTest {
    @Test
    fun acceptsAPositiveWholeNumber() {
        assertEquals(1, releaseVersionCode("1"))
        assertEquals(42, releaseVersionCode("42"))
        assertEquals(2_100_000_000, releaseVersionCode("2100000000"))
    }

    @Test
    fun rejectsAnythingElse() {
        val bad = listOf("", "0", "-1", "01", "1.0", "+1", " 1", "abc", "2100000001", "99999999999")
        for (code in bad) {
            val error = assertThrows(IllegalArgumentException::class.java) { releaseVersionCode(code) }
            assertEquals(
                "neo.versionCode must be a whole number from 1 to 2100000000, not '$code' (ADR 0069).",
                error.message,
            )
        }
    }

    @Test
    fun rejectsAMissingCode() {
        val error = assertThrows(IllegalArgumentException::class.java) { releaseVersionCode(null) }
        assertEquals("Set neo.versionCode in gradle.properties, such as 1 (ADR 0069).", error.message)
    }
}
