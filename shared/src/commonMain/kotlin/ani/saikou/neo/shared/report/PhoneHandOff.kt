package ani.saikou.neo.shared.report

import kotlinx.coroutines.CancellationException

/** What a sent report offers for finishing it on a phone (#560). */
public sealed interface PhoneHandOff {
    /** No paired phone: Pair a phone. */
    public data object NoPhone : PhoneHandOff

    /** Add details on my phone was chosen and the code is being kept. Shows as [Ready]. */
    public data object Handing : PhoneHandOff

    /** A paired phone: Add details on my phone. */
    public data object Ready : PhoneHandOff

    /** The code waits for the paired phones named in [phones]: Finish it on your phone. */
    public data class OnPhone(
        val phones: List<String>,
    ) : PhoneHandOff
}

/** Hands a sent report's code to the paired phones (ADR 0063). */
public interface PhoneHandOffs {
    /** Whether a phone is paired. */
    public suspend fun anyPhone(): Boolean

    /**
     * Keeps [code] and its [secret] for every paired phone, and gives their names. None means no phone is paired and
     * nothing was kept.
     */
    public suspend fun handOff(
        code: String,
        secret: String,
    ): List<String>
}

/** For builds and screens with no paired phones. */
public object NoPhones : PhoneHandOffs {
    override suspend fun anyPhone(): Boolean = false

    override suspend fun handOff(
        code: String,
        secret: String,
    ): List<String> = emptyList()
}

/** What a report just sent as [sent] offers. One without a secret can't take details, so it goes to no phone. */
internal suspend fun PhoneHandOffs.offerFor(sent: SendResult.Sent): PhoneHandOff =
    if (sent.secret != null && anyPhone()) PhoneHandOff.Ready else PhoneHandOff.NoPhone

/** The offer once Add details on my phone handed off [code] and [secret]. If keeping it failed, it's offered again. */
internal suspend fun PhoneHandOffs.handedOff(
    code: String,
    secret: String,
): PhoneHandOff =
    try {
        handOff(code, secret).takeIf { it.isNotEmpty() }?.let { PhoneHandOff.OnPhone(it) } ?: PhoneHandOff.NoPhone
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        PhoneHandOff.Ready
    }
