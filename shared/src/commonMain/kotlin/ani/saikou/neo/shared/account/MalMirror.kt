package ani.saikou.neo.shared.account

import ani.saikou.neo.shared.catalogue.AniListError
import ani.saikou.neo.shared.catalogue.AniListResult
import ani.saikou.neo.shared.crash.CrashContext
import ani.saikou.neo.shared.log.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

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

/** A change the TV made to an AniList entry, for MyAnimeList to follow (ADR 0082). */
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
) : ListMirror {
    // Each call's work, run one at a time in the order the calls were made, as changes waiting for a show merge.
    private val calls = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    // What Undo puts back for each show's latest change with a notice. Kept in memory only, as the notice is. Only read
    // and written in a call's work.
    private val undos = mutableMapOf<Int, Undo>()

    // Shows AniList says have no MyAnimeList ID, so a change to them isn't kept waiting for one. Only used by a call's work.
    private val notOnMal = mutableSetOf<Int>()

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
            if (waiting != null) access.signedIn(refresh = false)?.takeIf { it.userId == userId }?.let { send(it, first = waiting) }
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
        locked {
            // A newer change, with a notice or not, is the one MyAnimeList shows now, so an older notice can't undo it.
            undos.remove(animeId)
            val userId = access.userId() ?: return@locked
            val malId = ids.malId(animeId)
            if (malId == null && animeId in notOnMal) return@locked
            val waiting = queue.all().firstOrNull { it.animeId == animeId && it.userId == userId }
            val changes = waiting?.changes.orEmpty().then(change)
            val pending = MalPending(animeId, malId ?: waiting?.malId, userId, changes)
            // Watching an earlier episode again adds nothing to a later one still waiting.
            if (changes != waiting?.changes) {
                queue.put(pending)
                if (noticed) undos[animeId] = Undo.Waiting(pending, replaced = waiting)
            }
            access.signedIn(refresh = false)?.takeIf { it.userId == userId }?.let { send(it, first = pending) }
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
                    val signedIn = access.signedIn(refresh = false)?.takeIf { it.userId == undo.userId } ?: return@locked
                    // What it replaced in the queue goes back too, as AniList's Undo puts that back.
                    if (putBack(signedIn, undo) && undo.replaced != null) {
                        queue.put(undo.replaced)
                        send(signedIn, first = undo.replaced)
                    }
                }
            }
        }
    }

    /** Sends the changes still waiting, such as when the app starts. */
    override fun flush() {
        locked { access.signedIn(refresh = false)?.let { send(it, first = null) } }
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

    private suspend fun send(
        signedIn: MalSignedIn,
        first: MalPending?,
    ) {
        var current = signedIn
        var refreshed = false
        for (pending in queue.all().sortedByDescending { it == first }) {
            if (pending.userId != current.userId) {
                queue.remove(pending.animeId)
                settled(pending, sent = null)
                continue
            }
            // A show whose ID AniList hasn't given yet waits for it.
            val malId = pending.malId ?: ids.malId(pending.animeId) ?: continue
            var outcome = sendOne(current.accessToken, malId, pending)
            if ((outcome as? Outcome.Failed)?.error == AniListError.SignedOut && !refreshed) {
                refreshed = true
                current = access.signedIn(refresh = true)?.takeIf { it.userId == pending.userId } ?: return
                outcome = sendOne(current.accessToken, malId, pending)
            }
            when (outcome) {
                is Outcome.Done -> {
                    queue.remove(pending.animeId)
                    settled(pending, outcome.sent)
                }

                is Outcome.Failed -> {
                    AppLog.w(TAG, "MyAnimeList change not sent: ${outcome.error.kind}")
                    when (outcome.error.retry) {
                        // MyAnimeList can't be reached, is down or won't take more now, so the rest would only wait to
                        // fail too.
                        MalRetry.Later -> {
                            return
                        }

                        MalRetry.Next -> {
                            continue
                        }

                        MalRetry.Never -> {
                            queue.remove(pending.animeId)
                            settled(pending, sent = null)
                        }
                    }
                }
            }
        }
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
    ): Boolean {
        var result = putBackOnce(signedIn.accessToken, undo)
        if (result == PutBack.Failed(AniListError.SignedOut)) {
            val refreshed = access.signedIn(refresh = true)?.takeIf { it.userId == undo.userId } ?: return false
            result = putBackOnce(refreshed.accessToken, undo)
        }
        if (result is PutBack.Failed) AppLog.w(TAG, "MyAnimeList undo not sent: ${result.error.kind}")
        return result == PutBack.Done
    }

    // Done once it's put back. Changed when MyAnimeList changed since, so it can't be. Otherwise why it failed.
    private suspend fun putBackOnce(
        token: String,
        undo: Undo.Sent,
    ): PutBack {
        val now =
            when (val read = client.show(token, undo.malId)) {
                is AniListResult.Success -> read.value.entry
                is AniListResult.Failure -> return PutBack.Failed(read.error)
            }
        val after = undo.after
        val unchanged =
            if (after == null) {
                now == null
            } else {
                now != null && now.status == after.status && now.progress == after.progress && now.repeat == after.repeat
            }
        if (!unchanged) return PutBack.Changed
        val before = undo.before
        val putBack = if (before == null) client.remove(token, undo.malId) else client.restore(token, undo.malId, before)
        return (putBack as? AniListResult.Failure)?.let { PutBack.Failed(it.error) } ?: PutBack.Done
    }

    // Done once MyAnimeList needs nothing more, with what Undo puts back if anything changed. Otherwise why it failed.
    // The changes waiting for the show go as one, judged in turn against the entry as each before it left it.
    private suspend fun sendOne(
        token: String,
        malId: Int,
        pending: MalPending,
    ): Outcome {
        val show =
            when (val read = client.show(token, malId)) {
                is AniListResult.Success -> read.value
                is AniListResult.Failure -> return Outcome.Failed(read.error)
            }
        val entry = show.entry
        // A removal takes the show off first, and what came after it starts again from nothing.
        val removedAt = pending.changes.lastIndexOf(MalChange.Removed)
        val removes = removedAt >= 0 && entry != null
        if (removes) (client.remove(token, malId) as? AniListResult.Failure)?.let { return Outcome.Failed(it.error) }
        val from = if (removedAt >= 0) show.copy(entry = null) else show
        val removed = Undo.Sent(pending.userId, malId, entry, after = null).takeIf { removes }
        val (update, final) = merged(from, pending.changes.drop(removedAt + 1), today()) ?: return Outcome.Done(removed)
        val after = Applied(final.status, final.progress, final.repeat)
        return client.save(token, malId, update).outcome { Undo.Sent(pending.userId, malId, entry, after) }
    }
}

