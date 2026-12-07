package ani.saikou.neo.shared.discord

import android.content.Context
import ani.saikou.neo.shared.account.BrokenCipher
import ani.saikou.neo.shared.account.FlipCipher
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class KeystoreDiscordTvStoreTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val pending = DiscordPendingSignIn(DiscordSignInAttempt("the-state", "the-verifier", 1_000), "tv-1")

    private fun file() =
        context
            .getSharedPreferences(KeystoreDiscordPhoneStore.FILE, Context.MODE_PRIVATE)
            .all.values
            .joinToString()

    @AfterTest
    fun clean() {
        context
            .getSharedPreferences(KeystoreDiscordPhoneStore.FILE, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun aSignInForATvReadsBackSealed() {
        KeystoreDiscordTvStore(context, FlipCipher).saveAttempt(pending)

        val read = KeystoreDiscordTvStore(context, FlipCipher).readAttempt()

        assertEquals("the-verifier", read?.attempt?.verifier)
        assertEquals("tv-1", read?.tvId)
        assertFalse("the-verifier" in file())
    }

    @Test
    fun aSignInThatCantBeSealedIsNotKept() {
        KeystoreDiscordTvStore(context, BrokenCipher).saveAttempt(pending)

        assertNull(KeystoreDiscordTvStore(context, FlipCipher).readAttempt())
        assertTrue(file().isEmpty())
    }

    @Test
    fun itKeepsWhichTvsAreConnectedBesideThePhonesOwnSignIn() {
        KeystoreDiscordPhoneStore(context, FlipCipher).saveAttempt(DiscordSignInAttempt("phone", "v", 1))
        KeystoreDiscordTvStore(context, FlipCipher).saveConnected(setOf("tv-1", "tv-2"))

        assertEquals(setOf("tv-1", "tv-2"), KeystoreDiscordTvStore(context, FlipCipher).readConnected())
        assertEquals("phone", KeystoreDiscordPhoneStore(context, FlipCipher).readAttempt()?.state)
    }
}
