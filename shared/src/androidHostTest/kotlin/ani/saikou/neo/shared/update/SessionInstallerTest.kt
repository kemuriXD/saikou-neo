package ani.saikou.neo.shared.update

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SessionInstallerTest {
    @Test
    fun acceptsANewerBuildOfThisApp() {
        assertTrue(isUpdateOf("ani.saikou.neo.preview", 3, own = "ani.saikou.neo.preview", ownCode = 2))
    }

    @Test
    fun refusesAnotherApp() {
        assertFalse(isUpdateOf("ani.saikou.neo", 3, own = "ani.saikou.neo.preview", ownCode = 2))
    }

    @Test
    fun refusesTheSameOrAnOlderBuild() {
        assertFalse(isUpdateOf("ani.saikou.neo.preview", 2, own = "ani.saikou.neo.preview", ownCode = 2))
    }

    @Test
    fun refusesAFileAndroidCantRead() {
        assertFalse(isUpdateOf(null, null, own = "ani.saikou.neo.preview", ownCode = 2))
    }
}
