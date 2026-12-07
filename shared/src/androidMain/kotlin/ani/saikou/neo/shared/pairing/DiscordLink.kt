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
import kotlinx.coroutines.NonCancellable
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
 * The phone didn't reach the TV, so the grant never left it. [reason] says why: [TvForgotPhoneException],
 * [PairingFormatException], another [PairingException], or the Keystore or network failing.
 */
public class DiscordGrantNotSentException(
    public val reason: Exception,
) : PairingException("The TV wasn't reached: ${reason.message}", reason)

/**
 * What the TV needs for Discord on the link: where it keeps the grant, [check] to ask Discord who a grant belongs to,
 * [revoke] to end one, and [clearStatus] to take down the status it shows with a grant (#431).
 */
public class DiscordOnTv(
    internal val store: DiscordAccountStore,
    internal val check: suspend (DiscordGrant) -> DiscordAuthResult<DiscordProfile>,
    internal val revoke: suspend (clientId: String, DiscordGrant) -> DiscordAuthResult<Unit>,
    internal val clearStatus: suspend (clientId: String, DiscordGrant) -> Unit,
    internal val now: () -> Long,
)

/**
 * Discord on the link from ADR 0044 (ADR 0045). To connect, the phone sends
 * `{"v":1,"type":"discord-grant","client":"<app ID>","access":"<token>","refresh":"<token>","expiresIn":<s>,
 * "scopes":"<scope> ..."}` and
 * the TV answers `{"v":1,"type":"discord-grant-result","result":"saved"|"refused"|"failed","user":{...}}`, with `user`
 * (`id`, `username`, `displayName`, `avatarUrl`) only when saved. To disconnect, the phone sends
 * `{"v":1,"type":"discord-disconnect"}` and the TV answers `{"v":1,"type":"discord-disconnected"}`. `expiresIn` is the
 * seconds the access token has left by the phone's clock, so the TV counts from its own. `client` is the Discord app the
 * phone's build signs in with (stable or preview), a whole number of up to 20 digits, which the TV needs to refresh and
 * revoke the grant. Tokens are 1 to 4,096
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
        clientId: String,
        grant: DiscordGrant,
        now: Long,
    ): ByteArray =
        PairingMessages
            .message(GRANT)
            .put("client", clientId)
            .put("access", grant.accessToken)
            .put("refresh", grant.refreshToken)
            .put("expiresIn", grant.expiresAtEpochSeconds - now)
            .put("scopes", grant.scopes.joinToString(" "))
            .toString()
            .encodeToByteArray()

    /** Whether [bytes] is a grant, usable or not. */
    fun isGrant(bytes: ByteArray): Boolean = read(bytes, GRANT) != null

    /** The client ID and grant in [bytes], with its expiry counted from [now], or null if it's not a usable one. */
    fun readGrant(
        bytes: ByteArray,
        now: Long,
    ): Pair<String, DiscordGrant>? =
        try {
            read(bytes, GRANT)?.let { json ->
                val client = (json.get("client") as? String)?.takeIf(::isSnowflake)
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
                if (client == null || access == null || refresh == null || scopes == null) return@let null
                if (expiresIn == null || expiresIn !in 1..MAX_EXPIRES_IN) return@let null
                client to DiscordGrant(access, refresh, now + expiresIn, scopes)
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
        val id = (user.get("id") as? String)?.takeIf(::isSnowflake)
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

    /** [profile] with control and text-direction characters taken out of its names, so it can be kept and shown. */
    fun cleaned(profile: DiscordProfile): DiscordProfile {
        val username =
            profile.username
                .filterNot(::isHidden)
                .take(MAX_NAME)
                .ifEmpty { profile.id }
        return profile.copy(
            username = username,
            displayName =
                profile.displayName
                    .filterNot(::isHidden)
                    .take(MAX_NAME)
                    .ifEmpty { username },
        )
    }

    private fun isSnowflake(id: String) = id.length in 1..MAX_ID_DIGITS && id.all { it in '0'..'9' }

    private fun isName(name: String) = name.length in 1..MAX_NAME && name.none(::isHidden)

    // Control characters, and the ones that flip text direction, which could disguise a name on screen. Joiners stay, as
    // emoji need them.
    private fun isHidden(char: Char) =
        char.isISOControl() || char in '\u202A'..'\u202E' || char in '\u2066'..'\u2069' || char == '\u200E' ||
            char == '\u200F' || char == '\u061C'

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
    val (clientId, grant) = DiscordLinkMessages.readGrant(request, discord.now()) ?: (null to null)
    val generation = discordAccountWrites.withLock { discordGeneration }
    var replaced: DiscordTvAccount? = null
    val result =
        if (clientId == null || grant == null) {
            DiscordGrantResult.Refused
        } else {
            when (val checked = discord.check(grant)) {
                is DiscordAuthResult.Success -> {
                    val profile = DiscordLinkMessages.cleaned(checked.value)
                    val saved =
                        discordAccountWrites.withLock {
                            // A Disconnect since this grant arrived wins: the person's last word was to disconnect.
                            if (discordGeneration != generation) return@withLock false
                            val old = discord.store.readDiscordAccount()
                            discord.store.saveDiscordAccount(DiscordTvAccount(profile, grant, clientId)).also { saved ->
                                discordGeneration++
                                // Another Discord user's grant would stay live with Discord, with nothing left to end it.
                                if (saved && old != null && old.profile.id != profile.id) replaced = old
                            }
                        }
                    if (saved) {
                        DiscordGrantResult.Saved(profile)
                    } else {
                        revokeQuietly(discord, clientId, grant)
                        DiscordGrantResult.Failed
                    }
                }

                is DiscordAuthResult.Failure -> {
                    val error = checked.error
                    val refused = error == DiscordAuthError.SignedOut || (error is DiscordAuthError.Http && error.statusCode in 400..499)
                    if (refused) DiscordGrantResult.Refused else DiscordGrantResult.Failed
                }
            }
        }
    replaced?.let { revokeQuietly(discord, it.clientId, it.grant) }
    AppLog.i(TAG, "A paired phone sent a Discord grant: ${result.javaClass.simpleName}")
    channel.send(DiscordLinkMessages.grantResult(result))
}

/** The TV's side of Disconnect from a phone: [disconnectDiscord], then says it's done. */
internal suspend fun serveDiscordDisconnect(
    channel: PairingChannel,
    discord: DiscordOnTv,
) {
    disconnectDiscord(discord)
    AppLog.i(TAG, "A paired phone disconnected Discord")
    channel.send(DiscordLinkMessages.disconnected())
}

/**
 * Disconnect, from a phone or the TV's Settings: deletes the grant, then clears the status with it and revokes it with
 * Discord. The grant is gone from the TV even when Discord can't be reached, and a grant a phone sent meanwhile loses.
 */
internal suspend fun disconnectDiscord(discord: DiscordOnTv) {
    val account =
        discordAccountWrites.withLock {
            discordGeneration++
            discord.store.readDiscordAccount().also { discord.store.clearDiscordAccount() }
        }
    // The grant has left the TV, so Discord must end it too, even if whoever asked stops waiting.
    if (account != null) {
        withContext(NonCancellable) {
            discord.clearStatus(account.clientId, account.grant)
            revokeQuietly(discord, account.clientId, account.grant)
        }
    }
}

private suspend fun revokeQuietly(
    discord: DiscordOnTv,
    clientId: String,
    grant: DiscordGrant,
) {
    if (discord.revoke(
            clientId,
            grant,
        ) is DiscordAuthResult.Failure
    ) {
        AppLog.w(TAG, "Couldn't revoke a Discord grant; this TV keeps nothing of it")
    }
}

/** Counts the TV's Discord saves and Disconnects, under [discordAccountWrites], so a grant checked meanwhile can tell. */
private var discordGeneration = 0L

/**
 * The phone's side, on a [channel] from [reconnectToTv]: sends [grant], issued to the Discord app [clientId], to the TV and gives its answer. [now] is the
 * phone's clock. Throws [PairingException] if the TV doesn't answer or answers with something malformed. Closes
 * [channel].
 */
internal suspend fun sendDiscordGrant(
    channel: PairingChannel,
    clientId: String,
    grant: DiscordGrant,
    io: CoroutineDispatcher = Dispatchers.IO,
    now: () -> Long,
): DiscordGrantResult =
    withContext(io) {
        channel.use {
            it.send(DiscordLinkMessages.grant(clientId, grant, now()))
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

// The TV asks Discord before it answers. It gives each phone's connection [DISCORD_SESSION_MILLIS].
private const val GRANT_ANSWER_MILLIS = 30_000

/** How long the TV keeps a phone's connection open, so Discord's calls fit in it. */
internal const val DISCORD_SESSION_MILLIS = 30_000L
