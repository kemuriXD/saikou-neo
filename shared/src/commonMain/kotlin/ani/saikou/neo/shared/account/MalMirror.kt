package ani.saikou.neo.shared.account

import ani.saikou.neo.shared.catalogue.AniListError
import ani.saikou.neo.shared.catalogue.AniListResult
import ani.saikou.neo.shared.crash.CrashContext
import ani.saikou.neo.shared.log.AppLog
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random
import kotlin.time.Clock

/** The MyAnimeList user connected to this TV and their access token. The token never shows in text. */
public class MalSignedIn(
    public val userId: Long,
    public val accessToken: String,
) {
    override fun toString(): String = "MalSignedIn($userId, [redacted])"
}

/** The MyAnimeList account on this TV, or null when none is connected. [refresh] when MyAnimeList refused the token. */
public fun interface MalAccess {
    public suspend fun signedIn(refresh: Boolean): MalSignedIn?

    /**
     * The MyAnimeList user connected to this TV, whether or not their token works right now, so a change waits for them
     * while it can't be refreshed. Null when none is connected.
     */
    public suspend fun userId(): Long? = signedIn(refresh = false)?.userId
}

/**
 * A change the TV made to an AniList entry. MyAnimeList follows it (ADR 0082), and the AniList queue keeps the same changes
 * while AniList is down (ADR 0090).
 */
public sealed interface MalChange {
    public data class Watched(
        val episode: Int,
    ) : MalChange

    public data class Status(
        val to: ListStatus,
    ) : MalChange

    public data object Removed : MalChange

    public data class MarkedWatched(
        val upTo: Int,
    ) : MalChange

    public data class MarkedUnwatched(
        val episode: Int,
    ) : MalChange

    /** The score was set to [raw], out of 100. AniList only: MyAnimeList never gets it (ADR 0082). */
    public data class Scored(
        val raw: Int,
    ) : MalChange

    /**
     * Undo of a change already sent: the entry goes back to [before], or off the list, but only while it still shows
     * [after], what the change set. It waits when the service can't be reached (ADR 0090).
     */
    public data class Restored(
        val before: ListEntry?,
        val after: AppliedEntry?,
    ) : MalChange

    /** The start date was set to [date], or cleared with null. */
    public data class Started(
        val date: ListDate?,
    ) : MalChange

    /** The finish date was set to [date], or cleared with null. */
    public data class Finished(
        val date: ListDate?,
    ) : MalChange

    public data class Rewatched(
        val times: Int,
    ) : MalChange

    /** The entry was made private, or public again. AniList only: MyAnimeList has no private entries (ADR 0107). */
    public data class Private(
        val on: Boolean,
    ) : MalChange

    /** The progress was set to [progress], up or down: "where to pick up" (ADR 0050) or an edit from Library (ADR 0087). */
    public data class MovedBack(
        val progress: Int,
    ) : MalChange
}

/**
 * The [changes] to AniList show [animeId], oldest first, made while [userId] was connected, waiting to be sent together.
 * MyAnimeList's [malId] is null until AniList gives it.
 */
public data class MalPending(
    val animeId: Int,
    val malId: Int?,
    val userId: Long,
    val changes: List<MalChange>,
    /** When the first of [changes] was made, in seconds since 1970, so the oldest go first. 0 for one kept by an earlier version. */
    val madeAt: Long = 0,
    /** AniList said the show isn't private since the last of [changes] was made, so they can go (ADR 0107). */
    val checked: Boolean = true,
) {
    public constructor(animeId: Int, malId: Int?, userId: Long, change: MalChange) : this(animeId, malId, userId, listOf(change))
}

/** Changes waiting to reach MyAnimeList, one entry per show. */
public interface MalQueue {
    public suspend fun all(): List<MalPending>

    /** Keeps [pending] in place of any change waiting for the same show. */
    public suspend fun put(pending: MalPending)

    public suspend fun remove(animeId: Int)
}

/** Each AniList show's MyAnimeList ID, as AniList gave it, so it's known while AniList is down. */
public interface MalIds {
    public suspend fun malId(animeId: Int): Int?

    public suspend fun remember(
        animeId: Int,
        malId: Int,
    )
}

/**
 * Sends each change the TV made for AniList to MyAnimeList too (ADR 0082), judged by AniList's own rules against the
 * MyAnimeList entry. It runs in [scope], one call at a time in the order they're made, so it never holds AniList up
 * and changes merge in the order they happened. A change it can't send waits in [queue] for the next try, only for the
 * same MyAnimeList user. The latest change to each show that had a notice can be undone, while MyAnimeList still shows
 * what it set.
 */
