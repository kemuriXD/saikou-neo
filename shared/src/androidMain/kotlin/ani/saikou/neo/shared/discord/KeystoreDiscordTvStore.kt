package ani.saikou.neo.shared.discord

import android.content.Context
import android.util.Base64
import ani.saikou.neo.shared.account.AccountCipher
import ani.saikou.neo.shared.account.KeystoreCipher
import ani.saikou.neo.shared.log.AppLog
import org.json.JSONException
import org.json.JSONObject
import java.security.GeneralSecurityException
import java.security.ProviderException

/**
 * Keeps Discord for Your TVs in the phone's Discord file, which stays out of backups: the sign-in waiting for the
 * browser, sealed as it holds the PKCE verifier, and the IDs of the TVs it connected. A TV's grant is never kept here.
 */
public class KeystoreDiscordTvStore internal constructor(
    context: Context,
    private val cipher: AccountCipher,
) : DiscordTvStore {
    public constructor(context: Context) : this(context, KeystoreCipher(KEY_ALIAS))

    private val preferences = context.getSharedPreferences(KeystoreDiscordPhoneStore.FILE, Context.MODE_PRIVATE)

    override fun readAttempt(): DiscordPendingSignIn? {
        val sealed = preferences.getString(ATTEMPT, null) ?: return null
        return try {
            val json = JSONObject(cipher.decrypt(Base64.decode(sealed, Base64.NO_WRAP)).decodeToString())
            DiscordPendingSignIn(
                DiscordSignInAttempt(json.getString("state"), json.getString("verifier"), json.getLong("started")),
                json.getString("tv"),
            )
        } catch (_: GeneralSecurityException) {
            forgetAttempt()
        } catch (_: JSONException) {
            forgetAttempt()
        } catch (_: RuntimeException) {
            // Some Keystores throw ProviderException, and Base64 IllegalArgumentException.
            forgetAttempt()
        }
    }

    override fun saveAttempt(pending: DiscordPendingSignIn) {
        val tvId = requireNotNull(pending.tvId) { "A sign-in for Your TVs names its TV" }
        val json =
            JSONObject()
                .put("state", pending.attempt.state)
                .put("verifier", pending.attempt.verifier)
                .put("started", pending.attempt.startedAtEpochSeconds)
                .put("tv", tvId)
        val sealed =
            try {
                cipher.encrypt(json.toString().encodeToByteArray())
            } catch (e: GeneralSecurityException) {
                AppLog.w(TAG, "Couldn't seal a TV's sign-in: ${e.javaClass.simpleName}")
                null
            } catch (e: ProviderException) {
                AppLog.w(TAG, "Couldn't seal a TV's sign-in: ${e.javaClass.simpleName}")
                null
            }
        // Nothing unsealed: the browser's answer then matches no sign-in and changes nothing.
        val edit = preferences.edit()
        if (sealed == null) edit.remove(ATTEMPT) else edit.putString(ATTEMPT, Base64.encodeToString(sealed, Base64.NO_WRAP))
        edit.commit()
    }

    override fun clearAttempt() {
        preferences.edit().remove(ATTEMPT).commit()
    }

    override fun readConnected(): Set<String> = preferences.getStringSet(TVS, null)?.toSet() ?: emptySet()

    override fun saveConnected(tvIds: Set<String>) {
        preferences.edit().putStringSet(TVS, tvIds.toSet()).commit()
    }

    private fun forgetAttempt(): DiscordPendingSignIn? {
        clearAttempt()
        return null
    }

    private companion object {
        const val KEY_ALIAS = "discord_tvs"
        const val ATTEMPT = "tv_attempt"
        const val TVS = "tvs"
        const val TAG = "DiscordTvs"
    }
}
