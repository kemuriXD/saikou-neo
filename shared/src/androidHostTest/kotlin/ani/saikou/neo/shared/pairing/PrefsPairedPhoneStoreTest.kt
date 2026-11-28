package ani.saikou.neo.shared.pairing

import android.content.Context
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class PrefsPairedPhoneStoreTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    private fun key() = IdentityKey(PairingKeyPair.generate().publicKey)

    @Test
    fun pairedPhonesReadBackAfterARestart() {
        val phones =
            listOf(PairedPhone("phone-1", "Pixel 9", key(), 1_761_868_800), PairedPhone("phone-2", "Galaxy S25", key(), 1_762_041_600))
        PrefsPairedPhoneStore(context).savePhones(phones)

        assertEquals(phones, PrefsPairedPhoneStore(context).readPhones())
    }

    @Test
    fun nothingSavedIsAnEmptyList() {
        assertTrue(PrefsPairedPhoneStore(context).readPhones().isEmpty())
    }

    @Test
    fun aDamagedListIsForgotten() {
        context
            .getSharedPreferences(PrefsPairedPhoneStore.FILE, Context.MODE_PRIVATE)
            .edit()
            .putString("phones", "{oops")
            .commit()

        assertTrue(PrefsPairedPhoneStore(context).readPhones().isEmpty())
    }

    @Test
    fun aPhoneWithAMalformedKeyIsDropped() {
        val good = PairedPhone("phone-1", "Pixel 9", key(), 100)
        PrefsPairedPhoneStore(context).savePhones(listOf(good))
        val preferences = context.getSharedPreferences(PrefsPairedPhoneStore.FILE, Context.MODE_PRIVATE)
        val saved = preferences.getString("phones", null)!!
        val broken = saved.dropLast(1) + """,{"id":"phone-2","name":"Galaxy","key":"AAAA","pairedAt":5}]"""
        preferences.edit().putString("phones", broken).commit()

        assertEquals(listOf(good), PrefsPairedPhoneStore(context).readPhones())
    }

    @Test
    fun changesFromManyThreadsAreAllKept() {
        val threads =
            List(8) { n ->
                Thread {
                    PrefsPairedPhoneStore(context).updatePhones { it + PairedPhone("phone-$n", "Phone $n", key(), n.toLong()) }
                }
            }
        threads.forEach(Thread::start)
        threads.forEach(Thread::join)

        assertEquals(8, PrefsPairedPhoneStore(context).readPhones().size)
    }
}