public class MalMirror(
    private val scope: CoroutineScope,
    private val access: MalAccess,
    private val client: MalListClient,
    private val queue: MalQueue,
    private val ids: MalIds,
    private val today: () -> ListDate,
    private val health: ServiceHealth? = null,
    private val budget: RequestBudget? = null,
    /** The time now, in seconds since 1970. */
    private val now: () -> Long = { Clock.System.now().epochSeconds },
    /** The time now, in milliseconds, for backing off. */
    private val nowMillis: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    random: () -> Double = { Random.nextDouble() },
) : ListMirror {
    // Each call's work, run one at a time in the order the calls were made, as changes waiting for a show merge.
    private val calls = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    // What Undo puts back for each show's latest change with a notice. Kept in memory only, as the notice is. Only read
    // and written in a call's work.
    private val undos = mutableMapOf<Int, Undo>()

    // Shows AniList says have no MyAnimeList ID, so a change to them isn't kept waiting for one. Only used by a call's work.
    private val notOnMal = mutableSetOf<Int>()

    // How many times each show's changes failed for a reason about the show alone. Only the sender uses it.
    private val showFailures = mutableMapOf<Int, Int>()

    private val catchUp = MutableSharedFlow<NoticeChange.CatchingUp>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** MyAnimeList is back with changes waiting, which now go out quietly (#786). */
    public val catchUps: SharedFlow<NoticeChange.CatchingUp> = catchUp.asSharedFlow()

    // Sends what waits, backing off while MyAnimeList is down (#784) and keeping to its pace (#785).
    private val schedule =
        SendSchedule(
            scope,
            nowMillis,
            waiting = { inCalls(false) { waiting() } },
            attempt = { attemptOne() },
            probe = { probe() },
            cameBack = { inCalls(Unit) { cameBack() } },
            failed = ::failed,
            random = random,
        )

    init {
        // Each runs as its own job, so one that's cancelled doesn't stop the rest.
        scope.launch { for (work in calls) scope.launch { run(work) }.join() }
    }

    /**
     * AniList says [animeId] is [malId] on MyAnimeList, or has no ID there. Kept only while MyAnimeList is connected. A
     * change waiting for the ID goes now, and one for a show that has none is dropped, as it can never be sent.
     */
    override fun learned(
        animeId: Int,
        malId: Int?,
    ) {
        locked {
            val userId = access.userId() ?: return@locked
            val waiting = queue.all().firstOrNull { it.animeId == animeId && it.userId == userId && it.malId == null }
            if (malId == null) {
                notOnMal += animeId
                waiting?.let {
                    queue.remove(animeId)
                    settled(it, sent = null)
                }
                return@locked
            }
            notOnMal -= animeId
            if (ids.malId(animeId) != malId) ids.remember(animeId, malId)
            if (waiting != null) schedule.poke()
        }
    }

    /**
     * The TV made [change] to [animeId] on AniList. [noticed] when a notice with Undo says so. It waits with the changes
     * still waiting for the show, so none is lost, even while the token can't be refreshed or the ID isn't known yet.
     */
    override fun changed(
        animeId: Int,
        change: MalChange,
        noticed: Boolean,
    ) {
        changed(animeId, listOf(change), noticed, checked = true)
    }

    override fun changed(
        animeId: Int,
        changes: List<MalChange>,
        noticed: Boolean,
        checked: Boolean,
    ) {
        // MyAnimeList never gets the score (ADR 0082).
        val added = changes.filter { it !is MalChange.Scored }
        if (added.isEmpty()) return
        locked {
            // A newer change, with a notice or not, is the one MyAnimeList shows now, so an older notice can't undo it.
            undos.remove(animeId)
            val userId = access.userId() ?: return@locked
            val malId = ids.malId(animeId)
            if (malId == null && animeId in notOnMal) return@locked
            val waiting = queue.all().firstOrNull { it.animeId == animeId && it.userId == userId }
            val changes = added.fold(waiting?.changes.orEmpty()) { list, change -> list.then(change) }
            val pending =
                MalPending(
                    animeId,
                    malId ?: waiting?.malId,
                    userId,
                    changes,
                    waiting?.madeAt?.takeIf { it > 0 } ?: now(),
                    checked && waiting?.checked != false,
                )
            // Watching an earlier episode again adds nothing to a later one still waiting.
            if (changes != waiting?.changes) {
                queue.put(pending)
                if (noticed) undos[animeId] = Undo.Waiting(pending, replaced = waiting)
            } else if (pending.checked != waiting.checked) {
                queue.put(pending)
            }
            schedule.poke()
        }
    }

    /**
     * Once AniList says [animeId] isn't private, the changes waiting to hear that can go. For a private show they're
     * dropped, with any Undo that would write to MyAnimeList, and what's already there is left alone (ADR 0107).
     */
    override fun listed(
        animeId: Int,
        private: Boolean,
    ) {
        locked {
            if (private) undos.remove(animeId)
            val userId = access.userId() ?: return@locked
            val waiting = queue.all().firstOrNull { it.animeId == animeId && it.userId == userId } ?: return@locked
            if (private) {
                queue.remove(animeId)
            } else if (!waiting.checked) {
                val checked = waiting.copy(checked = true)
                queue.put(checked)
                (undos[animeId] as? Undo.Waiting)
                    ?.takeIf { it.pending == waiting }
                    ?.let { undos[animeId] = it.copy(pending = checked) }
                schedule.poke()
            }
        }
    }

    /**
     * Puts back [animeId]'s latest change with a notice: one still waiting comes out of the queue, with the changes waiting
     * before it back in its place, and one sent puts the entry back as it was read, while MyAnimeList still shows what it
     * set. One that can't go ahead is dropped.
     */
    override fun undo(animeId: Int) {
        locked {
            val undo = undos.remove(animeId) ?: return@locked
            when (undo) {
                is Undo.Waiting -> {
                    // Only the local queue changes, so it works while the token can't be refreshed.
                    if (access.userId() != undo.userId) return@locked
                    // Gone from the queue since, it was sent or dropped, and there's nothing here to take back.
                    if (undo.pending !in queue.all()) return@locked
                    undo.replaced?.let { queue.put(it) } ?: queue.remove(animeId)
                }

                is Undo.Sent -> {
                    if (access.userId() != undo.userId) return@locked
                    // Asking MyAnimeList takes a while, so it isn't done here, where changes queue behind it.
                    scope.launch { run { putBackSent(animeId, undo) } }
                }
            }
        }
    }

    private suspend fun putBackSent(
        animeId: Int,
        undo: Undo.Sent,
    ) {
        val signedIn = access.signedIn(refresh = false)?.takeIf { it.userId == undo.userId }
        val result = if (signedIn == null) null else putBack(signedIn, undo)
        locked {
            when {
                // What it replaced in the queue goes back too, as AniList's Undo puts that back.
                result == PutBack.Done && undo.replaced != null -> {
                    queue.put(undo.replaced)
                    schedule.poke()
                }

                // MyAnimeList can't be reached now, so putting it back waits for it (ADR 0090).
                result == null || (result is PutBack.Failed && result.error.retry == MalRetry.Later) -> {
                    if (access.userId() != undo.userId) return@locked
                    val waiting = queue.all().firstOrNull { it.animeId == animeId && it.userId == undo.userId }
                    val changes = waiting?.changes.orEmpty().then(MalChange.Restored(undo.before, undo.after))
                    queue.put(MalPending(animeId, undo.malId, undo.userId, changes, waiting?.madeAt?.takeIf { it > 0 } ?: now()))
                    schedule.poke()
                }
            }
        }
    }

    /** Sends the changes still waiting, such as when the app starts. */
    override fun flush() {
        schedule.poke(urgent = true)
    }

    /** Try again in Settings. With nothing waiting there's nothing to ask about, so MyAnimeList counts as answering. */
    public suspend fun tryAgain() {
        if (queue.all().isEmpty()) health?.succeeded(Service.MYANIMELIST)
        flush()
    }

    // Runs [work] in order with the calls made before it, and gives its answer, or [fallback] if it throws, which is logged.
    @Suppress("TooGenericExceptionCaught") // The caller gets [fallback] whatever fails, and the error is passed on to be logged.
    private suspend fun <T> inCalls(
        fallback: T,
        work: suspend () -> T,
    ): T {
        val answer = CompletableDeferred<T>()
        calls.send {
            try {
                answer.complete(work())
            } catch (e: CancellationException) {
                answer.cancel()
                throw e
            } catch (e: Exception) {
                answer.complete(fallback)
                throw e
            }
        }
        return answer.await()
    }

    // Runs after the work of every call made before it, rather than racing it for a lock.
    private fun locked(work: suspend () -> Unit) {
        calls.trySend(work)
    }

    @Suppress("TooGenericExceptionCaught") // Any other exception would crash the app, as nothing above it catches.
    private suspend fun run(work: suspend () -> Unit) {
        try {
            work()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Such as a queue file that can't be read or written, a second store open on the same file, or a
            // Keystore that won't open the account. What's waiting is tried next time, rather than crashing the app.
            failed(e)
        }
    }

    private fun failed(e: Throwable) {
        AppLog.w(TAG, "MyAnimeList change failed", e)
        CrashContext.recovered(TAG, "MyAnimeList change failed", e)
    }

    private suspend fun waiting(): Boolean = access.userId() != null && queue.all().isNotEmpty()

    // One cheap question for while MyAnimeList is down: reading the oldest show that can be sent.
    // Any answer that isn't an outage counts, so one show MyAnimeList won't read doesn't keep it down.
    private suspend fun probe(): Boolean {
        val asked =
            inCalls<Pair<MalSignedIn, Int?>?>(null) {
                access.signedIn(refresh = false)?.let { signedIn ->
                    val order = queue.all().filter { it.checked }.sortedBy { it.madeAt }
                    signedIn to order.firstNotNullOfOrNull { it.malId ?: ids.malId(it.animeId) }
                }
            } ?: return false
        val (signedIn, malId) = asked
        if (malId == null) return true
        budget?.await()
        val answer = reported(client.show(signedIn.accessToken, malId))
        return answer !is AniListResult.Failure || answer.error.retry != MalRetry.Later
    }

    // MyAnimeList answered after being down, with changes waiting: one notice says so, then they go quietly (#786).
    private suspend fun cameBack() {
        val userId = access.userId() ?: return
        val count = queue.all().count { it.userId == userId }
        if (count > 0) catchUp.tryEmit(NoticeChange.CatchingUp(Service.MYANIMELIST, count))
    }

    // Sends the oldest show's changes that can go. Only reading and changing the queue waits its turn with the calls, so a
    // change made meanwhile is kept at once, not after a slow send.
    private suspend fun attemptOne(): Attempt {
        val skipped = mutableSetOf<Int>()
        var refreshed = false
        while (true) {
            val show =
                when (val pick = inCalls<Pick>(Pick.Stop(Attempt.Stalled)) { pick(skipped) }) {
                    is Pick.Stop -> return pick.attempt
                    is Pick.Show -> pick
                }
            val pending = show.pending
            var outcome = sendOne(show.signedIn.accessToken, show.malId, pending)
            if ((outcome as? Outcome.Failed)?.error == AniListError.SignedOut && !refreshed) {
                refreshed = true
                val current = access.signedIn(refresh = true)?.takeIf { it.userId == pending.userId } ?: return Attempt.Stalled
                outcome = sendOne(current.accessToken, show.malId, pending)
            }
            if (outcome is Outcome.Done) {
                showFailures.remove(pending.animeId)
                inCalls(Unit) { sent(pending, outcome.sent) }
                return if (show.more) Attempt.More else Attempt.Sent
            }
            val error = (outcome as Outcome.Failed).error
            AppLog.w(TAG, "MyAnimeList change not sent: ${error.kind}")
            // Something about this show only, tried a few times, is as good as refused, so it doesn't wait forever.
            val tries = if (error.retry == MalRetry.Next) (showFailures[pending.animeId] ?: 0) + 1 else 0
            if (tries > 0) showFailures[pending.animeId] = tries
            when (if (tries >= SHOW_TRIES) MalRetry.Never else error.retry) {
                // MyAnimeList can't be reached, is down or won't take more now, so the rest would only wait to fail too.
                MalRetry.Later -> {
                    return error.pause()
                }

                MalRetry.Next -> {
                    skipped += pending.animeId
                }

                MalRetry.Never -> {
                    showFailures.remove(pending.animeId)
                    inCalls(Unit) { dropped(pending) }
                    return Attempt.More
                }
            }
        }
    }

    // The oldest show's changes that can go now, leaving out [skipped]. Another user's are dropped on the way.
    private suspend fun pick(skipped: Set<Int>): Pick {
        val signedIn = access.signedIn(refresh = false) ?: return Pick.Stop(Attempt.Stalled)
        val order = queue.all().sortedBy { it.madeAt }
        for (pending in order) {
            if (pending.userId != signedIn.userId) {
                queue.remove(pending.animeId)
                settled(pending, sent = null)
                continue
            }
            // One AniList may yet call private waits for it.
            if (pending.animeId in skipped || !pending.checked) continue
            // A show whose ID AniList hasn't given yet waits for it.
            val malId = pending.malId ?: ids.malId(pending.animeId) ?: continue
            return Pick.Show(signedIn, pending, malId, more = order.size > 1)
        }
        return Pick.Stop(Attempt.Sent)
    }

    // [pending] went. A change that joined it meanwhile stays, with only what's new in it left to send.
    private suspend fun sent(
        pending: MalPending,
        undo: Undo.Sent?,
    ) {
        val current = queue.all().firstOrNull { it.animeId == pending.animeId && it.userId == pending.userId }
        val count = pending.changes.size
        when {
            current == pending -> {
                queue.remove(pending.animeId)
            }

            current != null && current.changes.size > count && current.changes.take(count) == pending.changes -> {
                queue.put(current.copy(changes = current.changes.drop(count)))
            }
        }
        settled(pending, undo)
    }

    // MyAnimeList will never take [pending], so it goes, unless a newer change joined it meanwhile.
    private suspend fun dropped(pending: MalPending) {
        val current = queue.all().firstOrNull { it.animeId == pending.animeId && it.userId == pending.userId }
        if (current == pending) queue.remove(pending.animeId)
        settled(pending, sent = null)
    }

    // What the scheduler does after an answer that stops the sending.
    private fun AniListError.pause(): Attempt =
        when (this) {
            is AniListError.RateLimited -> Attempt.Limited(nowMillis() + retryAfter.inWholeMilliseconds)
            AniListError.SignedOut -> Attempt.Stalled
            else -> Attempt.Down
        }

    // Reports the answer to the one place that decides whether MyAnimeList is down (#787).
    private fun <T> reported(result: AniListResult<T>): AniListResult<T> {
        when (result) {
            is AniListResult.Success -> {
                health?.succeeded(Service.MYANIMELIST)
            }

            is AniListResult.Failure -> {
                health?.failed(Service.MYANIMELIST, result.error)
                (result.error as? AniListError.RateLimited)?.let { budget?.blockFor(it.retryAfter) }
            }
        }
        return result
    }

    // [pending] left the queue, as [sent], or as nothing to undo. Undo for it now puts the entry back, if it can.
    private fun settled(
        pending: MalPending,
        sent: Undo.Sent?,
    ) {
        val waiting = undos[pending.animeId] as? Undo.Waiting
        if (waiting?.pending != pending) return
        if (sent == null) undos.remove(pending.animeId) else undos[pending.animeId] = sent.copy(replaced = waiting.replaced)
    }

    // Puts the entry back as [undo] says, with the token refreshed once if MyAnimeList refuses it. False if it wasn't.
    private suspend fun putBack(
        signedIn: MalSignedIn,
        undo: Undo.Sent,
    ): PutBack {
        var result = putBackOnce(signedIn.accessToken, undo)
        if (result == PutBack.Failed(AniListError.SignedOut)) {
            val refreshed = access.signedIn(refresh = true)?.takeIf { it.userId == undo.userId } ?: return result
            result = putBackOnce(refreshed.accessToken, undo)
        }
        if (result is PutBack.Failed) AppLog.w(TAG, "MyAnimeList undo not sent: ${result.error.kind}")
        return result
    }

    // Done once it's put back. Changed when MyAnimeList changed since, so it can't be. Otherwise why it failed.
    private suspend fun putBackOnce(
        token: String,
        undo: Undo.Sent,
    ): PutBack {
        val now =
            when (val read = reported(client.show(token, undo.malId))) {
                is AniListResult.Success -> read.value.entry
                is AniListResult.Failure -> return PutBack.Failed(read.error)
            }
        if (!matches(now, undo.after)) return PutBack.Changed
        val before = undo.before
        budget?.await()
        val putBack = reported(if (before == null) client.remove(token, undo.malId) else client.restore(token, undo.malId, before))
        return (putBack as? AniListResult.Failure)?.let { PutBack.Failed(it.error) } ?: PutBack.Done
    }

    // Done once MyAnimeList needs nothing more, with what Undo puts back if anything changed. Otherwise why it failed.
    // The changes waiting for the show go as one, judged in turn against the entry as each before it left it.
    private suspend fun sendOne(
        token: String,
        malId: Int,
        pending: MalPending,
    ): Outcome {
        budget?.await()
        val show =
            when (val read = reported(client.show(token, malId))) {
                is AniListResult.Success -> read.value
                is AniListResult.Failure -> return Outcome.Failed(read.error)
            }
        val entry = show.entry
        // A removal or an Undo takes the show back to a known place first, and what came after it starts from there.
        val resetAt = pending.changes.indexOfLast { it == MalChange.Removed || it is MalChange.Restored }
        val reset = pending.changes.getOrNull(resetAt)
        var from = show
        var removed: Undo.Sent? = null
        if (reset == MalChange.Removed) {
            if (entry != null) {
                budget?.await()
                (reported(client.remove(token, malId)) as? AniListResult.Failure)?.let { return Outcome.Failed(it.error) }
                removed = Undo.Sent(pending.userId, malId, entry, after = null)
            }
            from = show.copy(entry = null)
        } else if (reset is MalChange.Restored && matches(entry, reset.after)) {
            // Put back only while MyAnimeList still shows what the change set.
            budget?.await()
            val back = if (reset.before == null) client.remove(token, malId) else client.restore(token, malId, reset.before)
            (reported(back) as? AniListResult.Failure)?.let { return Outcome.Failed(it.error) }
            from = show.copy(entry = reset.before)
        }
        val (update, final) = merged(from, pending.changes.drop(resetAt + 1), today()) ?: return Outcome.Done(removed)
        val after = AppliedEntry(final.status, final.progress, final.repeat)
        budget?.await()
        return reported(client.save(token, malId, update)).outcome { Undo.Sent(pending.userId, malId, entry, after) }
    }
}

// Whether MyAnimeList still shows what a change set: [after], or nothing for a removal.
private fun matches(
    now: ListEntry?,
    after: AppliedEntry?,
): Boolean =
    if (after ==
        null
    ) {
        now == null
    } else {
        now != null && now.status == after.status && now.progress == after.progress && now.repeat == after.repeat
    }

private sealed interface Undo {
    val userId: Long

    // [pending] waits in the queue in place of what it [replaced], if anything.
    data class Waiting(
        val pending: MalPending,
        val replaced: MalPending?,
    ) : Undo {
        override val userId: Long get() = pending.userId
    }

    // The entry was [before], or off the list, and the change set it [after], or took it off. It [replaced] a change
    // waiting in the queue, if any.
    data class Sent(
        override val userId: Long,
        val malId: Int,
        val before: ListEntry?,
        val after: AppliedEntry?,
        val replaced: MalPending? = null,
    ) : Undo
}

private sealed interface Pick {
    data class Stop(
        val attempt: Attempt,
    ) : Pick

    data class Show(
        val signedIn: MalSignedIn,
        val pending: MalPending,
        val malId: Int,
        val more: Boolean,
    ) : Pick
}

private sealed interface PutBack {
    data object Done : PutBack

    data object Changed : PutBack

    data class Failed(
        val error: AniListError,
    ) : PutBack
}

private sealed interface Outcome {
    data class Done(
        val sent: Undo.Sent?,
    ) : Outcome

    data class Failed(
        val error: AniListError,
    ) : Outcome
}

private fun AniListResult<Unit>.outcome(sent: () -> Undo.Sent): Outcome =
    when (this) {
        is AniListResult.Success -> Outcome.Done(sent())
        is AniListResult.Failure -> Outcome.Failed(error)
    }

private const val TAG = "MyAnimeList"

// Tries at a show's changes that fail for that show alone before they're dropped.
private const val SHOW_TRIES = 5

private val AniListError.kind: String
    get() = if (this is AniListError.Http) "HTTP $statusCode" else this::class.simpleName ?: "Error"

// What to do with a change MyAnimeList didn't take for [AniListError]. Keeping it is safer than dropping it.
private enum class MalRetry {
    // MyAnimeList can't be reached, is down, throttled or refused the token: this and the rest wait for the next try.
    Later,

    // Something about this show, such as an ID MyAnimeList doesn't know now: it waits, and the rest go on.
    Next,

    // MyAnimeList refused the change itself, so it never will take it.
    Never,
}

// MyAnimeList may answer throttling with 403, and maintenance with a redirect or a page that isn't JSON. Only its own
// 400, the client's answer for a bad field, is a change it will never take.
private val AniListError.retry: MalRetry
    get() =
        when (this) {
            is AniListError.Network, is AniListError.RateLimited, AniListError.SignedOut, is AniListError.Unexpected -> {
                MalRetry.Later
            }

            is AniListError.Http -> {
                when (statusCode) {
                    400 -> MalRetry.Never
                    403, 408, 429 -> MalRetry.Later
                    in 400..499 -> MalRetry.Next
                    else -> MalRetry.Later
                }
            }
        }
