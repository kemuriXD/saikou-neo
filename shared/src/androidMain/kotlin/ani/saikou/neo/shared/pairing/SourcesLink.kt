package ani.saikou.neo.shared.pairing

import ani.saikou.neo.shared.log.AppLog
import ani.saikou.neo.shared.sources.OfferResult
import ani.saikou.neo.shared.sources.PickedSources
import ani.saikou.neo.shared.sources.SourcesOnTv
import ani.saikou.neo.shared.sources.TvSources
import ani.saikou.neo.shared.sources.size
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TAG = "Pairing"

/**
 * Send a source to a paired TV over the link from ADR 0044, without a code (#773, ADR 0097). Each step is a connection
 * of its own, so nothing is held open while the user picks:
 *
 * - The phone sends `{"v":1,"type":"get-tv-sources"}`, and the TV answers with the `tv-sources` message of
 *   [SourcesMessages].
 * - Later, the phone sends its picks as the `sources` message of [SourcesMessages]. The TV answers `sources-received`
 *   once they're on its screen with Install and Cancel, `{"v":1,"type":"sources-busy"}` when it can't show them now, or
 *   a stop message with `refused` when they fail its checks, the same ones as for picks sent to its board.
 *
 * There's no check code: the handshake proved both devices hold the keys they saved when they paired. The TV still
 * installs nothing until Install is pressed on it. A TV from before this closes the connection without an answer.
 */
internal object SourcesLinkMessages {
    private const val GET = "get-tv-sources"
    private const val BUSY = "sources-busy"
    private const val MAX_SMALL = 256

    fun getTvSources(): ByteArray = PairingMessages.message(GET).toString().encodeToByteArray()

    fun isGetTvSources(bytes: ByteArray): Boolean = isSmall(bytes, GET)

    fun busy(): ByteArray = PairingMessages.message(BUSY).toString().encodeToByteArray()

    fun isBusy(bytes: ByteArray): Boolean = isSmall(bytes, BUSY)

    private fun isSmall(
        bytes: ByteArray,
        type: String,
    ) = bytes.size <= MAX_SMALL && PairingMessages.read(bytes, type) != null
}

/** The TV's side of asking: tells the phone what [sources] has. */
internal suspend fun serveTvSources(
    channel: PairingChannel,
    sources: SourcesOnTv,
) = channel.send(SourcesMessages.tvSources(sources.has()))

/** The TV's side of [request], a phone's picks: checks them, puts them on screen and tells the phone how that went. */
internal suspend fun servePicked(
    reached: ReachedPhone,
    request: ByteArray,
    sources: SourcesOnTv,
) {
    val picked = SourcesMessages.readPicked(request)
    val answer =
        when {
            picked == null -> PairingMessages.stopped(PairingStop.Refused)
            sources.offer(reached.phone, picked) -> SourcesMessages.received()
            else -> SourcesLinkMessages.busy()
        }
    AppLog.i(TAG, "A paired phone sent ${picked?.size ?: "unusable"} sources")
    reached.channel.send(answer)
}

/**
 * The phone's side, on a [channel] from [reconnectToTv]: asks what the TV has. Throws [PairingException] if it doesn't
 * say, as a TV from before #773 doesn't. Closes [channel].
 */
internal suspend fun askTvSources(
    channel: PairingChannel,
    io: CoroutineDispatcher = Dispatchers.IO,
): TvSources =
    withContext(io) {
        channel.use {
            it.send(SourcesLinkMessages.getTvSources())
            SourcesMessages.readTvSources(it.receive(ANSWER_MILLIS)) ?: throw PairingException("Unexpected answer from the TV")
        }
    }

/**
 * The phone's side, on a [channel] from [reconnectToTv]: sends [picked] and gives what the TV did with it. Picks too
 * long for one message count as refused. Throws
 * [PairingException] if the TV doesn't answer. Closes [channel].
 */
internal suspend fun offerSources(
    channel: PairingChannel,
    picked: PickedSources,
    io: CoroutineDispatcher = Dispatchers.IO,
): OfferResult =
    withContext(io) {
        channel.use {
            val message =
                try {
                    SourcesMessages.picked(picked)
                } catch (_: PairingException) {
                    return@withContext OfferResult.Refused
                }
            it.send(message)
            val answer = it.receive(ANSWER_MILLIS)
            when {
                SourcesMessages.isReceived(answer) -> OfferResult.Taken
                SourcesLinkMessages.isBusy(answer) -> OfferResult.Busy
                PairingMessages.readStopped(answer) == PairingStop.Refused -> OfferResult.Refused
                else -> throw PairingException("Unexpected answer from the TV")
            }
        }
    }

// The TV answers from what it already knows, but just after it opens it may still be reading its sources.
private const val ANSWER_MILLIS = 5_000
