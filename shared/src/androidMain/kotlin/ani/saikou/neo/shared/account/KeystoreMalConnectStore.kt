package ani.saikou.neo.shared.account

import android.content.Context
import android.util.Base64
import ani.saikou.neo.shared.log.AppLog
import org.json.JSONException
import org.json.JSONObject
import java.security.GeneralSecurityException
import java.security.ProviderException

/**
 * Keeps what the phone needs for MyAnimeList (ADR 0082) in its own file, apart from the TV's account. The sign-in
 * waiting for the browser is sealed under its own Keystore key, as it holds the PKCE verifier; one that can't be read
 * is forgotten, so that sign-in just has to start again. The names each TV was connected as are not secret.
 */
public class KeystoreMalConnectStore internal constructor(
    context: Context,
    private val cipher: AccountCipher,
) : MalConnectStore {
    public constructor(context: Context) : this(context, KeystoreCipher(KEY_ALIAS))

    private val preferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override fun readAttempt(): MalConnectAttempt? {
        val sealed = preferences.getString(ATTEMPT, null) ?: return null
        return try {
            val json = JSONObject(cipher.decrypt(Base64.decode(sealed, Base64.NO_WRAP)).decodeToString())
            MalConnectAttempt(
                MalSignInAttempt(json.getString("state"), json.getString("verifier"), json.getLong("started")),
                json.getString("tv"),
            )
        } catch (_: GeneralSecurityException) {
            null.also { clearAttempt() }
        } catch (_: JSONException) {
            null.also { clearAttempt() }
        } catch (_: RuntimeException) {
            // As for the accounts: some Keystores throw ProviderException, and Base64 IllegalArgumentException.
            null.also { clearAttempt() }
        }
    }

    override fun saveAttempt(attempt: MalConnectAttempt) {
        val json =
            JSONObject()
                .put("state", attempt.attempt.state)
                .put("verifier", attempt.attempt.verifier)
                .put("started", attempt.attempt.startedAtEpochSeconds)
                .put("tv", attempt.tvId)
        val sealed =
            try {
                cipher.encrypt(json.toString().encodeToByteArray())
            } catch (e: GeneralSecurityException) {
                AppLog.w(TAG, "Couldn't seal the sign-in: ${e.javaClass.simpleName}")
                null
            } catch (e: ProviderException) {
                AppLog.w(TAG, "Couldn't seal the sign-in: ${e.javaClass.simpleName}")
                null
            }
        // Nothing kept means the browser's answer belongs to no sign-in, and changes nothing.
        val edit = preferences.edit()
        if (sealed == null) edit.remove(ATTEMPT) else edit.putString(ATTEMPT, Base64.encodeToString(sealed, Base64.NO_WRAP))
        edit.commit()
    }

    override fun clearAttempt() {
        preferences.edit().remove(ATTEMPT).commit()
    }

    override fun readConnections(): Map<String, String> {
        val saved = preferences.getString(CONNECTIONS, null) ?: return emptyMap()
        return try {
            val json = JSONObject(saved)
            json.keys().asSequence().associateWith { json.getString(it) }
        } catch (_: JSONException) {
            emptyMap()
        }
    }

    override fun saveConnections(connections: Map<String, String>) {
        preferences.edit().putString(CONNECTIONS, JSONObject(connections).toString()).commit()
    }

    internal companion object {
        const val FILE = "myanimelist_sign_in"
        private const val KEY_ALIAS = "myanimelist_sign_in"
        private const val ATTEMPT = "attempt"
        private const val CONNECTIONS = "connections"
        private const val TAG = "MalConnect"
    }
}
