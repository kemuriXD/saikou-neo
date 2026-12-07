package ani.saikou.neo.shared.discord

import android.content.Context
import ani.saikou.neo.shared.account.BrokenCipher
import ani.saikou.neo.shared.account.FlipCipher
import ani.saikou.neo.shared.account.ProviderFailCipher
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
class KeystoreDiscordPhoneStoreTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val attempt = DiscordSignInAttempt("the-state", "the-verifier", 1_000)
    private val profile = DiscordProfile("80351110224678912", "kemuri", "Kemuri", "https://cdn.discordapp.com/avatars/1/a.png")
    private val account = DiscordPhoneAccount(profile, DiscordGrant("the-access", "the-refresh", 9_000, setOf("identify")))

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
    fun aSignInInProgressReadsBackAfterARestart() {
        KeystoreDiscordPhoneStore(context, FlipCipher).saveAttempt(attempt)

        val read = KeystoreDiscordPhoneStore(context, FlipCipher).readAttempt()

        assertEquals("the-state", read?.state)
        assertEquals("the-verifier", read?.verifier)
        assertEquals(1_000L, read?.startedAtEpochSeconds)
    }

    @Test
    fun theAccountReadsBackAfterARestart() {
        assertTrue(KeystoreDiscordPhoneStore(context, FlipCipher).saveAccount(account))

        val read = KeystoreDiscordPhoneStore(context, FlipCipher).readAccount()

        assertEquals(profile, read?.profile)
        assertEquals("the-access", read?.grant?.accessToken)
        assertEquals("the-refresh", read?.grant?.refreshToken)
        assertEquals(9_000L, read?.grant?.expiresAtEpochSeconds)
        assertEquals(setOf("identify"), read?.grant?.scopes)
    }

    @Test
    fun nothingSecretIsInPlainText() {
        val store = KeystoreDiscordPhoneStore(context, FlipCipher)
        store.saveAttempt(attempt)
        store.saveAccount(account)

        val saved = file()

        listOf("the-verifier", "the-state", "the-access", "the-refresh", "kemuri").forEach { assertFalse(it in saved, it) }
    }

    @Test
    fun whatCanNoLongerBeReadIsForgotten() {
        val store = KeystoreDiscordPhoneStore(context, FlipCipher)
        store.saveAttempt(attempt)
        store.saveAccount(account)

        val broken = KeystoreDiscordPhoneStore(context, ProviderFailCipher)
        assertNull(broken.readAttempt())
        assertNull(broken.readAccount())
        assertNull(store.readAttempt())
        assertNull(store.readAccount())
    }

    @Test
    fun aKeystoreThatCantSealKeepsNothing() {
        val store = KeystoreDiscordPhoneStore(context, FlipCipher)
        store.saveAccount(account)

        KeystoreDiscordPhoneStore(context, BrokenCipher).saveAttempt(attempt)
        assertFalse(KeystoreDiscordPhoneStore(context, BrokenCipher).saveAccount(account))

        assertNull(store.readAttempt())
        assertNull(store.readAccount())
    }

    @Test
    fun clearingForgetsEachOnItsOwn() {
        val store = KeystoreDiscordPhoneStore(context, FlipCipher)
        store.saveAttempt(attempt)
        store.saveAccount(account)

        store.clearAttempt()
        assertNull(store.readAttempt())
        assertEquals(profile, store.readAccount()?.profile)

        store.clearAccount()
        assertNull(store.readAccount())
        assertEquals("", file())
    }
}
