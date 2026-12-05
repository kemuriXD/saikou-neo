package ani.saikou.neo.shared.update

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SessionInstallerTest {
    @Test
    fun opensOnlyAndroidsConfirmScreen() {
        assertTrue(isInstallConfirm("android.content.pm.action.CONFIRM_INSTALL"))
        assertTrue(isInstallConfirm("android.content.pm.action.CONFIRM_PERMISSIONS"))
        assertFalse(isInstallConfirm("android.intent.action.VIEW"))
        assertFalse(isInstallConfirm(null))
    }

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
    fun acceptsTheStableAppWhenItIsntInstalled() {
        assertTrue(isUpdateOf("ani.saikou.neo", 5, own = "ani.saikou.neo", ownCode = null))
    }

    @Test
    fun refusesAFileAndroidCantRead() {
        assertFalse(isUpdateOf(null, null, own = "ani.saikou.neo.preview", ownCode = 2))
    }
}
