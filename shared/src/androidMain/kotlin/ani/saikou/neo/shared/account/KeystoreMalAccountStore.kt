package ani.saikou.neo.shared.account

import android.content.Context
import android.util.Base64
import org.json.JSONException
import org.json.JSONObject
import java.security.GeneralSecurityException

/**
 * Keeps the TV's MyAnimeList account (ADR 0082) in its own file beside the AniList one, sealed the same way under its
 * own Keystore key. An account that can't be read any more is forgotten, and a phone can send it again.
 */
public class KeystoreMalAccountStore internal constructor(
    context: Context,
    private val cipher: AccountCipher,
) : MalAccountStore {
    public constructor(context: Context) : this(context, KeystoreCipher(KEY_ALIAS))

    private val preferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override fun readMalAccount(): MalAccount? {
        val sealed = preferences.getString(ACCOUNT, null) ?: return null
        return try {
            val json = JSONObject(cipher.decrypt(Base64.decode(sealed, Base64.NO_WRAP)).decodeToString())
            MalAccount(
                MalProfile(json.getLong("id"), json.getString("name")),
                MalToken(json.getString("access"), json.getString("refresh"), json.getLong("expires")),
            )
        } catch (_: GeneralSecurityException) {
            null.also { clearMalAccount() }
        } catch (_: JSONException) {
            null.also { clearMalAccount() }
        } catch (_: RuntimeException) {
            // As for the AniList account: some Keystores throw ProviderException, and Base64 IllegalArgumentException.
            null.also { clearMalAccount() }
        }
    }

    override fun saveMalAccount(account: MalAccount) {
        val json =
            JSONObject()
                .put("id", account.profile.id)
                .put("name", account.profile.name)
                .put("access", account.token.accessToken)
                .put("refresh", account.token.refreshToken)
                .put("expires", account.token.expiresAtEpochSeconds)
        val sealed = Base64.encodeToString(cipher.encrypt(json.toString().encodeToByteArray()), Base64.NO_WRAP)
        preferences.edit().putString(ACCOUNT, sealed).commit()
    }

    override fun clearMalAccount() {
        preferences.edit().remove(ACCOUNT).commit()
    }

    internal companion object {
        const val FILE = "myanimelist_account"
        private const val KEY_ALIAS = "myanimelist_account"
        private const val ACCOUNT = "account"
    }
}
