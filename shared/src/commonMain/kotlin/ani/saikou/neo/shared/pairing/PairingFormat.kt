package ani.saikou.neo.shared.pairing

/**
 * The pairing format this app speaks (#611). It's the `v` in the QR code and both network adverts, and it picks the
 * first byte of each handshake. A phone and a TV pair only when their formats match. App versions, branches and build
 * types don't matter. Raise it only for a change an older app can't read, and only by one.
 */
public const val PAIRING_FORMAT: Int = 1

/** Which device has the older format, so it's the one to update. */
public enum class OutdatedSide { Phone, Tv }

/** Which side to update when the other side speaks format [theirs] and this one [ours], or null if they match. */
public fun outdatedSide(
    theirs: Int,
    ours: Int,
): OutdatedSide? =
    when {
        theirs > ours -> OutdatedSide.Phone
        theirs < ours -> OutdatedSide.Tv
        else -> null
    }

/** The TV speaks another pairing format, so the [outdated] side needs an update before the two can pair or connect. */
public class PairingFormatException(
    public val outdated: OutdatedSide,
) : PairingException("Update Saikou Neo on the ${if (outdated == OutdatedSide.Phone) "phone" else "TV"}")

/** A format as the QR code and adverts write it: a whole number, 0 or more. Anything else isn't ours. */
internal fun readFormat(text: String?): Int? = text?.takeIf { it.isNotEmpty() && it.length <= 9 && it.all { c -> c in '0'..'9' } }?.toInt()

/** The pairing handshake's first byte for [format]. The reconnect handshake's is one more. Both fit a byte up to 127. */
internal fun pairingHello(format: Int): Byte {
    require(format in 1..MAX_FORMAT) { "Pairing formats run from 1 to $MAX_FORMAT" }
    return (2 * format - 1).toByte()
}

/** The reconnect handshake's first byte for [format]. */
internal fun reconnectHello(format: Int): Byte {
    require(format in 1..MAX_FORMAT) { "Pairing formats run from 1 to $MAX_FORMAT" }
    return (2 * format).toByte()
}

private const val MAX_FORMAT = 127