// [changes] to [show] as one update, with the entry it leaves, or null when they leave the entry as it is.
private fun merged(
    show: ShowEntry,
    changes: List<MalChange>,
    today: ListDate,
): Pair<ProgressUpdate, ListEntry>? {
    var now = show
    var merged: ProgressUpdate? = null
    for (change in changes) {
        val update = update(now, change, today) ?: continue
        merged = merged?.then(update) ?: update
        now = now.copy(entry = now.entry.after(update))
    }
    val final = now.entry
    if (merged == null || final == null || final == show.entry) return null
    return merged to final
}

// What [change] alone changes on [show], or null when nothing does.
private fun update(
    show: ShowEntry,
    change: MalChange,
    today: ListDate,
): ProgressUpdate? {
    val entry = show.entry
    return when (change) {
        is MalChange.Watched -> {
            progressUpdate(show, change.episode, today)
        }

        is MalChange.Status -> {
            statusUpdate(show, change.to, today)
        }

        is MalChange.MarkedWatched -> {
            markedUpdate(show, change.upTo, today)
        }

        is MalChange.MarkedUnwatched -> {
            ProgressUpdate(change.episode - 1, null, null).takeIf {
                entry != null &&
                    entry.progress >= change.episode
            }
        }

        is MalChange.MovedBack -> {
            ProgressUpdate(change.progress, null, null).takeIf { entry != null && entry.progress != change.progress }
        }

        MalChange.Removed -> {
            null
        }
    }
}

// [next] saved after this one. Each saves only the fields it has, so the later one wins each field it has.
private fun ProgressUpdate.then(next: ProgressUpdate) =
    ProgressUpdate(
        next.progress,
        next.status ?: status,
        next.startedAt ?: startedAt,
        next.completedAt ?: completedAt,
        next.repeat ?: repeat,
    )

// The entry once [update] is saved over it. A show that wasn't on the list is added as Watching unless it says otherwise.
private fun ListEntry?.after(update: ProgressUpdate): ListEntry {
    val base = this ?: ListEntry(ListStatus.WATCHING, 0, hasStartDate = false)
    val startedAt = update.startedAt?.let { EntryDate(it.year, it.month, it.day) }
    val completedAt = update.completedAt?.let { EntryDate(it.year, it.month, it.day) }
    return base.copy(
        status = update.status ?: base.status,
        progress = update.progress,
        hasStartDate = base.hasStartDate || startedAt != null,
        startedAt = startedAt ?: base.startedAt,
        hasFinishDate = base.hasFinishDate || completedAt != null,
        completedAt = completedAt ?: base.completedAt,
        repeat = update.repeat ?: base.repeat,
    )
}

/**
 * [change] added to the [MalChange]s waiting for a show. A removal leaves nothing before it to send, and an episode
 * watched replaces the one waiting just before it, unless that's a later one.
 */
private fun List<MalChange>.then(change: MalChange): List<MalChange> {
    val last = lastOrNull()
    return when {
        change == MalChange.Removed -> listOf(change)
        change is MalChange.Watched && last is MalChange.Watched -> if (last.episode >= change.episode) this else dropLast(1) + change
        else -> this + change
    }
}

// What a change set on MyAnimeList, as Undo checks it's still there.
private data class Applied(
    val status: ListStatus,
    val progress: Int,
    val repeat: Int,
)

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
        val after: Applied?,
        val replaced: MalPending? = null,
    ) : Undo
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
