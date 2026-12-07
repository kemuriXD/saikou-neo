package ani.saikou.neo.shared.discord

import android.content.Context
import ani.saikou.neo.shared.account.BrokenCipher
import ani.saikou.neo.shared.account.FlipCipher
import ani.saikou.neo.shared.account.ProviderFailCipher
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class KeystoreDiscordAccountStoreTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val profile = DiscordProfile("80351110224678912", "kemuri", "Kemuri", "https://cdn.discordapp.com/embed/avatars/0.png")
    private val account =
        DiscordTvAccount(
            profile,
            DiscordGrant("the-access", "the-refresh", 5_000, setOf("identify", "sdk.social_layer_presence")),
            "1572921668064510022",
        )

    @Test
    fun anAccountReadsBackAfterARestart() {
        KeystoreDiscordAccountStore(context, FlipCipher).saveDiscordAccount(account)

        val read = KeystoreDiscordAccountStore(context, FlipCipher).readDiscordAccount()

        assertEquals(profile, read?.profile)
        assertEquals("the-access", read?.grant?.accessToken)
        assertEquals("the-refresh", read?.grant?.refreshToken)
        assertEquals(5_000L, read?.grant?.expiresAtEpochSeconds)
        assertEquals(setOf("identify", "sdk.social_layer_presence"), read?.grant?.scopes)
        assertEquals("1572921668064510022", read?.clientId)
    }

    @Test
    fun itIsSealedInItsOwnFile() {
        KeystoreDiscordAccountStore(context, FlipCipher).saveDiscordAccount(account)

        val file =
            context
                .getSharedPreferences(KeystoreDiscordAccountStore.FILE, Context.MODE_PRIVATE)
                .all.values
                .joinToString()

        assertFalse("the-access" in file || "the-refresh" in file || "kemuri" in file)
    }

    @Test
    fun aKeystoreThatCantSealSavesNothingAndDoesntCrash() {
        assertFalse(KeystoreDiscordAccountStore(context, ProviderFailCipher).saveDiscordAccount(account))
        assertFalse(KeystoreDiscordAccountStore(context, BrokenCipher).saveDiscordAccount(account))

        assertNull(KeystoreDiscordAccountStore(context, FlipCipher).readDiscordAccount())
    }

    @Test
    fun anAccountThatCantBeReadIsForgotten() {
        KeystoreDiscordAccountStore(context, FlipCipher).saveDiscordAccount(account)

        assertNull(KeystoreDiscordAccountStore(context, BrokenCipher).readDiscordAccount())
        assertNull(KeystoreDiscordAccountStore(context, FlipCipher).readDiscordAccount())
    }

    @Test
    fun clearForgetsIt() {
        val store = KeystoreDiscordAccountStore(context, FlipCipher)
        store.saveDiscordAccount(account)

        store.clearDiscordAccount()

        assertNull(store.readDiscordAccount())
    }

    @Test
    fun itRemembersThatDiscordEndedItUntilAGrantIsSavedOrCleared() {
        val store = KeystoreDiscordAccountStore(context, FlipCipher)
        assertFalse(store.discordEndedIt())

        store.markDiscordEndedIt()
        assertTrue(KeystoreDiscordAccountStore(context, FlipCipher).discordEndedIt())

        store.saveDiscordAccount(account)
        assertFalse(store.discordEndedIt())

        store.markDiscordEndedIt()
        store.clearDiscordAccount()
        assertFalse(store.discordEndedIt())
    }
}
