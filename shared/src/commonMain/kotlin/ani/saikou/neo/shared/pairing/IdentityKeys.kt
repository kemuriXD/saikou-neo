package ani.saikou.neo.shared.pairing

import ani.saikou.neo.shared.account.AniListToken

/**
 * A device's long-term identity key, the public half: a 65-byte uncompressed P-256 point (ADR 0044). The private half
 * stays in the device's Keystore. Phone and TV swap these when they pair, so they can recognise each other later.
 */
public class IdentityKey(
    bytes: ByteArray,
) {
    private val value = bytes.copyOf()

    /** A copy of the key's bytes. */
    public val bytes: ByteArray get() = value.copyOf()

    override fun equals(other: Any?): Boolean = other is IdentityKey && value.contentEquals(other.value)

    override fun hashCode(): Int = value.contentHashCode()

    override fun toString(): String = "IdentityKey(${value.size} bytes)"
}

/** Who a device is: an ID made once and kept, a name to show, and its identity key. */
public data class DeviceIdentity(
    val id: String,
    val name: String,
    val key: IdentityKey,
)

/** What the phone sends once It matches: the account, and the phone's identity when it has one. */
public data class PhoneAccount(
    val token: AniListToken,
    val phone: DeviceIdentity?,
)

/** A phone the TV paired with, in the TV's list of paired phones. */
public data class PairedPhone(
    val id: String,
    val name: String,
    val key: IdentityKey,
    val pairedAtEpochSeconds: Long,
)

/** Where the TV keeps its paired phones. Calls block, so make them off the main thread. */
public interface PairedPhoneStore {
    public fun readPhones(): List<PairedPhone>

    public fun savePhones(phones: List<PairedPhone>)
}
