package ani.saikou.neo.shared.sources

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.saikou.neo.shared.pairing.OutdatedSide
import ani.saikou.neo.shared.pairing.PairedTv
import ani.saikou.neo.shared.pairing.PairingFormatException
import ani.saikou.neo.shared.pairing.PairingRequest
import ani.saikou.neo.shared.pairing.PairingStop
import ani.saikou.neo.shared.pairing.PairingStoppedException
import ani.saikou.neo.shared.pairing.TvForgotPhoneException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Where sending sources to a TV has got to on the phone, screen by screen (4.2 to 4.10). */
public sealed interface SendSourcesState {
    /** Not sending. */
    public data object Idle : SendSourcesState

    /** 4.2 Connecting, until the handshake ends. */
    public data object Connecting : SendSourcesState

    /** Asking a paired TV what it has, which takes the place of 4.2 and 4.2b (#773). */
    public data object Reaching : SendSourcesState

    /** 4.2b Check the codes match. [waiting] once It matches is tapped, until the TV has said It matches too. */
    public data class CheckCode(
        val code: String,
        val waiting: Boolean = false,
    ) : SendSourcesState

    /** 4.3 Paste a link or code, 4.4 while [checking], 4.8 with the [error] that stopped it. */
    public data class Link(
        val text: String = "",
        val checking: Boolean = false,
        val error: AddError? = null,
    ) : SendSourcesState

    /**
     * 4.5 to 4.6 and 4.9: the [choices] in the list at [from]. 4.5b: a link to one [apk], shown as one row. Nothing
     * starts ticked. [sending] once Send is tapped, until the TV says it has them.
     */
    public data class Pick(
        val from: String,
        val choices: List<Choice> = emptyList(),
        val apk: String? = null,
        val apkTicked: Boolean = false,
        val sending: Boolean = false,
    ) : SendSourcesState {
        /** Nothing in the list can be picked: each source is installed or can't be used. */
        val nothingFits: Boolean get() = apk == null && choices.whyNone() != null

        /** What Send sends, or null while nothing is ticked. */
        val picked: PickedSources?
            get() = if (apk != null) PickedSources.OneApk(apk).takeIf { apkTicked } else LinkForTv.Listed(from, choices).picked()
    }

    /** 4.7 The TV has the picks. */
    public data object Sent : SendSourcesState

    /**
     * 4.10 and the screens beside it: sending ended before the TV had the picks, and [why]. [paired] when it was to a
     * paired TV, which shows no code to scan again.
     */
    public data class Ended(
        val why: SendEnd,
        val paired: Boolean = false,
    ) : SendSourcesState
}

/** Why sending ended before the TV had the picks, as Sign in's 3.7 and 3.8 say why pairing did. */
public enum class SendEnd {
    /** It doesn't match, tapped on this phone. */
    NoMatch,

    /** The TV said the codes don't match. */
    NoMatchOnTv,

    /** Cancel or Back on the TV. */
    StoppedOnTv,

    /** The TV stopped waiting for It matches or for the picks. */
    TimedOut,

    /** The TV couldn't be reached: a wrong or expired code, or no answer. */
    Unreachable,

    /** The TV speaks a newer pairing format, so this phone needs an update (#611). */
    PhoneOutdated,

    /** The TV speaks an older pairing format, so it needs an update (#611). */
    TvOutdated,

    /** The TV couldn't use what was sent. */
    Refused,

    /** The TV was paired, but it removed this phone, so it must be paired again or sent to with its code (#773). */
    PairAgain,

    /** The paired TV can't show the picks now, such as while an episode plays (#773). */
    Busy,

    /** The connection dropped. */
    Lost,
}

/**
 * Sends sources to a TV's Add from my phone board (#406). [start] connects; both screens then show the check code, and
 * nothing more goes either way until the user confirms it here and on the TV (ADR 0058). The TV then says what it has,
 * a link or code is read with the TV's rules by [read] (on Android, [readLinkForTv]), and only the ticked entries go.
 * From the check code on, the phone listens to the TV, so a TV that stops or goes shows why straight away.
 *
 * A TV that's paired and in reach needs no code (#773, ADR 0097): it's asked what it has through [pairedTvs], then sent
 * the picks, each over a short connection of its own.
 */
