package ani.saikou.neo.shared.account

import android.content.Context
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
class KeystoreMalConnectStoreTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val attempt = MalConnectAttempt(MalSignInAttempt("the-state", "the-verifier", 1_000), "tv-1")

    @Test
    fun aSignInInProgressReadsBackAfterARestart() {
        KeystoreMalConnectStore(context, FlipCipher).saveAttempt(attempt)

        val read = KeystoreMalConnectStore(context, FlipCipher).readAttempt()

        assertEquals("the-state", read?.attempt?.state)
        assertEquals("the-verifier", read?.attempt?.verifier)
        assertEquals(1_000L, read?.attempt?.startedAtEpochSeconds)
        assertEquals("tv-1", read?.tvId)
    }

    @Test
    fun theVerifierIsNeverInPlainText() {
        KeystoreMalConnectStore(context, FlipCipher).saveAttempt(attempt)

        val file =
            context
                .getSharedPreferences(KeystoreMalConnectStore.FILE, Context.MODE_PRIVATE)
                .all.values
                .joinToString()

        assertFalse("the-verifier" in file || "the-state" in file)
    }

    @Test
    fun aSignInThatCanNoLongerBeReadIsForgotten() {
        KeystoreMalConnectStore(context, FlipCipher).saveAttempt(attempt)

        assertNull(KeystoreMalConnectStore(context, ProviderFailCipher).readAttempt())
        assertNull(KeystoreMalConnectStore(context, FlipCipher).readAttempt())
    }

    @Test
    fun aKeystoreThatCantSealKeepsNoSignIn() {
        KeystoreMalConnectStore(context, BrokenCipher).saveAttempt(attempt)

        assertNull(KeystoreMalConnectStore(context, FlipCipher).readAttempt())
    }

    @Test
    fun clearingForgetsTheSignInButKeepsTheNames() {
        val store = KeystoreMalConnectStore(context, FlipCipher)
        store.saveAttempt(attempt)
        store.saveConnections(mapOf("tv-1" to "kemuri_ml"))

        store.clearAttempt()

        assertNull(store.readAttempt())
        assertEquals(mapOf("tv-1" to "kemuri_ml"), KeystoreMalConnectStore(context, FlipCipher).readConnections())
    }

    @Test
    fun itDoesntShareTheTvsMyAnimeListFile() {
        assertFalse(KeystoreMalConnectStore.FILE == KeystoreMalAccountStore.FILE)
    }
}
