package ani.saikou.neo.shared.discord.status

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

@RunWith(RobolectricTestRunner::class)
class KeystoreDiscordSessionStoreTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun aSessionReadsBackAfterARestart() {
        KeystoreDiscordSessionStore(context, FlipCipher).write("session-1")

        assertEquals("session-1", KeystoreDiscordSessionStore(context, FlipCipher).read())
    }

    @Test
    fun theSessionIsNeverInPlainText() {
        KeystoreDiscordSessionStore(context, FlipCipher).write("session-1")

        val file =
            context
                .getSharedPreferences(KeystoreDiscordSessionStore.FILE, Context.MODE_PRIVATE)
                .all.values
                .joinToString()
        assertFalse("session-1" in file)
    }

    @Test
    fun writingNullForgetsTheSession() {
        val store = KeystoreDiscordSessionStore(context, FlipCipher)
        store.write("session-1")

        store.write(null)

        assertNull(store.read())
    }

    @Test
    fun aSessionThatCanNoLongerBeReadIsForgotten() {
        KeystoreDiscordSessionStore(context, FlipCipher).write("session-1")

        assertNull(KeystoreDiscordSessionStore(context, ProviderFailCipher).read())
        assertNull(KeystoreDiscordSessionStore(context, FlipCipher).read())
    }

    @Test
    fun aKeystoreThatCantSealKeepsNoSession() {
        KeystoreDiscordSessionStore(context, FlipCipher).write("old")

        KeystoreDiscordSessionStore(context, BrokenCipher).write("session-1")

        assertNull(KeystoreDiscordSessionStore(context, FlipCipher).read())
    }
}