public class SendSourcesViewModel(
    private val connect: suspend (PairingRequest) -> SourcesTv,
    private val read: suspend (text: String, tv: TvSources) -> LinkForTv,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val pairedTvs: PairedTvSources? = null,
) : ViewModel() {
    private val mutableState = MutableStateFlow<SendSourcesState>(SendSourcesState.Idle)
    public val state: StateFlow<SendSourcesState> = mutableState.asStateFlow()

    private var tv: SourcesTv? = null
    private var tvSources: TvSources? = null
    private var linkText = ""
    private var request: PairingRequest? = null
    private var job: Job? = null
    private var listening: Job? = null

    // The paired TV this is going to, and the picks it hasn't taken yet, for Try again.
    private var pairedTv: PairedTv? = null
    private var unsent: SendSourcesState.Pick? = null

    /** Connects to the TV in [request], replacing anything in progress. */
    public fun start(request: PairingRequest) {
        stop(SendSourcesState.Connecting, PairingStop.Cancelled)
        this.request = request
        pairedTv = null
        unsent = null
        linkText = ""
        job =
            viewModelScope.launch {
                val connected =
                    try {
                        connect(request)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: PairingFormatException) {
                        val end = if (e.outdated == OutdatedSide.Phone) SendEnd.PhoneOutdated else SendEnd.TvOutdated
                        mutableState.value = SendSourcesState.Ended(end)
                        return@launch
                    } catch (_: Exception) {
                        mutableState.value = SendSourcesState.Ended(SendEnd.Unreachable)
                        return@launch
                    }
                tv = connected
                mutableState.value = SendSourcesState.CheckCode(connected.checkCode)
                listening = viewModelScope.launch { end(connected, connected.awaitEnd()) }
            }
    }

    /** Asks [tv], a paired one, what it has and goes straight to the link, replacing anything in progress. */
    public fun start(tv: PairedTv) {
        val tvs = pairedTvs ?: return
        stop(SendSourcesState.Reaching, PairingStop.Cancelled)
        request = null
        pairedTv = tv
        unsent = null
        linkText = ""
        job =
            viewModelScope.launch {
                tvSources = reaching { tvs.ask(tv) } ?: return@launch
                mutableState.value = SendSourcesState.Link()
            }
    }

    /**
     * Try again after the TV couldn't be reached: connects with the same code. A paired TV that couldn't be reached or
     * was busy is asked again, or sent the same picks again once there are some.
     */
    public fun retry() {
        val ended = state.value as? SendSourcesState.Ended ?: return
        if (ended.why != SendEnd.Unreachable && ended.why != SendEnd.Busy) return
        val tv = pairedTv
        val pick = unsent
        when {
            tv == null -> request?.let(::start)
            pick == null -> start(tv)
            else -> offer(tv, pick)
        }
    }

    /** Sends the picks in [shown] to [tv], which is paired. They're kept until it takes them. */
    private fun offer(
        tv: PairedTv,
        shown: SendSourcesState.Pick,
    ) {
        val tvs = pairedTvs ?: return
        val picked = shown.picked ?: return
        unsent = shown
        mutableState.value = shown.copy(sending = true)
        job =
            viewModelScope.launch {
                mutableState.value =
                    when (reaching { tvs.offer(tv, picked) } ?: return@launch) {
                        OfferResult.Taken -> SendSourcesState.Sent.also { unsent = null }
                        OfferResult.Busy -> SendSourcesState.Ended(SendEnd.Busy, paired = true)
                        OfferResult.Refused -> SendSourcesState.Ended(SendEnd.Refused, paired = true)
                    }
            }
    }

    /** Runs [step] with a paired TV. If it fails, the phone shows why and this gives null. */
    @Suppress("TooGenericExceptionCaught") // Such as the Keystore or service discovery failing: the TV wasn't reached.
    private suspend fun <T : Any> reaching(step: suspend () -> T): T? {
        val why =
            try {
                return step()
            } catch (e: CancellationException) {
                throw e
            } catch (e: PairingFormatException) {
                if (e.outdated == OutdatedSide.Phone) SendEnd.PhoneOutdated else SendEnd.TvOutdated
            } catch (_: TvForgotPhoneException) {
                SendEnd.PairAgain
            } catch (_: Exception) {
                SendEnd.Unreachable
            }
        // A cancelled step can fail late, by when the phone may be showing something else.
        currentCoroutineContext().ensureActive()
        mutableState.value = SendSourcesState.Ended(why, paired = true)
        return null
    }

    /** It matches: tells the TV, then waits for it to say what it has once It matches is chosen there too. */
    public fun confirm() {
        val shown = state.value as? SendSourcesState.CheckCode ?: return
        val tv = tv ?: return
        if (shown.waiting) return
        mutableState.value = shown.copy(waiting = true)
        job =
            viewModelScope.launch {
                tvSources =
                    attempt(tv) {
                        tv.confirmCodes()
                        tv.receiveTvSources()
                    } ?: return@launch
                mutableState.value = SendSourcesState.Link(linkText)
            }
    }

    /** It doesn't match: tells the TV and sends nothing. */
    public fun reject() {
        val shown = state.value as? SendSourcesState.CheckCode ?: return
        if (!shown.waiting) stop(SendSourcesState.Ended(SendEnd.NoMatch), PairingStop.NoMatch)
    }

    /** The link or code as typed. A message about the last one goes. */
    public fun onLinkChange(text: String) {
        val shown = state.value as? SendSourcesState.Link ?: return
        if (shown.checking) return
        linkText = text
        mutableState.value = SendSourcesState.Link(text)
    }

    /** Check link: reads the link or code with the TV's rules. */
    public fun check() {
        val shown = state.value as? SendSourcesState.Link ?: return
        val tvSources = tvSources ?: return
        if (shown.checking || shown.text.isBlank()) return
        val checking = shown.copy(checking = true, error = null)
        mutableState.value = checking
        job =
            viewModelScope.launch {
                val link =
                    try {
                        read(shown.text.trim(), tvSources)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        LinkForTv.Failed(AddError.NOT_A_SOURCE)
                    }
                val next =
                    when (link) {
                        is LinkForTv.Failed -> SendSourcesState.Link(shown.text, error = link.error)
                        is LinkForTv.Listed -> SendSourcesState.Pick(link.list, link.choices)
                        is LinkForTv.OneApk -> SendSourcesState.Pick(link.apk, apk = link.apk)
                    }
                // Only if the TV is still there: one that went while the link was read stays gone.
                mutableState.compareAndSet(checking, next)
            }
    }

    /** Ticks or unticks the source with [id], or the APK row when [id] is its link. Not while sending. */
    public fun toggle(id: String) {
        val shown = state.value as? SendSourcesState.Pick ?: return
        if (shown.sending) return
        mutableState.value =
            if (shown.apk != null) {
                shown.copy(apkTicked = shown.apkTicked != (id == shown.apk))
            } else {
                shown.copy(
                    choices =
                        shown.choices.map {
                            if (it.source.id == id &&
                                it.status.canPick
                            ) {
                                it.copy(ticked = !it.ticked)
                            } else {
                                it
                            }
                        },
                )
            }
    }

    /** Back from the picks to the link, as it was typed. */
    public fun backToLink() {
        val shown = state.value as? SendSourcesState.Pick ?: return
        if (!shown.sending) mutableState.value = SendSourcesState.Link(linkText)
    }

    /** Send: only the ticked entries go. Once the TV says it has them, the connection closes. */
    public fun send() {
        val shown = state.value as? SendSourcesState.Pick ?: return
        val picked = shown.picked ?: return
        if (shown.sending) return
        pairedTv?.let { return offer(it, shown) }
        val tv = tv ?: return
        mutableState.value = shown.copy(sending = true)
        job =
            viewModelScope.launch {
                attempt(tv) { tv.send(picked) } ?: return@launch
                listening?.cancel()
                listening = null
                this@SendSourcesViewModel.tv = null
                mutableState.value = SendSourcesState.Sent
            }
    }

    /**
     * Cancel, Close or Back: stops whatever is happening and tells a connected TV it was cancelled. Once the picks are
     * on their way it waits for the TV's answer, so the phone never says nothing went when it did.
     */
    public fun cancel() {
        if ((state.value as? SendSourcesState.Pick)?.sending == true) return
        stop(SendSourcesState.Idle, PairingStop.Cancelled)
    }

    /** Runs [step] with [with]. If it fails, the TV is dropped and the phone shows why. */
    private suspend fun <T> attempt(
        with: SourcesTv,
        step: suspend () -> T,
    ): T? =
        try {
            step()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            end(with, e)
            null
        }

    /**
     * The TV [from] ended it, as [e] says. Whatever was in progress stops, and the phone shows why. Ignored once [from]
     * isn't the TV here, so a step and the listener that both hear it show it once.
     */
    private fun end(
        from: SourcesTv,
        e: Exception,
    ) {
        if (tv !== from) return
        job?.cancel()
        job = null
        listening?.cancel()
        listening = null
        from.close()
        tv = null
        tvSources = null
        mutableState.value = SendSourcesState.Ended(endFor(e))
    }

    private fun endFor(e: Exception): SendEnd =
        when ((e as? PairingStoppedException)?.reason) {
            PairingStop.NoMatch -> SendEnd.NoMatchOnTv
            PairingStop.Cancelled -> SendEnd.StoppedOnTv
            PairingStop.TimedOut -> SendEnd.TimedOut
            PairingStop.Refused -> SendEnd.Refused
            null -> SendEnd.Lost
        }

    /** Stops listening and drops the connection, telling the TV [reason] first. */
    private fun stop(
        next: SendSourcesState,
        reason: PairingStop,
    ) {
        job?.cancel()
        job = null
        listening?.cancel()
        listening = null
        val leaving = tv
        tv = null
        tvSources = null
        // Not cancellable, so the TV hears it even if this screen goes away straight after.
        if (leaving != null) viewModelScope.launch(io + NonCancellable) { leaving.stop(reason) }
        mutableState.value = next
    }

    override fun onCleared() {
        job?.cancel()
        listening?.cancel()
        tv?.close()
        tv = null
    }
}
