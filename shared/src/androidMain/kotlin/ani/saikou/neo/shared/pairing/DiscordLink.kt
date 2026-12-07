package ani.saikou.neo.shared.pairing

import ani.saikou.neo.shared.discord.DiscordAccountStore
import ani.saikou.neo.shared.discord.DiscordAuthError
import ani.saikou.neo.shared.discord.DiscordAuthResult
import ani.saikou.neo.shared.discord.DiscordGrant
import ani.saikou.neo.shared.discord.DiscordProfile
import ani.saikou.neo.shared.discord.DiscordTvAccount
import ani.saikou.neo.shared.discord.discordAccountWrites
import ani.saikou.neo.shared.log.AppLog
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

private const val TAG = "Pairing"

/** What a TV did with a Discord grant a phone sent it. */
public sealed interface DiscordGrantResult {
    /** The TV keeps it and refreshes it from now on. It belongs to [profile]. */
    public data class Saved(
        val profile: DiscordProfile,
    ) : DiscordGrantResult

    /** The grant was malformed, or Discord refused it, so the TV kept nothing. */
    public data object Refused : DiscordGrantResult

    /** The TV couldn't reach Discord to check it, or couldn't save it, so it kept nothing. Try again. */
    public data object Failed : DiscordGrantResult
}

/**
 * What the TV needs for Discord on the link: where it keeps the grant, [check] to ask Discord who a grant belongs to,
 * [revoke] to end one, and [clearStatus] to take down the status it shows (#431).
 */
public class DiscordOnTv(
    internal val store: DiscordAccountStore,
    internal val check: suspend (DiscordGrant) -> DiscordAuthResult<DiscordProfile>,
    internal val revoke: suspend (DiscordGrant) -> DiscordAuthResult<Unit>,
    internal val clearStatus: suspend () -> Unit,
    internal val now: () -> Long,
)

/**
 * Discord on the link from ADR 0044 (ADR 0045). To connect, the phone sends
 * `{"v":1,"type":"discord-grant","access":"<token>","refresh":"<token>","expiresIn":<s>,"scopes":"<scope> ..."}` and
 * the TV answers `{"v":1,"type":"discord-grant-result","result":"saved"|"refused"|"failed","user":{...}}`, with `user`
 * (`id`, `username`, `displayName`, `avatarUrl`) only when saved. To disconnect, the phone sends
 * `{"v":1,"type":"discord-disconnect"}` and the TV answers `{"v":1,"type":"discord-disconnected"}`. `expiresIn` is the
 * seconds the access token has left by the phone's clock, so the TV counts from its own. Tokens are 1 to 4,096
 * printable ASCII characters without spaces, `expiresIn` is 1 second to 90 days, and the scopes must include `identify`
 * and `sdk.social_layer_presence`. Anything else is refused whole, without asking Discord.
 */
internal object DiscordLinkMessages {
    private const val GRANT = "discord-grant"
    private const val RESULT = "discord-grant-result"
    private const val DISCONNECT = "discord-disconnect"
    private const val DISCONNECTED = "discord-disconnected"
    private const val MAX_MESSAGE = 16_384
    private const val MAX_TOKEN = 4_096
    private const val MAX_SCOPES = 256
    private const val MAX_NAME = 64
    private const val MAX_URL = 256
    private const val MAX_ID_DIGITS = 20
    private const val MAX_EXPIRES_IN = 90L * 86_400
    private const val AVATARS = "https://cdn.discordapp.com/"
    private val neededScopes = setOf("identify", "sdk.social_layer_presence")
    private val scope = Regex("[a-z0-9._]{1,64}")

    fun grant(
        grant: DiscordGrant,
        now: Long,
    ): ByteArray =
        PairingMessages
            .message(GRANT)
            .put("access", grant.accessToken)
            .put("refresh", grant.refreshToken)
            .put("expiresIn", grant.expiresAtEpochSeconds - now)
            .put("scopes", grant.scopes.joinToString(" "))
            .toString()
            .encodeToByteArray()

