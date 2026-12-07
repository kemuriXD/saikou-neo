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
 * Keeps the TV's Discord account (ADR 0045) in its own file, sealed like the AniList one under its own Keystore key. An
 * account that can't be read any more is forgotten, and the phone can connect the TV again.
 */
public class KeystoreDiscordAccountStore internal constructor(
    context: Context,
    private val cipher: AccountCipher,
) : DiscordAccountStore {
    public constructor(context: Context) : this(context, KeystoreCipher(KEY_ALIAS))

    private val preferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override fun readDiscordAccount(): DiscordTvAccount? {
        val sealed = preferences.getString(ACCOUNT, null) ?: return null
        return try {
            val json = JSONObject(cipher.decrypt(Base64.decode(sealed, Base64.NO_WRAP)).decodeToString())
            DiscordTvAccount(
                DiscordProfile(json.getString("id"), json.getString("username"), json.getString("name"), json.getString("avatar")),
                DiscordGrant(
                    json.getString("access"),
                    json.getString("refresh"),
                    json.getLong("expires"),
                    json
                        .getString("scopes")
                        .split(' ')
                        .filter { it.isNotEmpty() }
                        .toSet(),
                ),
                json.getString("client"),
            )
        } catch (_: GeneralSecurityException) {
            null.also { clearDiscordAccount() }
        } catch (_: JSONException) {
            null.also { clearDiscordAccount() }
        } catch (_: RuntimeException) {
            // As for the other accounts: some Keystores throw ProviderException, and Base64 IllegalArgumentException.
            null.also { clearDiscordAccount() }
        }
    }

    override fun saveDiscordAccount(account: DiscordTvAccount): Boolean {
        val json =
            JSONObject()
                .put("id", account.profile.id)
                .put("username", account.profile.username)
                .put("name", account.profile.displayName)
                .put("avatar", account.profile.avatarUrl)
                .put("access", account.grant.accessToken)
                .put("refresh", account.grant.refreshToken)
                .put("expires", account.grant.expiresAtEpochSeconds)
                .put("scopes", account.grant.scopes.joinToString(" "))
                .put("client", account.clientId)
        val sealed =
            try {
                cipher.encrypt(json.toString().encodeToByteArray())
            } catch (e: GeneralSecurityException) {
                return false.also { AppLog.w(TAG, "Couldn't seal the account: ${e.javaClass.simpleName}") }
            } catch (e: ProviderException) {
                return false.also { AppLog.w(TAG, "Couldn't seal the account: ${e.javaClass.simpleName}") }
            }
        return preferences
            .edit()
            .putString(ACCOUNT, Base64.encodeToString(sealed, Base64.NO_WRAP))
            .remove(ENDED_BY_DISCORD)
            .commit()
    }

    override fun clearDiscordAccount() {
        preferences
            .edit()
            .remove(ACCOUNT)
            .remove(ENDED_BY_DISCORD)
            .commit()
    }

    override fun discordEndedIt(): Boolean = preferences.getBoolean(ENDED_BY_DISCORD, false)

    override fun markDiscordEndedIt() {
        preferences.edit().putBoolean(ENDED_BY_DISCORD, true).commit()
    }

    internal companion object {
        const val FILE = "discord_account"
        private const val KEY_ALIAS = "discord_account"
        private const val ACCOUNT = "account"
        private const val ENDED_BY_DISCORD = "ended_by_discord"
        private const val TAG = "DiscordAccount"
    }
}
