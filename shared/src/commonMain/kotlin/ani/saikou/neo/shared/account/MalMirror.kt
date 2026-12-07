package ani.saikou.neo.shared.account

import ani.saikou.neo.shared.catalogue.AniListError
import ani.saikou.neo.shared.catalogue.AniListResult
import ani.saikou.neo.shared.crash.CrashContext
import ani.saikou.neo.shared.log.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.IOException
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

/** [change] to AniList show [animeId], MyAnimeList's [malId], made while [userId] was connected, waiting to be sent. */
public data class MalPending(
    val animeId: Int,
    val malId: Int,
    val userId: Long,
    val change: MalChange,
)

/** Changes waiting to reach MyAnimeList, one per show. */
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
 * MyAnimeList entry. It runs in [scope] on its own lock, so it never holds AniList up, and a change it can't send waits
 * in [queue] for the next try, only for the same MyAnimeList user. The latest change to each show that had a notice can
 * be undone, while MyAnimeList still shows what it set.
 */
public class MalMirror(
    private val scope: CoroutineScope,
    private val access: MalAccess,
    private val client: MalListClient,
    private val queue: MalQueue,
    private val ids: MalIds,
    private val today: () -> ListDate,
) : ListMirror {
    private val lock = Mutex()

    // What Undo puts back for each show's latest change with a notice. Kept in memory only, as the notice is. Only read
    // and written under the lock.
    private val undos = mutableMapOf<Int, Undo>()

    /** AniList says [animeId] is [malId] on MyAnimeList. Kept only while MyAnimeList is connected. */
    override fun learned(
        animeId: Int,
        malId: Int?,
    ) {
        if (malId == null) return
        locked {
            if (access.signedIn(refresh = false) != null && ids.malId(animeId) != malId) ids.remember(animeId, malId)
        }
    }

    /** The TV made [change] to [animeId] on AniList. [noticed] when a notice with Undo says so. */
    override fun changed(
        animeId: Int,
        change: MalChange,
        noticed: Boolean,
    ) {
        locked {
            // A newer change, with a notice or not, is the one MyAnimeList shows now, so an older notice can't undo it.
            undos.remove(animeId)
            val signedIn = access.signedIn(refresh = false) ?: return@locked
            val malId = ids.malId(animeId) ?: return@locked
            val waiting = queue.all().firstOrNull { it.animeId == animeId && it.userId == signedIn.userId }
            val pending = MalPending(animeId, malId, signedIn.userId, change)
            // Watching an earlier episode again doesn't replace a later one still waiting.
            val earlier = waiting?.change is MalChange.Watched && change is MalChange.Watched && waiting.change.episode > change.episode
            if (!earlier) {
                queue.put(pending)
                if (noticed) undos[animeId] = Undo.Waiting(pending, replaced = waiting)
            }
            send(signedIn, first = pending)
        }
    }

    /**
     * Puts back [animeId]'s latest change with a notice: one still waiting comes out of the queue, with the one it
     * replaced back in its place, and one sent puts the entry back as it was read, while MyAnimeList still shows what it
     * set. One that can't go ahead is dropped.
     */
    override fun undo(animeId: Int) {
        locked {
            val undo = undos.remove(animeId) ?: return@locked
            val signedIn = access.signedIn(refresh = false)?.takeIf { it.userId == undo.userId } ?: return@locked
            when (undo) {
                is Undo.Waiting -> {
                    // Gone from the queue since, it was sent or dropped, and there's nothing here to take back.
                    if (undo.pending !in queue.all()) return@locked
                    undo.replaced?.let { queue.put(it) } ?: queue.remove(animeId)
                }

                is Undo.Sent -> {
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

    private fun locked(work: suspend () -> Unit) {
        scope.launch {
            try {
                lock.withLock { work() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                // A queue or ID file that can't be read or written. What's waiting is tried next time.
                failed(e)
            } catch (e: IllegalStateException) {
                // Such as a second store open on the same file.
                failed(e)
            }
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
            var outcome = sendOne(current.accessToken, pending)
            if ((outcome as? Outcome.Failed)?.error == AniListError.SignedOut && !refreshed) {
                refreshed = true
                current = access.signedIn(refresh = true)?.takeIf { it.userId == pending.userId } ?: return
                outcome = sendOne(current.accessToken, pending)
            }
            when (outcome) {
                is Outcome.Done -> {
                    queue.remove(pending.animeId)
                    settled(pending, outcome.sent)
                }

                is Outcome.Failed -> {
                    AppLog.w(TAG, "MyAnimeList change not sent: ${outcome.error.kind}")
                    // MyAnimeList can't be reached, or won't take more now, so the rest would only wait to fail too.
                    if (outcome.error.worthRetrying) return
                    queue.remove(pending.animeId)
                    settled(pending, sent = null)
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
    private suspend fun sendOne(
        token: String,
        pending: MalPending,
    ): Outcome {
        val show =
            when (val read = client.show(token, pending.malId)) {
                is AniListResult.Success -> read.value
                is AniListResult.Failure -> return Outcome.Failed(read.error)
            }
        val entry = show.entry
        if (pending.change == MalChange.Removed) {
            if (entry == null) return Outcome.Done(sent = null)
            return client.remove(token, pending.malId).outcome { Undo.Sent(pending.userId, pending.malId, entry, after = null) }
        }
        val update =
            when (val change = pending.change) {
                is MalChange.Watched -> {
                    progressUpdate(show, change.episode, today())
                }

                is MalChange.Status -> {
                    statusUpdate(show, change.to, today())
                }

                is MalChange.MarkedWatched -> {
                    markedUpdate(show, change.upTo, today())
                }

                is MalChange.MarkedUnwatched -> {
                    ProgressUpdate(change.episode - 1, null, null).takeIf {
                        entry != null &&
                            entry.progress >= change.episode
                    }
                }

                is MalChange.MovedBack -> {
                    ProgressUpdate(change.progress, null, null).takeIf {
                        entry != null &&
                            entry.progress != change.progress
                    }
                }

                MalChange.Removed -> {
                    null
                }
            } ?: return Outcome.Done(sent = null)
        val after = Applied(update.status ?: entry?.status ?: ListStatus.WATCHING, update.progress, update.repeat ?: entry?.repeat ?: 0)
        return client.save(token, pending.malId, update).outcome { Undo.Sent(pending.userId, pending.malId, entry, after) }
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

private val AniListError.worthRetrying: Boolean
    get() =
        when (this) {
            is AniListError.Network, is AniListError.RateLimited, AniListError.SignedOut -> true
            is AniListError.Http -> statusCode >= 500 || statusCode == 408
            is AniListError.Unexpected -> false
        }
