package ani.saikou.neo.shared.pairing

import kotlin.io.encoding.Base64

/**
 * What the TV's QR code tells the phone: where the TV listens and the key and session ID pairing uses (ADR 0004).
 *
 * The QR code holds this text, with the fields in this order:
 *
 * `saikouneo://pair?v=1&host=<IPv4>&port=<port>&key=<public key>&session=<session ID>`
 *
 * - `host` is the TV's private or link-local IPv4 address in dotted form (10/8, 172.16/12, 192.168/16, 169.254/16).
 *   Names and public addresses are refused, so a QR code can't send the phone off the local network.
 * - `port` is 1 to 65,535.
 * - `key` is the TV's 65-byte uncompressed P-256 public key, and `session` its 32-byte session ID, both in URL-safe
 *   Base64 without padding.
 *
 * `v` is the pairing format ([PAIRING_FORMAT]). A code with another format is read by `v` alone, so the phone can say
 * which device to update (#611). On its own format, the phone refuses a code with any field missing, repeated or extra.
 */
public class PairingInvite(
    public val host: String,
    public val port: Int,
    public val publicKey: ByteArray,
    public val sessionId: ByteArray,
) {
    /** The text the TV puts in its QR code. */
    public fun toQrText(): String =
        "$PREFIX$VERSION&host=$host&port=$port&key=${base64.encode(publicKey)}&session=${base64.encode(sessionId)}"

    override fun equals(other: Any?): Boolean =
        other is PairingInvite &&
            host == other.host &&
            port == other.port &&
            publicKey.contentEquals(other.publicKey) &&
            sessionId.contentEquals(other.sessionId)

    override fun hashCode(): Int = ((host.hashCode() * 31 + port) * 31 + publicKey.contentHashCode()) * 31 + sessionId.contentHashCode()

    override fun toString(): String = "PairingInvite($host:$port)"

    public companion object {
        private const val PREFIX = "saikouneo://pair?v="
        private val FIELDS = setOf("v", "host", "port", "key", "session")

        /** The invite in a scanned QR code, or null if the code is anything else. */
        public fun parse(text: String): PairingInvite? = (read(text) as? ScannedCode.Invite)?.invite

        /** What a scanned QR code is to a phone on [format]: an invite, a TV on another format, or not ours. */
        public fun read(
            text: String,
            format: Int = PAIRING_FORMAT,
        ): ScannedCode {
            if (!text.startsWith(PREFIX)) return ScannedCode.NotOurs
            val theirs = readFormat(text.removePrefix(PREFIX).substringBefore('&')) ?: return ScannedCode.NotOurs
            outdatedSide(theirs, format)?.let { return ScannedCode.WrongFormat(it) }
            val pairs = text.substringAfter('?').split('&').map { it.substringBefore('=', "") to it.substringAfter('=', "") }
            val fields = pairs.toMap()
            if (pairs.size != FIELDS.size || fields.keys != FIELDS) return ScannedCode.NotOurs
            val port = fields.getValue("port").toIntOrNull() ?: return ScannedCode.NotOurs
            return checked(fields.getValue("host"), port, fields.getValue("key"), fields.getValue("session"))
                ?.let(ScannedCode::Invite) ?: ScannedCode.NotOurs
        }

        /** The invite from fields as the QR code writes them, or null if any of them is wrong. */
        internal fun checked(
            host: String,
            port: Int,
            key: String,
            session: String,
        ): PairingInvite? {
            if (!isLocalIpv4(host) || port !in 1..65_535) return null
            val publicKey = decode(key)?.takeIf { it.size == PUBLIC_KEY_SIZE && it[0] == UNCOMPRESSED } ?: return null
            val sessionId = decode(session)?.takeIf { it.size == PAIRING_SESSION_ID_BYTES } ?: return null
            return PairingInvite(host, port, publicKey, sessionId)
        }

        internal const val VERSION = "$PAIRING_FORMAT"
        internal val base64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

        private fun decode(value: String): ByteArray? =
            try {
                base64.decode(value)
            } catch (_: IllegalArgumentException) {
                null
            }

        /** Dotted decimal with no leading zeros, in a private or link-local range. */
        internal fun isLocalIpv4(host: String): Boolean {
            val parts = host.split('.')
            if (parts.size != 4) return false
            val octets =
                parts.map { part ->
                    if (part.isEmpty() || part.length > 3 || !part.all { it in '0'..'9' }) return false
                    if (part.length > 1 && part[0] == '0') return false
                    part.toInt().takeIf { it <= 255 } ?: return false
                }
            val (a, b) = octets
            return a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168) || (a == 169 && b == 254)
        }

        private const val PUBLIC_KEY_SIZE = 65
        private const val UNCOMPRESSED: Byte = 0x04
        private const val PAIRING_SESSION_ID_BYTES = 32
    }
}

/** What a scanned QR code turned out to be. */
public sealed interface ScannedCode {
    public data class Invite(
        val invite: PairingInvite,
    ) : ScannedCode

    /** A TV's code on another pairing format: the [outdated] side needs an update. */
    public data class WrongFormat(
        val outdated: OutdatedSide,
    ) : ScannedCode

    /** Any other QR code. */
    public data object NotOurs : ScannedCode
}
