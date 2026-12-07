package ani.saikou.neo.shared.pairing

import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.Test
import kotlin.test.assertSame

@RunWith(RobolectricTestRunner::class)
class PhoneDiscordSettingsSyncTest {
    @Test
    fun theWholeAppSharesOneSync() {
        val app = RuntimeEnvironment.getApplication()

        assertSame(phoneDiscordSettingsSync(app), phoneDiscordSettingsSync(app.baseContext))
    }
}
