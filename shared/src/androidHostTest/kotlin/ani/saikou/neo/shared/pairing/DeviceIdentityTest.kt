package ani.saikou.neo.shared.pairing

import android.content.Context
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
class DeviceIdentityTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val key = IdentityKey(PairingKeyPair.generate().publicKey)
    private val keys = IdentityKeySource { key }
    private val broken = IdentityKeySource { throw IllegalStateException("No Keystore") }

    @Test
    fun theTvSendsItsIdentityKey() {
        assertEquals(key, thisTv(context, keys).key)
    }

    @Test
    fun thePhoneSendsItsIdNameAndKey() {
        val phone = thisPhone(context, keys)
        assertEquals(thisTv(context, keys).id, phone?.id)
        assertEquals(thisTv(context, keys).name, phone?.name)
        assertEquals(key, phone?.key)
    }

    @Test
    fun theIdStaysTheSame() {
        assertEquals(thisPhone(context, keys)?.id, thisPhone(context, keys)?.id)
    }

    @Test
    fun aTvWhoseKeystoreFailsStillSignsInWithoutAKey() {
        val tv = thisTv(context, broken)
        assertNull(tv.key)
        assertEquals(thisTv(context, keys).id, tv.id)
    }

    @Test
    fun aPhoneWhoseKeystoreFailsSendsNoIdentity() {
        assertNull(thisPhone(context, broken))
    }
}
