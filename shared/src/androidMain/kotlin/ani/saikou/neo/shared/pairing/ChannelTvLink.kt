package ani.saikou.neo.shared.pairing

import android.util.Base64
import ani.saikou.neo.shared.account.AniListToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

/**
 * The messages sent over a [PairingChannel] once both screens show the check code. All are JSON, sealed by the
 * channel like any other message:
 *
 * - Phone to TV, only after It matches: `{"v":1,"type":"account","token":"<AniList token>","expires":<epoch seconds>,
 *   "phone":{"id":"<phone ID>","name":"<phone name>","key":"<identity key>"}}`
 * - TV to phone once it's signed in: `{"v":1,"type":"signed-in","id":"<TV ID>","name":"<TV name>","key":"<identity key>"}`.
 *   The ID stays the same each time that TV pairs. IDs and names are 1 to 64 characters.
 *
 * The identity step (ADR 0044): `phone` and `key` carry each device's long-term identity key, made once and kept in
 * Android Keystore, so the two can recognise each other later without pairing again. A key is standard base64 of the
 * 65-byte uncompressed P-256 point (`0x04 || X || Y`) and must be on the curve. They travel only inside this
 * encrypted channel, after the user confirmed the check code, so each side knows the key came from the device it
 * paired with. The phone saves the TV's key with its entry in Your TVs; the TV saves the phone's ID, name and key in
 * its paired phones, up to 16; pairing one more drops the one that paired longest ago. Pairing again with the same ID
 * and key updates the saved name. A saved entry with a key is never replaced by one with another key or none
 * ([mayReplaceSaved]): IDs aren't secret, so an ID alone proves nothing. Remove the old entry to pair a device that
 * lost its key. An app from before identity keys leaves `phone` or `key` out, and pairing still works with nothing
 * saved. One that's there but malformed makes the whole message unusable. The saved keys are what the reconnect
 * handshake in [ReconnectProtocol] checks.
 * - Either way, when one side stops pairing (#414): `{"v":1,"type":"stopped","reason":"<reason>"}`, then it closes the
 *   connection. The reason is `no-match` (It doesn't match on the phone), `cancelled` (closed or cancelled on either
 *   side), `refused` (AniList didn't accept the account, or the TV couldn't use the picks, TV to phone) or
 *   `timed-out` (the TV stopped waiting, TV to
 *   phone). A connection that closes without one was lost. Anything else from the TV means it didn't sign in.
 *
 * Add from my phone uses the same connection with its own messages, listed in [SourcesMessages].
 */
public object PairingMessages {
    private const val VERSION = 1
    private const val MAX_FIELD = 64

    /** The phone's message carrying [token], and [phone], this phone's identity, when it has one. */
    public fun account(
        token: AniListToken,
        phone: DeviceIdentity? = null,
    ): ByteArray =
        message("account")
            .put("token", token.accessToken)
            .put("expires", token.expiresAtEpochSeconds)
            .apply { if (phone != null) put("phone", identity(phone)) }
            .toString()
            .encodeToByteArray()

    /**
     * The account and phone identity in the phone's message, or null if [bytes] isn't one. A phone without an identity
     * is an app from before identity keys, so its account still counts. An identity that's there but malformed isn't.
     */
    public fun readAccount(bytes: ByteArray): PhoneAccount? =
        read(bytes, "account")?.let { json ->
            val token = json.optString("token").takeIf { it.isNotEmpty() } ?: return null
            val expires = json.optLong("expires", 0).takeIf { it > 0 } ?: return null
            val phone = if (json.has("phone")) readIdentity(json.optJSONObject("phone")) ?: return null else null
            PhoneAccount(AniListToken(token, expires), phone)
        }

    /** The TV's answer once it's signed in, with its identity key when it has one. */
    public fun signedIn(reply: PairedTvReply): ByteArray =
        message("signed-in")
            .put("id", reply.id)
            .put("name", reply.name)
            .apply { if (reply.key != null) put("key", encodeKey(reply.key)) }
            .toString()
            .encodeToByteArray()

    /** The TV's answer, or null if [bytes] isn't a valid one. As with [readAccount], a missing key is fine; a bad one isn't. */
    public fun readSignedIn(bytes: ByteArray): PairedTvReply? =
        read(bytes, "signed-in")?.let { json ->
            val id = json.optString("id").takeIf { it.length in 1..MAX_FIELD } ?: return null
            val name = cleanName(json.optString("name")).takeIf { it.length in 1..MAX_FIELD } ?: return null
            val key = if (json.has("key")) readKey(json.optString("key")) ?: return null else null
            PairedTvReply(id, name, key)
        }

    private fun identity(device: DeviceIdentity): JSONObject =
        JSONObject().put("id", device.id).put("name", device.name).put("key", encodeKey(device.key))