    /** Whether [bytes] is a grant, usable or not. */
    fun isGrant(bytes: ByteArray): Boolean = read(bytes, GRANT) != null

    /** The grant in [bytes], with its expiry counted from [now], or null if it's not a usable one. */
    fun readGrant(
        bytes: ByteArray,
        now: Long,
    ): DiscordGrant? =
        try {
            read(bytes, GRANT)?.let { json ->
                val access = (json.get("access") as? String)?.takeIf(::isToken)
                val refresh = (json.get("refresh") as? String)?.takeIf(::isToken)
                val expiresIn = (json.get("expiresIn") as? Number)?.takeIf { it is Int || it is Long }?.toLong()
                val scopes =
                    (json.get("scopes") as? String)
                        ?.takeIf { it.length <= MAX_SCOPES }
                        ?.split(' ')
                        ?.filter { it.isNotEmpty() }
                        ?.toSet()
                        ?.takeIf { all -> all.all(scope::matches) && all.containsAll(neededScopes) }
                if (access == null || refresh == null || scopes == null) return@let null
                if (expiresIn == null || expiresIn !in 1..MAX_EXPIRES_IN) return@let null
                DiscordGrant(access, refresh, now + expiresIn, scopes)
            }
        } catch (_: JSONException) {
            null
        }

    fun grantResult(result: DiscordGrantResult): ByteArray {
        val json = PairingMessages.message(RESULT)
        when (result) {
            is DiscordGrantResult.Saved -> {
                val user =
                    JSONObject()
                        .put("id", result.profile.id)
                        .put("username", result.profile.username)
                        .put("displayName", result.profile.displayName)
                        .put("avatarUrl", result.profile.avatarUrl)
                json.put("result", "saved").put("user", user)
            }

            DiscordGrantResult.Refused -> {
                json.put("result", "refused")
            }

            DiscordGrantResult.Failed -> {
                json.put("result", "failed")
            }
        }
        return json.toString().encodeToByteArray()
    }

    /** The TV's answer, or null if [bytes] isn't a well-formed one. */
    fun readGrantResult(bytes: ByteArray): DiscordGrantResult? =
        try {
            read(bytes, RESULT)?.let { json ->
                when (json.optString("result")) {
                    "saved" -> readProfile(json.getJSONObject("user"))?.let(DiscordGrantResult::Saved)
                    "refused" -> DiscordGrantResult.Refused
                    "failed" -> DiscordGrantResult.Failed
                    else -> null
                }
            }
        } catch (_: JSONException) {
            null
        }

    fun disconnect(): ByteArray = PairingMessages.message(DISCONNECT).toString().encodeToByteArray()

    fun isDisconnect(bytes: ByteArray): Boolean = read(bytes, DISCONNECT) != null

    fun disconnected(): ByteArray = PairingMessages.message(DISCONNECTED).toString().encodeToByteArray()

    fun isDisconnected(bytes: ByteArray): Boolean = read(bytes, DISCONNECTED) != null

    private fun readProfile(user: JSONObject): DiscordProfile? {
        val id = (user.get("id") as? String)?.takeIf { it.length in 1..MAX_ID_DIGITS && it.all { c -> c in '0'..'9' } }
        val username = (user.get("username") as? String)?.takeIf(::isName)
        val displayName = (user.get("displayName") as? String)?.takeIf(::isName)
        val avatar =
            (user.get("avatarUrl") as? String)?.takeIf { url ->
                url.startsWith(AVATARS) && url.length <= MAX_URL && url.all { it.code in 0x21..0x7e }
            }
        return if (id == null || username == null || displayName == null ||
            avatar == null
        ) {
            null
        } else {
            DiscordProfile(id, username, displayName, avatar)
        }
    }

    // Control characters, and invisible ones such as right-to-left overrides that could disguise a name on screen.
    private fun isName(name: String) =
        name.length in 1..MAX_NAME && name.none { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }

