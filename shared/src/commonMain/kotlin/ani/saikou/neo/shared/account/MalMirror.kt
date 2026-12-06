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

    /** "Where to pick up" set the progress back to [progress] (ADR 0050). */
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
 * in [queue] for the next try, only for the same MyAnimeList user.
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

    /** The TV made [change] to [animeId] on AniList. */
    override fun changed(
        animeId: Int,
        change: MalChange,
    ) {
        locked {
            val signedIn = access.signedIn(refresh = false) ?: return@locked
            val malId = ids.malId(animeId) ?: return@locked
            val waiting = queue.all().firstOrNull { it.animeId == animeId && it.userId == signedIn.userId }
            val pending = MalPending(animeId, malId, signedIn.userId, change)
            // Watching an earlier episode again doesn't replace a later one still waiting.
            val earlier = waiting?.change is MalChange.Watched && change is MalChange.Watched && waiting.change.episode > change.episode
            if (!earlier) queue.put(pending)
            send(signedIn, first = pending)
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
                continue
            }
            var failure = sendOne(current.accessToken, pending)
            if (failure == AniListError.SignedOut && !refreshed) {
                refreshed = true
                current = access.signedIn(refresh = true)?.takeIf { it.userId == pending.userId } ?: return
                failure = sendOne(current.accessToken, pending)
            }
            if (failure == null) {
                queue.remove(pending.animeId)
                continue
            }
            AppLog.w(TAG, "MyAnimeList change not sent: ${failure.kind}")
            // MyAnimeList can't be reached, or won't take more now, so the rest would only wait to fail too.
            if (failure.worthRetrying) return
            queue.remove(pending.animeId)
        }
    }

    // Null once MyAnimeList needs nothing more. Otherwise why it failed.
    private suspend fun sendOne(
        token: String,
        pending: MalPending,
    ): AniListError? {
        val show =
            when (val read = client.show(token, pending.malId)) {
                is AniListResult.Success -> read.value
                is AniListResult.Failure -> return read.error
            }
        val entry = show.entry
        if (pending.change == MalChange.Removed) {
            return if (entry == null) null else (client.remove(token, pending.malId) as? AniListResult.Failure)?.error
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
            } ?: return null
        return (client.save(token, pending.malId, update) as? AniListResult.Failure)?.error
    }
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
