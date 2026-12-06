package ani.saikou.neo.shared.pairing

import ani.saikou.neo.shared.account.MalAccount
import ani.saikou.neo.shared.account.MalAccountStore
import ani.saikou.neo.shared.account.MalProfile
import ani.saikou.neo.shared.account.MalToken
import ani.saikou.neo.shared.log.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

private const val TAG = "Pairing"

/** What a TV did with a MyAnimeList sign-in a phone sent it. */
public enum class MalGrantResult(
    internal val wire: String,
) {
    /** The TV keeps it and refreshes it from now on. */
    SAVED("saved"),

    /** The TV isn't signed in to AniList, so it kept nothing (ADR 0082). */
    SIGNED_OUT("signed-out"),

    /** The sign-in wasn't usable, so the TV kept nothing. */
    REFUSED("refused"),
}

/**
 * The MyAnimeList sign-in a phone sends a TV over the link from ADR 0044 (ADR 0082). After the handshake the phone sends
 * `{"v":1,"type":"mal-grant","access":"<token>","refresh":"<token>","expiresIn":<s>,"user":{"id":<n>,"name":"<name>"}}`
 * and the TV answers `{"v":1,"type":"mal-grant-result","result":"saved"|"signed-out"|"refused"}`. `expiresIn` is the
 * seconds the access token has left by the phone's clock, so the TV counts from its own clock. Tokens are 1 to 4,096
 * printable ASCII characters without spaces, `expiresIn` is 1 second to 90 days, the user ID is a positive whole number
 * and the name is 1 to 64 characters without control characters. Anything else is refused whole.
 */
internal object MalGrantMessages {
    private const val GRANT = "mal-grant"
    private const val RESULT = "mal-grant-result"
    private const val MAX_MESSAGE = 16_384
    private const val MAX_TOKEN = 4_096
    private const val MAX_NAME = 64
    private const val MAX_EXPIRES_IN = 90L * 86_400

    fun grant(
        account: MalAccount,
        now: Long,
    ): ByteArray =
        PairingMessages
            .message(GRANT)
            .put("access", account.token.accessToken)
            .put("refresh", account.token.refreshToken)
            .put("expiresIn", account.token.expiresAtEpochSeconds - now)
            .put("user", JSONObject().put("id", account.profile.id).put("name", account.profile.name))
            .toString()
            .encodeToByteArray()

    /** Whether [bytes] is a sign-in, usable or not. */
    fun isGrant(bytes: ByteArray): Boolean = read(bytes, GRANT) != null

    /** The sign-in in [bytes], with its expiry counted from [now], or null if it's not a usable one. */
    fun readGrant(
        bytes: ByteArray,
        now: Long,
    ): MalAccount? =
        try {
            read(bytes, GRANT)?.let { json ->
                val access = json.getString("access").takeIf(::isToken)
                val refresh = json.getString("refresh").takeIf(::isToken)
                val expiresIn = (json.get("expiresIn") as? Number)?.takeIf { it is Int || it is Long }?.toLong()
                val user = json.getJSONObject("user")
                val id = (user.get("id") as? Number)?.takeIf { it is Int || it is Long }?.toLong()
                val name = user.getString("name").takeIf { it.length in 1..MAX_NAME && it.none(Char::isISOControl) }
                if (access == null || refresh == null || name == null || id == null || id <= 0) return@let null
                if (expiresIn == null || expiresIn !in 1..MAX_EXPIRES_IN) return@let null
                MalAccount(MalProfile(id, name), MalToken(access, refresh, now + expiresIn))
            }
        } catch (_: JSONException) {
            null
        }

    fun result(result: MalGrantResult): ByteArray =
        PairingMessages
            .message(RESULT)
            .put("result", result.wire)
            .toString()
            .encodeToByteArray()

    /** The TV's answer, or null if [bytes] isn't one. */
    fun readResult(bytes: ByteArray): MalGrantResult? =
        read(bytes, RESULT)?.optString("result")?.let { wire -> MalGrantResult.entries.firstOrNull { it.wire == wire } }

    private fun isToken(token: String) = token.length in 1..MAX_TOKEN && token.all { it.code in 0x21..0x7e }

    private fun read(
        bytes: ByteArray,
        type: String,
    ) = if (bytes.size > MAX_MESSAGE) null else PairingMessages.read(bytes, type)
}

/**
 * The TV's side, once a phone sent [request], a sign-in: keeps it in [store] when the TV is [signedIn] to AniList and
 * the sign-in is usable, replacing any it had, and tells the phone what it did.
 */
internal fun serveMalGrant(
    channel: PairingChannel,
    request: ByteArray,
    signedIn: () -> Boolean,
    store: MalAccountStore,
    now: () -> Long,
) {
    val account = MalGrantMessages.readGrant(request, now())
    val result =
        when {
            !signedIn() -> MalGrantResult.SIGNED_OUT
            account == null -> MalGrantResult.REFUSED
            else -> MalGrantResult.SAVED.also { store.saveMalAccount(account) }
        }
    AppLog.i(TAG, "A paired phone sent a MyAnimeList sign-in: ${result.wire}")
    channel.send(MalGrantMessages.result(result))
}

/**
 * The phone's side, on a [channel] from [reconnectToTv]: sends [account] to the TV and gives its answer. [now] is the
 * phone's clock. Throws [PairingException] if the TV doesn't answer. Closes [channel].
 */
internal suspend fun sendMalGrant(
    channel: PairingChannel,
    account: MalAccount,
    now: () -> Long,
): MalGrantResult =
    withContext(Dispatchers.IO) {
        channel.use {
            it.send(MalGrantMessages.grant(account, now()))
            MalGrantMessages.readResult(it.receive(ANSWER_MILLIS)) ?: throw PairingException("Unexpected answer from the TV")
        }
    }

private const val ANSWER_MILLIS = 3_000