    private fun readIdentity(json: JSONObject?): DeviceIdentity? {
        if (json == null) return null
        val id = json.optString("id").takeIf { it.length in 1..MAX_FIELD } ?: return null
        val name = cleanName(json.optString("name")).takeIf { it.length in 1..MAX_FIELD } ?: return null
        val key = readKey(json.optString("key")) ?: return null
        return DeviceIdentity(id, name, key)
    }

    /** Says pairing stopped, and why. */
    public fun stopped(reason: PairingStop): ByteArray =
        message("stopped")
            .put("reason", STOP_REASONS.getValue(reason))
            .toString()
            .encodeToByteArray()

    /** Why the other side stopped, or null if [bytes] isn't a stop message with a known reason. */
    public fun readStopped(bytes: ByteArray): PairingStop? =
        read(bytes, "stopped")?.let { json ->
            val reason = json.optString("reason")
            STOP_REASONS.entries.firstOrNull { it.value == reason }?.key
        }

    private val STOP_REASONS =
        mapOf(
            PairingStop.NoMatch to "no-match",
            PairingStop.Cancelled to "cancelled",
            PairingStop.Refused to "refused",
            PairingStop.TimedOut to "timed-out",
        )

    /**
     * A device's name as the other side shows it: line breaks, line and paragraph separators and other control
     * characters become spaces, and invisible format characters such as direction overrides go, so a name can't break
     * or reorder the screen around it.
     */
    private fun cleanName(name: String): String =
        name
            .map { if (Character.getType(it).toByte() in BREAKS) ' ' else it }
            .filterNot { Character.getType(it) == Character.FORMAT.toInt() }
            .joinToString("")
            .split(' ')
            .filter { it.isNotEmpty() }
            .joinToString(" ")

    private val BREAKS = setOf(Character.CONTROL, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR)

    internal fun message(type: String): JSONObject = JSONObject().put("v", VERSION).put("type", type)

    internal fun read(
        bytes: ByteArray,
        type: String,
    ): JSONObject? {
        val text = bytes.decodeToString()
        // The parser recurses, so deep nesting from the other side could overflow the stack and crash the app. It also
        // takes single quotes and comments, so a scan for strings can be fooled: every bracket counts, even in a string.
        if (text.count { it == '{' || it == '[' } > MAX_BRACKETS) return null
        return try {
            JSONObject(text).takeIf { it.optInt("v") == VERSION && it.optString("type") == type }
        } catch (_: JSONException) {
            null
        } catch (_: StackOverflowError) {
            null
        }
    }

    // The biggest real message, a TV with 200 sources, has about 203.
    private const val MAX_BRACKETS = 256
}

/** [key] as it's written in messages and stores: standard base64 of its 65 bytes. */
internal fun encodeKey(key: IdentityKey): String = Base64.encodeToString(key.bytes, Base64.NO_WRAP)

/** A key written by [encodeKey], or null unless it's base64 of a 65-byte point on P-256. */
internal fun readKey(text: String): IdentityKey? {
    val bytes =
        try {
            Base64.decode(text, Base64.NO_WRAP)
        } catch (_: IllegalArgumentException) {
            return null
        }
    return if (isP256PublicKey(bytes)) IdentityKey(bytes) else null
}

/**
 * The phone's side of pairing (#249): connects to the TV with [connectToTv]. The account goes over only in
 * [TvLink.sendAccount]. [TvLink.answer] waits up to [answerTimeoutMillis], as long as a TV code lasts; the TV stops
 * waiting well before that and says so.
 */
public suspend fun connectPhoneToTv(
    host: String,
    port: Int,
    publicKey: ByteArray,
    sessionId: ByteArray,
    answerTimeoutMillis: Int = TV_CODE_SECONDS * 1_000,
): TvLink = ChannelTvLink(connectToTv(host, port, publicKey, sessionId), answerTimeoutMillis)

private class ChannelTvLink(
    private val channel: PairingChannel,
    private val answerTimeoutMillis: Int,
) : TvLink {
    override val checkCode: String get() = channel.checkCode

    override suspend fun answer(): TvAnswer =
        withContext(Dispatchers.IO) {
            val bytes = channel.receive(answerTimeoutMillis)
            PairingMessages.readSignedIn(bytes)?.let { TvAnswer.SignedIn(it) }
                ?: PairingMessages.readStopped(bytes)?.let { TvAnswer.Stopped(it) }
                ?: throw PairingException("The TV didn't sign in").also { channel.close() }
        }

    override suspend fun sendAccount(
        token: AniListToken,
        phone: DeviceIdentity?,
    ) = withContext(Dispatchers.IO) { channel.send(PairingMessages.account(token, phone)) }

    override suspend fun stop(reason: PairingStop) = withContext(Dispatchers.IO) { channel.sendStop(reason) }

    override fun close() = channel.close()
}

/** Sends the stop message if the connection is still there, then closes it. */
internal fun PairingChannel.sendStop(reason: PairingStop) {
    try {
        send(PairingMessages.stopped(reason))
    } catch (_: PairingException) {
        // Already gone: the other side sees a lost connection, which is as near as it can get.
    } finally {
        close()
    }
}
