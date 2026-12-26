package ani.saikou.neo.shared.pairing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.saikou.neo.shared.account.AniListToken
import ani.saikou.neo.shared.log.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Clock

private const val TAG = "Pairing"

/** A pairing step failed: a bad key, a message that didn't decrypt, a broken connection, or a TV that wasn't found. */
public open class PairingException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/** The TV doesn't have this phone in its paired phones any more, and said so with its own key. Pair again to reach it. */
public class TvForgotPhoneException : PairingException("The TV removed this phone")

/** A connected TV, after the handshake. Nothing goes to it until [sendAccount]. */
public interface TvLink {
    /** The 6-digit code both screens show. */
    public val checkCode: String

    /**
     * Waits for the TV's next word: signed in, or stopped and why. Throws [PairingException] if the connection drops
     * or the TV says anything else. [close] ends the wait.
     */
    public suspend fun answer(): TvAnswer

    /** Sends the account, with [phone], this phone's identity, when it has one. The TV's [answer] says how it went. */
    public suspend fun sendAccount(
        token: AniListToken,
        phone: DeviceIdentity?,
    )

    /** Tells the TV why pairing stopped, then drops the connection. */
    public suspend fun stop(reason: PairingStop)

    /** Drops the connection without a word. The TV takes that as a lost connection. */
    public fun close()
}

/**
 * What the TV says once it's signed in: an ID that stays the same across pairings, its name, and its identity key. A
 * TV on an app version from before identity keys sends none.
 */
public data class PairedTvReply(
    val id: String,
    val name: String,
    val key: IdentityKey? = null,
)

/**
 * A TV in Your TVs. [key] is null for a TV paired before identity keys, which has to pair once more (ADR 0044).
 * [signedIn] is what the TV said the last time the phone reached it, and true until then (#602). [removedPhone] is
 * true once the TV said it removed this phone, until they pair again (#428). [renamed] is true once someone gave it a
 * name of their own on this phone, which it keeps when it pairs again (#742).
 */
public data class PairedTv(
    val id: String,
    val name: String,
    val pairedAtEpochSeconds: Long,
    val key: IdentityKey? = null,
    val signedIn: Boolean = true,
    val removedPhone: Boolean = false,
    val renamed: Boolean = false,
) {
    /** The phone can't reach this TV until they pair again (#428). */
    val needsPairing: Boolean get() = key == null || removedPhone
}

/** The longest name a TV in Your TVs can have. */
public const val MAX_TV_NAME: Int = 64

/** Where the phone keeps Your TVs. Calls block, so make them off the main thread. */
public interface PairedTvStore {
    public fun readTvs(): List<PairedTv>

    public fun saveTvs(tvs: List<PairedTv>)
}

/** Other TVs answered on the network, but none is showing the typed code (#601). */
public class WrongTvCodeException : PairingException("No TV is showing that code")

/**
 * Connects to the TV in [request]. A typed code is found with [lookup] first: it throws [WrongTvCodeException] when
 * other TVs answer but none shows the code, and [PairingException] when no TV answers. A TV on another pairing format
 * throws [PairingFormatException] before any connection is made. [connect] makes the encrypted
 * connection (on Android, [connectToTv]), for signing in or sending sources.
 */
public suspend fun <L> connectForPairing(
    request: PairingRequest,
    lookup: suspend (code: String) -> CodeLookup,
    connect: suspend (host: String, port: Int, publicKey: ByteArray, sessionId: ByteArray) -> L,
): L {
    val invite =
        when (request) {
            is PairingRequest.Scanned -> {
                request.invite
            }

            is PairingRequest.Typed -> {
                when (val found = lookup(request.code)) {
                    is CodeLookup.Found -> found.invite
                    CodeLookup.WrongCode -> throw WrongTvCodeException()
                    CodeLookup.NoTv -> throw PairingException("No TV answered on this network")
                    is CodeLookup.WrongFormat -> throw PairingFormatException(found.outdated)
                }
            }

            is PairingRequest.WrongFormat -> {
                throw PairingFormatException(request.outdated)
            }
        }
    return connect(invite.host, invite.port, invite.publicKey, invite.sessionId)
}

