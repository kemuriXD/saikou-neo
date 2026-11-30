import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ReleaseVersionTest {
    @Test
    fun acceptsThreeNumbers() {
        for (version in listOf("0.1.0", "1.0.0", "1.12.3", "10.0.1")) {
            assertEquals(version, releaseVersionName(version))
        }
    }

    @Test
    fun rejectsAnythingElse() {
        val bad = listOf("", "0.1", "1", "0.1.0-x", "0.1.0-alpha", "v0.1.0", "01.0.0", "0.01.0", "0.1.0.1", " 0.1.0", "0.1.a")
        for (version in bad) {
            val error = assertThrows(IllegalArgumentException::class.java) { releaseVersionName(version) }
            assertEquals(
                "neo.versionName must be three numbers, such as 0.1.0, not '$version' (ADR 0069).",
                error.message,
            )
        }
    }

    @Test
    fun rejectsAMissingVersion() {
        val error = assertThrows(IllegalArgumentException::class.java) { releaseVersionName(null) }
        assertEquals("Set neo.versionName in gradle.properties, such as 0.1.0 (ADR 0069).", error.message)
    }
}
