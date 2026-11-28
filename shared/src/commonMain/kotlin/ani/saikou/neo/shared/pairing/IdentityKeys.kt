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

    /** Reads the list, applies [change] and saves the result as one step, so two changes at once can't lose either. */
    public fun updatePhones(change: (List<PairedPhone>) -> List<PairedPhone>)
}

/** The most phones a TV keeps. Pairing one more drops the one that paired longest ago. */
public const val MAX_PAIRED_PHONES: Int = 16

/**
 * Whether pairing with a device that sends [newKey] may replace the saved entry with the same ID, which has [savedKey].
 * Any device that paired once has learned the other side's ID, so an ID alone proves nothing: an entry with a key is
 * only replaced by a pairing that sends the same key. An entry from before identity keys can gain one. Identity keys and
 * IDs never leave the device in a backup, so an honest device keeps its key for as long as it keeps its ID. To pair
 * one that lost both, remove the old entry first.
 */
public fun mayReplaceSaved(
    savedKey: IdentityKey?,
    newKey: IdentityKey?,
): Boolean = savedKey == null || savedKey == newKey

/**
 * [phones] with [phone] added, replacing an entry with its ID, or unchanged when [mayReplaceSaved] says no. The oldest
 * go once there are more than [MAX_PAIRED_PHONES].
 */
internal fun addPairedPhone(
    phones: List<PairedPhone>,
    phone: PairedPhone,
): List<PairedPhone> {
    val saved = phones.firstOrNull { it.id == phone.id }
    if (saved != null && !mayReplaceSaved(saved.key, phone.key)) return phones
    val others = phones.filterNot { it.id == phone.id }.sortedBy { it.pairedAtEpochSeconds }
    return others.takeLast(MAX_PAIRED_PHONES - 1) + phone
}