/** Where pairing is, screen by screen (3.4 to 3.8). */
public sealed interface PairTvState {
    /** Not pairing. */
    public data object Idle : PairTvState

    /** 3.4 Connecting, until the TV answers. */
    public data object Connecting : PairTvState

    /** 3.5 Check the codes match. [sending] once It matches is tapped, until the TV answers. */
    public data class CheckCode(
        val code: String,
        val sending: Boolean = false,
    ) : PairTvState

    /** 3.6 The TV is signed in and in Your TVs. */
    public data class SignedIn(
        val tvName: String,
    ) : PairTvState

    /** 3.7 Couldn't reach the TV, or it dropped the connection. */
    public data object Unreachable : PairTvState

    /** The typed code: TVs answered, but none is showing it (#601). */
    public data object WrongCode : PairTvState

    /** The TV speaks another pairing format, so the [outdated] side needs an update (#611). */
    public data class WrongFormat(
        val outdated: OutdatedSide,
    ) : PairTvState

    /**
     * 3.8a to 3.8d: pairing stopped at the check code, and why. [PairingStop.NoMatch] is It doesn't match on this
     * phone; the others come from the TV.
     */
    public data class Stopped(
        val reason: PairingStop,
    ) : PairTvState
}

/**
 * Pairs the phone with a TV (#249). [start] connects; the account from [account] goes to the TV only in [confirm],
 * after the user says the check codes match, along with this phone's identity from [identity]. The TV is then saved in
 * Your TVs ([tvs]) with its identity key, replacing any earlier entry for it (ADR 0044). From the check code on, the
 * phone listens to the TV, so a TV that stops pairing shows why straight away (#414).
 */
