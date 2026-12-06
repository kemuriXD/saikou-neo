package ani.saikou.neo.shared.account

import android.content.Context
import android.util.Base64
import ani.saikou.neo.shared.log.AppLog
import org.json.JSONException
import org.json.JSONObject
import java.security.GeneralSecurityException
import java.security.ProviderException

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
                json.getInt("anilist"),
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

    override fun saveMalAccount(account: MalAccount): Boolean {
        val json =
            JSONObject()
                .put("id", account.profile.id)
                .put("name", account.profile.name)
                .put("access", account.token.accessToken)
                .put("refresh", account.token.refreshToken)
                .put("expires", account.token.expiresAtEpochSeconds)
                .put("anilist", account.aniListUserId)
        val sealed =
            try {
                cipher.encrypt(json.toString().encodeToByteArray())
            } catch (e: GeneralSecurityException) {
                return false.also { AppLog.w(TAG, "Couldn't seal the account: ${e.javaClass.simpleName}") }
            } catch (e: ProviderException) {
                return false.also { AppLog.w(TAG, "Couldn't seal the account: ${e.javaClass.simpleName}") }
            }
        return preferences.edit().putString(ACCOUNT, Base64.encodeToString(sealed, Base64.NO_WRAP)).commit()
    }

    override fun clearMalAccount() {
        preferences.edit().remove(ACCOUNT).commit()
    }

    internal companion object {
        const val FILE = "myanimelist_account"
        private const val KEY_ALIAS = "myanimelist_account"
        private const val ACCOUNT = "account"
        private const val TAG = "MalAccount"
    }
}
