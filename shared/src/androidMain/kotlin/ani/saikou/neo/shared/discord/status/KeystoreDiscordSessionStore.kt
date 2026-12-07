package ani.saikou.neo.shared.discord.status

import android.content.Context
import android.util.Base64
import ani.saikou.neo.shared.account.AccountCipher
import ani.saikou.neo.shared.account.KeystoreCipher
import java.security.GeneralSecurityException

/**
 * Keeps the Discord status session's token in its own file, sealed under its own Keystore key, so a status left up by
 * a crash can be cleared on the next start. One that can't be read or sealed is forgotten: Discord then ends that
 * session itself once it stops being resent.
 */
public class KeystoreDiscordSessionStore internal constructor(
    context: Context,
    private val cipher: AccountCipher,
) : DiscordSessionStore {
    public constructor(context: Context) : this(context, KeystoreCipher(KEY_ALIAS))

    private val preferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override fun read(): String? {
        val sealed = preferences.getString(SESSION, null) ?: return null
        return try {
            cipher.decrypt(Base64.decode(sealed, Base64.NO_WRAP)).decodeToString()
        } catch (_: GeneralSecurityException) {
            null.also { write(null) }
        } catch (_: RuntimeException) {
            // Some Keystores throw ProviderException, and Base64 IllegalArgumentException.
            null.also { write(null) }
        }
    }

    override fun write(session: String?) {
        val sealed =
            session?.let {
                try {
                    Base64.encodeToString(cipher.encrypt(it.encodeToByteArray()), Base64.NO_WRAP)
                } catch (_: GeneralSecurityException) {
                    null
                } catch (_: RuntimeException) {
                    null
                }
            }
        val edit = preferences.edit()
        if (sealed == null) edit.remove(SESSION) else edit.putString(SESSION, sealed)
        edit.commit()
    }

    internal companion object {
        const val FILE = "discord_status"
        private const val KEY_ALIAS = "discord_status"
        private const val SESSION = "session"
    }
}
