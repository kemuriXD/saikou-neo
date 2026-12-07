package ani.saikou.neo.shared.discord

import android.content.Context
import android.util.Base64
import ani.saikou.neo.shared.account.AccountCipher
import ani.saikou.neo.shared.account.KeystoreCipher
import ani.saikou.neo.shared.log.AppLog
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.security.GeneralSecurityException
import java.security.ProviderException

/** Who the phone is signed in to Discord as, and the phone's own grant (ADR 0045). It's never sent to a TV. */
public class DiscordPhoneAccount(
    public val profile: DiscordProfile,
    public val grant: DiscordGrant,
) {
    override fun toString(): String = "DiscordPhoneAccount(${profile.id}, [redacted])"
}

/** What the phone keeps for its own Discord sign-in: the sign-in waiting for the browser, and the account. Calls block. */
public interface DiscordPhoneStore {
    public fun readAttempt(): DiscordSignInAttempt?

    public fun saveAttempt(attempt: DiscordSignInAttempt)

    public fun clearAttempt()

    public fun readAccount(): DiscordPhoneAccount?

    /** Whether it was kept. Nothing is kept when it can't be sealed. */
    public fun saveAccount(account: DiscordPhoneAccount): Boolean

    public fun clearAccount()
}

/**
 * Keeps the phone's Discord sign-in in its own file, sealed under its own Keystore key: the sign-in waiting for the
 * browser holds the PKCE verifier, and the account holds the tokens. Anything that can't be read is forgotten, so the
 * person just signs in again. Nothing is kept when the Keystore can't seal it.
 */
public class KeystoreDiscordPhoneStore internal constructor(
    context: Context,
    private val cipher: AccountCipher,
) : DiscordPhoneStore {
    public constructor(context: Context) : this(context, KeystoreCipher(KEY_ALIAS))

    private val preferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override fun readAttempt(): DiscordSignInAttempt? =
        open(ATTEMPT) { json ->
            DiscordSignInAttempt(json.getString("state"), json.getString("verifier"), json.getLong("started"))
        }

    override fun saveAttempt(attempt: DiscordSignInAttempt) {
        seal(
            ATTEMPT,
            JSONObject()
                .put("state", attempt.state)
                .put("verifier", attempt.verifier)
                .put("started", attempt.startedAtEpochSeconds),
        )
    }

    override fun clearAttempt() {
        preferences.edit().remove(ATTEMPT).commit()
    }

    override fun readAccount(): DiscordPhoneAccount? =
        open(ACCOUNT) { json ->
            val scopes = json.getJSONArray("scopes")
            DiscordPhoneAccount(
                DiscordProfile(json.getString("id"), json.getString("username"), json.getString("name"), json.getString("avatar")),
                DiscordGrant(
                    json.getString("access"),
                    json.getString("refresh"),
                    json.getLong("expires"),
                    (0 until scopes.length()).map(scopes::getString).toSet(),
                ),
            )
        }

    override fun saveAccount(account: DiscordPhoneAccount): Boolean =
        seal(
            ACCOUNT,
            JSONObject()
                .put("id", account.profile.id)
                .put("username", account.profile.username)
                .put("name", account.profile.displayName)
                .put("avatar", account.profile.avatarUrl)
                .put("access", account.grant.accessToken)
                .put("refresh", account.grant.refreshToken)
                .put("expires", account.grant.expiresAtEpochSeconds)
                .put("scopes", JSONArray(account.grant.scopes.toList())),
        )

    override fun clearAccount() {
        preferences.edit().remove(ACCOUNT).commit()
    }

    private fun <T> open(
        name: String,
        read: (JSONObject) -> T,
    ): T? {
        val sealed = preferences.getString(name, null) ?: return null
        return try {
            read(JSONObject(cipher.decrypt(Base64.decode(sealed, Base64.NO_WRAP)).decodeToString()))
        } catch (_: GeneralSecurityException) {
            forget(name)
        } catch (_: JSONException) {
            forget(name)
        } catch (_: RuntimeException) {
            // Some Keystores throw ProviderException, and Base64 IllegalArgumentException.
            forget(name)
        }
    }

    private fun forget(name: String): Nothing? {
        preferences.edit().remove(name).commit()
        return null
    }

    /** Seals [json] under [name], and says whether it was kept. */
    private fun seal(
        name: String,
        json: JSONObject,
    ): Boolean {
        val sealed =
            try {
                cipher.encrypt(json.toString().encodeToByteArray())
            } catch (e: GeneralSecurityException) {
                AppLog.w(TAG, "Couldn't seal the $name: ${e.javaClass.simpleName}")
                null
            } catch (e: ProviderException) {
                AppLog.w(TAG, "Couldn't seal the $name: ${e.javaClass.simpleName}")
                null
            }
        // Nothing half-saved: a value that can't be sealed replaces the old one with nothing.
        val edit = preferences.edit()
        if (sealed == null) edit.remove(name) else edit.putString(name, Base64.encodeToString(sealed, Base64.NO_WRAP))
        return edit.commit() && sealed != null
    }

    internal companion object {
        const val FILE = "discord_phone"
        private const val KEY_ALIAS = "discord_phone"
        private const val ATTEMPT = "attempt"
        private const val ACCOUNT = "account"
        private const val TAG = "DiscordPhone"
    }
}