public class PairTvViewModel(
    private val connect: suspend (PairingRequest) -> TvLink,
    private val account: suspend () -> AniListToken?,
    private val identity: suspend () -> DeviceIdentity?,
    private val store: PairedTvStore,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = { Clock.System.now().epochSeconds },
    private val replyTimeoutMillis: Long = 30_000,
) : ViewModel() {
    private val mutableState = MutableStateFlow<PairTvState>(PairTvState.Idle)
    public val state: StateFlow<PairTvState> = mutableState.asStateFlow()

    private val mutableTvs = MutableStateFlow<List<PairedTv>>(emptyList())
    public val tvs: StateFlow<List<PairedTv>> = mutableTvs.asStateFlow()

    // Changes to Your TVs read the list, save it and show it one at a time, so none undoes another.
    private val editing = Mutex()

    private val mutableReachable = MutableStateFlow<Set<String>>(emptySet())

    /** The IDs of Your TVs the phone reached the last time it looked, so in reach now (#428). */
    public val reachable: StateFlow<Set<String>> = mutableReachable.asStateFlow()

    private val mutableOutdated = MutableStateFlow<Map<String, OutdatedSide>>(emptyMap())

    /** Which of Your TVs, by ID, speak another pairing format, and which side needs the update (#611). */
    public val outdated: StateFlow<Map<String, OutdatedSide>> = mutableOutdated.asStateFlow()

    private var request: PairingRequest? = null

    /** Whether the code was typed rather than scanned, so a message offers to type it again (#747). */
    public val typed: Boolean get() = request is PairingRequest.Typed
    private var link: TvLink? = null
    private var job: Job? = null
    private var sending: Job? = null

    init {
        viewModelScope.launch { mutableTvs.value = withContext(io) { store.readTvs() } }
    }

    /** Connects to the TV in [request], replacing any pairing in progress. */
    public fun start(request: PairingRequest) {
        this.request = request
        retry()
    }

    /** Try again or Start again: connects to the same TV again. */
    public fun retry() {
        val request = request ?: return
        stop(PairTvState.Connecting)
        job =
            viewModelScope.launch {
                val connected =
                    try {
                        connect(request)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: WrongTvCodeException) {
                        AppLog.i(TAG, "No TV is showing the typed code")
                        mutableState.value = PairTvState.WrongCode
                        return@launch
                    } catch (e: PairingFormatException) {
                        AppLog.i(TAG, "The TV speaks another pairing format: update the ${e.outdated}")
                        mutableState.value = PairTvState.WrongFormat(e.outdated)
                        return@launch
                    } catch (e: Exception) {
                        AppLog.w(TAG, "Couldn't connect to the TV", e)
                        mutableState.value = PairTvState.Unreachable
                        return@launch
                    }
                if (!isActive) {
                    // Cancelled while the handshake finished: drop it rather than show its code.
                    connected.close()
                    return@launch
                }
                link = connected
                mutableState.value = PairTvState.CheckCode(connected.checkCode)
                listen(connected)
            }
    }

    /** Waits for the TV's answer, from the check code until it signs in or stops. */
    private suspend fun listen(tv: TvLink) {
        val answer =
            try {
                tv.answer()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Lost the TV while waiting for its answer", e)
                null
            }
        sending?.cancel()
        sending = null
        // Close this attempt's connection only; a newer one may have taken its place.
        tv.close()
        if (link !== tv) return
        link = null
        val sent = (state.value as? PairTvState.CheckCode)?.sending == true
        mutableState.value =
            when {
                answer is TvAnswer.SignedIn && sent -> save(answer.reply)

                // Only the phone has It doesn't match, so the TV saying it means something's wrong.
                answer is TvAnswer.Stopped && answer.reason != PairingStop.NoMatch -> PairTvState.Stopped(answer.reason)

                else -> PairTvState.Unreachable
            }
    }

    private suspend fun save(reply: PairedTvReply): PairTvState = editing.withLock { saveUnlocked(reply) }

    private suspend fun saveUnlocked(reply: PairedTvReply): PairTvState {
        val before = mutableTvs.value.firstOrNull { it.id == reply.id }
        if (before != null && !mayReplaceSaved(before.key, reply.key)) {
            // The TV signed in, but it isn't the one saved under that ID, so Your TVs keeps the one it has.
            AppLog.w(TAG, "A TV sent a saved ID with another key, so Your TVs kept the saved one")
            return PairTvState.SignedIn(reply.name)
        }
        // A name of your own outlasts pairing again, but only for the TV holding the key it was saved with.
        val renamed = before?.renamed == true && before.key != null && before.key == reply.key
        val name = if (renamed) before.name else reply.name
        val saved = mutableTvs.value.filterNot { it.id == reply.id } + PairedTv(reply.id, name, now(), reply.key, renamed = renamed)
        try {
            withContext(io) { store.saveTvs(saved) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Couldn't save the paired TV", e)
            return PairTvState.Unreachable
        }
        mutableTvs.value = saved
        AppLog.i(TAG, "Paired")
        return PairTvState.SignedIn(name)
    }

    /** It matches: sends the account. The TV then has [replyTimeoutMillis] to answer. */
    public fun confirm() {
        val shown = state.value as? PairTvState.CheckCode ?: return
        if (shown.sending) return
        val tv = link ?: return
        mutableState.value = shown.copy(sending = true)
        sending =
            viewModelScope.launch {
                try {
                    val token = account() ?: throw PairingException("The phone isn't signed in")
                    tv.sendAccount(token, withContext(io) { identity() })
                    delay(replyTimeoutMillis)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.w(TAG, "Couldn't send the account to the TV", e)
                    // Not sent: closing ends the wait below with Couldn't reach the TV.
                }
                // No answer in time, or nothing to send.
                tv.close()
            }
    }

    /**
     * Shows what the phone found when it last looked for Your TVs, by ID: the TVs in [reached] are in reach now, each
     * in [signedIn] shows whether it's signed in (#602), and each in [removedPhone] needs pairing again until it does
     * (#428). IDs that aren't in Your TVs are left out.
     */
    public fun showReached(
        reached: Set<String>,
        signedIn: Map<String, Boolean>,
        removedPhone: Set<String>,
    ) {
        mutableReachable.value = reached
        viewModelScope.launch { editing.withLock { applyReached(reached, signedIn, removedPhone) } }
    }

    private suspend fun applyReached(
        reached: Set<String>,
        signedIn: Map<String, Boolean>,
        removedPhone: Set<String>,
    ) {
        val before = mutableTvs.value
        val after =
            before.map { tv ->
                val removed =
                    when (tv.id) {
                        in removedPhone -> true
                        in reached -> false
                        else -> tv.removedPhone
                    }
                tv.copy(signedIn = signedIn[tv.id] ?: tv.signedIn, removedPhone = removed)
            }
        if (after == before) return
        try {
            withContext(io) { store.saveTvs(after) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Couldn't save what the phone found of Your TVs", e)
        }
        mutableTvs.value = after
    }

    /**
     * Shows which of Your TVs need an update before the phone can reach them (#611): [outdated] from this try, by ID.
     * A TV in [reached] got through, so it needs none. One that wasn't found at all keeps what the phone last learned.
     */
    public fun showOutdated(
        outdated: Map<String, OutdatedSide>,
        reached: Set<String>,
    ) {
        mutableOutdated.value = mutableOutdated.value - reached - outdated.keys + outdated
    }

    /**
     * Remove: forgets the TV with [id] on this phone. The TV keeps its account until it signs out in its own Settings
     * (ADR 0040).
     */
    public fun removeTv(id: String) {
        viewModelScope.launch {
            editing.withLock {
                val kept = mutableTvs.value.filterNot { it.id == id }
                if (kept.size == mutableTvs.value.size) return@withLock
                withContext(io) { store.saveTvs(kept) }
                mutableTvs.value = kept
            }
        }
    }

    /**
     * Rename: gives the TV with [id] a name of your own, kept on this phone (#742). Spaces at either end are dropped, a
     * name longer than [MAX_TV_NAME] is cut, and a blank one changes nothing.
     */
    public fun renameTv(
        id: String,
        name: String,
    ) {
        val wanted = name.trim().take(MAX_TV_NAME).trim()
        if (wanted.isEmpty()) return
        viewModelScope.launch {
            editing.withLock {
                if (mutableTvs.value.none { it.id == id }) return@withLock
                val renamed = mutableTvs.value.map { if (it.id == id) it.copy(name = wanted, renamed = true) else it }
                withContext(io) { store.saveTvs(renamed) }
                mutableTvs.value = renamed
            }
        }
    }

    /** It doesn't match: tells the TV, without sending the account. */
    public fun reject() {
        val shown = state.value as? PairTvState.CheckCode ?: return
        if (shown.sending) return
        stop(PairTvState.Stopped(PairingStop.NoMatch), PairingStop.NoMatch)
    }

    /**
     * Cancel or Close: stops whatever is happening and sends no account; at the check code the TV hears it was
     * cancelled. Once the account is on its way it can't be called back, so then it waits for the TV, to keep a TV
     * that signed in from going missing from Your TVs.
     */
    public fun cancel() {
        val shown = state.value
        if ((shown as? PairTvState.CheckCode)?.sending == true) return
        request = null
        stop(PairTvState.Idle, PairingStop.Cancelled.takeIf { shown is PairTvState.CheckCode })
    }

    /** Stops listening and drops the connection, telling the TV [reason] first if there is one. */
    private fun stop(
        next: PairTvState,
        reason: PairingStop? = null,
    ) {
        job?.cancel()
        job = null
        sending?.cancel()
        sending = null
        val leaving = link
        link = null
        if (leaving != null) {
            // Not cancellable, so the TV is closed even if this screen goes away straight after.
            if (reason == null) leaving.close() else viewModelScope.launch(io + NonCancellable) { leaving.stop(reason) }
        }
        mutableState.value = next
    }

    override fun onCleared() {
        job?.cancel()
        sending?.cancel()
        link?.close()
        link = null
    }
}