    private fun isToken(token: String) = token.length in 1..MAX_TOKEN && token.all { it.code in 0x21..0x7e }

    private fun read(
        bytes: ByteArray,
        type: String,
    ) = if (bytes.size > MAX_MESSAGE) null else PairingMessages.read(bytes, type)
}

/**
 * The TV's side, once a phone sent [request], a grant: asks Discord who it belongs to, keeps it in place of any it had,
 * and tells the phone what it did and for whom.
 */
internal suspend fun serveDiscordGrant(
    channel: PairingChannel,
    request: ByteArray,
    discord: DiscordOnTv,
) {
    val grant = DiscordLinkMessages.readGrant(request, discord.now())
    val result =
        if (grant == null) {
            DiscordGrantResult.Refused
        } else {
            when (val checked = discord.check(grant)) {
                is DiscordAuthResult.Success -> {
                    val saved = discordAccountWrites.withLock { discord.store.saveDiscordAccount(DiscordTvAccount(checked.value, grant)) }
                    if (saved) DiscordGrantResult.Saved(checked.value) else DiscordGrantResult.Failed
                }

                is DiscordAuthResult.Failure -> {
                    val error = checked.error
                    val refused = error == DiscordAuthError.SignedOut || (error is DiscordAuthError.Http && error.statusCode in 400..499)
                    if (refused) DiscordGrantResult.Refused else DiscordGrantResult.Failed
                }
            }
        }
    AppLog.i(TAG, "A paired phone sent a Discord grant: ${result.javaClass.simpleName}")
    channel.send(DiscordLinkMessages.grantResult(result))
}

/**
 * The TV's side of Disconnect: clears the status, revokes the grant with Discord and deletes it. The grant is deleted
 * even when Discord can't be reached to revoke it.
 */
internal suspend fun serveDiscordDisconnect(
    channel: PairingChannel,
    discord: DiscordOnTv,
) {
    discord.clearStatus()
    val account = discordAccountWrites.withLock { discord.store.readDiscordAccount().also { discord.store.clearDiscordAccount() } }
    if (account != null && discord.revoke(account.grant) is DiscordAuthResult.Failure) {
        AppLog.w(TAG, "Couldn't revoke the Discord grant; it's deleted from this TV all the same")
    }
    AppLog.i(TAG, "A paired phone disconnected Discord")
    channel.send(DiscordLinkMessages.disconnected())
}

/**
 * The phone's side, on a [channel] from [reconnectToTv]: sends [grant] to the TV and gives its answer. [now] is the
 * phone's clock. Throws [PairingException] if the TV doesn't answer or answers with something malformed. Closes
 * [channel].
 */
internal suspend fun sendDiscordGrant(
    channel: PairingChannel,
    grant: DiscordGrant,
    io: CoroutineDispatcher = Dispatchers.IO,
    now: () -> Long,
): DiscordGrantResult =
    withContext(io) {
        channel.use {
            it.send(DiscordLinkMessages.grant(grant, now()))
            DiscordLinkMessages.readGrantResult(it.receive(GRANT_ANSWER_MILLIS)) ?: throw PairingException("Unexpected answer from the TV")
        }
    }

/** The phone's side of Disconnect, on a [channel] from [reconnectToTv]. Throws [PairingException] if the TV doesn't confirm. */
internal suspend fun sendDiscordDisconnect(
    channel: PairingChannel,
    io: CoroutineDispatcher = Dispatchers.IO,
) {
    withContext(io) {
        channel.use {
            it.send(DiscordLinkMessages.disconnect())
            if (!DiscordLinkMessages.isDisconnected(
                    it.receive(GRANT_ANSWER_MILLIS),
                )
            ) {
                throw PairingException("Unexpected answer from the TV")
            }
        }
    }
}

// The TV asks Discord before it answers, and Discord's calls can take up to 30 seconds.
private const val GRANT_ANSWER_MILLIS = 35_000
