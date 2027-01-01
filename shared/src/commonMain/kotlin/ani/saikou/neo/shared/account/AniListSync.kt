package ani.saikou.neo.shared.account

import ani.saikou.neo.shared.catalogue.AniListError
import ani.saikou.neo.shared.catalogue.AniListResult
import ani.saikou.neo.shared.catalogue.AnimeTitle
import ani.saikou.neo.shared.crash.CrashContext
import ani.saikou.neo.shared.home.YourList
import ani.saikou.neo.shared.library.EntryDetails
import ani.saikou.neo.shared.library.EntryEdits
import ani.saikou.neo.shared.log.AppLog
import ani.saikou.neo.shared.settings.Settings
import ani.saikou.neo.shared.settings.UpdateAniList
import ani.saikou.neo.shared.settings.sends
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.concurrent.Volatile
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random
import kotlin.time.Clock

/**
 * The [changes] to [animeId] made on this TV while signed in as [userId], oldest first, waiting to reach AniList as one
 * write (ADR 0090). [madeAt], in seconds since 1970, is when the first was made, so the oldest show goes first.
 */
public data class AniListPending(
    val animeId: Int,
    val userId: Int,
    val changes: List<MalChange>,
    val madeAt: Long = 0,
) {
    /** The latest episode watched among the changes, for the notice. */
    val episode: Int? get() = changes.filterIsInstance<MalChange.Watched>().lastOrNull()?.episode
}

/** [show] as read from the list of the AniList user [userId]. */
public data class OnYourList(
    val userId: Int,
    val show: ShowEntry,
)

/**
 * [animeId] was set to [status] on the list of [userId] from this TV, or taken off it with null, and its progress is now
 * [progress] where that's known, with the dates, rewatches and private in [details].
 */
public data class ListChange(
    val animeId: Int,
    val status: ListStatus?,
    val userId: Int,
    val progress: Int? = null,
    val details: EntryDetails? = null,
)

// How the entry is now, for the screens that show it.
private fun ListEntry?.changed(
    animeId: Int,
    userId: Int,
) = ListChange(animeId, this?.status, userId, this?.progress, this?.details)

/** What a change from this TV did to an entry, for the notice (ADR 0056). */
public sealed interface NoticeChange {
    /**
     * The entry is now [status] at [progress]. [byEpisode] when an episode was watched or marked, not a status picked.
     * [score], out of 100, and [private] when the TV set them.
     */
    public data class Updated(
        val status: ListStatus,
        val progress: Int,
        val byEpisode: Boolean,
        val score: Int? = null,
        val private: Boolean? = null,
    ) : NoticeChange

    public data object Removed : NoticeChange

    /** AniList couldn't be reached, so [pending] waits in the queue, in place of the changes it [replaced]. */
    public data class SavedForLater(
        val pending: AniListPending,
        val replaced: AniListPending?,
    ) : NoticeChange

    /** AniList refused a change for what it said, so it's gone. There's no Undo. */
    public data object Refused : NoticeChange

    /** [service] is back with [count] changes waiting, which now go out quietly (#786). There's no Undo. */
    public data class CatchingUp(
        val service: Service,
        val count: Int,
    ) : NoticeChange

    /**
     * Marking [episode] [watched] or unwatched from Details wasn't saved, so the marks went back, or AniList refused
     * [episode] watched in the player. There's no Undo.
     */
    public data class NotSaved(
        val episode: Int,
        val watched: Boolean,
    ) : NoticeChange
}

/**
 * The TV changed [animeId] on the list of [userId], as [change] says. [before] is the entry as it was, or null when the
 * show wasn't on the list, which Undo puts back. [fromWatching] when the player made it, so it waits for Up next.
 */
public data class ListNotice(
    val animeId: Int,
    val userId: Int,
    val title: AnimeTitle?,
    val change: NoticeChange,
    val before: ListEntry?,
    val fromWatching: Boolean = false,
    /** The show's cover, where AniList was asked about it. */
    val coverImageUrl: String? = null,
)

/** Marking episodes watched or unwatched from Details (ADR 0052), for the user whose entry was read. */
public interface WatchedEpisodes : YourListEntries {
    /**
     * Moves the progress to [upTo], as watching it would. False if it wasn't saved, or someone else is signed in, and then
     * a notice names [title].
     */
    public suspend fun markWatched(
        animeId: Int,
        upTo: Int,
        forUser: Int,
        title: AnimeTitle? = null,
    ): Boolean

    /** Sets the progress to the episode before [episode], and nothing else. */
    public suspend fun markUnwatched(
        animeId: Int,
        episode: Int,
        forUser: Int,
        title: AnimeTitle? = null,
    ): Boolean
}

/** How watching in the player reaches AniList, behind the Update AniList setting (ADR 0053). */
public interface WatchingUpdates {
    /** [episode] of [animeId], called [title], counts as watched in the player. */
    public fun watching(
        animeId: Int,
        episode: Int,
        title: AnimeTitle? = null,
    )

    /** The user to ask before [animeId]'s first episode goes to AniList, or null when there's nothing to ask. */
    public suspend fun asksFirst(animeId: Int): Int?

    /** [forUser] answered whether to [update] AniList for [animeId]. Yes sends [episode] too. */
    public fun answer(
        animeId: Int,
        forUser: Int,
        update: Boolean,
        episode: Int,
        title: AnimeTitle? = null,
    )
}

/** Each user's answer to "Update AniList as you watch?" for a show, kept on this TV. */
public interface ShowAnswers {
    public suspend fun answer(
        userId: Int,
        animeId: Int,
    ): Boolean?

    public suspend fun save(
        userId: Int,
        animeId: Int,
        update: Boolean,
    )
}

/** Where each list change the TV makes is copied, such as MyAnimeList (ADR 0082). Calls return at once. */
public interface ListMirror {
    /** AniList says [animeId] is [malId] on MyAnimeList. */
    public fun learned(
        animeId: Int,
        malId: Int?,
    )

    /** The TV made [change] to [animeId]. [noticed] when a notice with Undo says so, so it can be undone too. */
    public fun changed(
        animeId: Int,
        change: MalChange,
        noticed: Boolean = false,
    )

    /**
     * The TV made [changes] to [animeId] as one, so they're kept as one too. Not [checked] when AniList hasn't said yet
     * whether the show is private, so they wait for [listed] (ADR 0107).
     */
    public fun changed(
        animeId: Int,
        changes: List<MalChange>,
        noticed: Boolean,
        checked: Boolean = true,
    ) {
        changes.forEach { changed(animeId, it, noticed) }
    }

    /** AniList says whether the user's entry for [animeId] is [private]. What waits for a private show is dropped. */
    public fun listed(
        animeId: Int,
        private: Boolean,
    )

    /** Sends what's waiting. */
    public fun flush()

    /** Undo was pressed on the notice for [animeId]'s latest change, so that's put back too, where it still can be. */
    public fun undo(animeId: Int)
}

/** Changes waiting to reach AniList, one entry per show. */
public interface SyncQueue {
    public suspend fun all(): List<AniListPending>

    /** Keeps [pending] in place of any changes waiting for the same show. */
    public suspend fun put(pending: AniListPending)

    public suspend fun remove(animeId: Int)
}

/**
 * Sends the signed-in user's list changes to AniList, following ADRs 0047, 0048, 0051, 0052, 0087 and 0090. Every change
 * is written to [queue] first, merged with what waits for the show, and that is the commit: the call returns at once and
 * the screen never waits on the network. One sender then writes each show's changes as one save, judged against AniList's
 * entry at that time, oldest first, in [scope]. While AniList is down it backs off and asks one cheap question instead of
 * the whole queue ([schedule]), and sending stays inside [budget]. Changes only go while the same user is signed in. The
 * [settings] gate it (ADR 0053): Update AniList decides what watching sends, with [answers] for Ask for each show, and
 * private mode stops every write. Each change it makes drops the [yourList] kept for Home and Details. Each one is
 * handed to [mirror] as it's made, whether or not AniList is up.
 */
public class AniListSync(
    private val scope: CoroutineScope,
    private val account: suspend () -> SignedInAccount?,
    private val client: ProgressClient,
    private val queue: SyncQueue,
    private val today: () -> ListDate,
    /** The time now, in seconds since 1970. */
    private val now: () -> Long = { Clock.System.now().epochSeconds },
    private val settings: suspend () -> Settings = { Settings() },
    private val answers: ShowAnswers? = null,
    private val yourList: YourList? = null,
    private val mirror: ListMirror? = null,
    private val health: ServiceHealth? = null,
    private val budget: RequestBudget? = null,
    /** The time now, in milliseconds, for backing off. */
    private val nowMillis: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    random: () -> Double = { Random.nextDouble() },
) : WatchedEpisodes,
    WatchingUpdates,
    EntryEdits {
    // Reading and changing the queue. Short, and never held across a request, so a change is never kept waiting by a send.
    private val queueLock = Mutex()

    // One sender at a time.
    private val sendLock = Mutex()
    private val changed = MutableSharedFlow<ListChange>(extraBufferCapacity = CHANGES_KEPT, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    override val changes: SharedFlow<ListChange> = changed.asSharedFlow()

    private val noticed = MutableSharedFlow<ListNotice>(extraBufferCapacity = CHANGES_KEPT, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Each change the TV makes to the list, for the notice with Undo (ADR 0056). Changes sent later from the queue say nothing. */
    public val notices: SharedFlow<ListNotice> = noticed.asSharedFlow()

    // The last entry read for each show, for the list button and marks while AniList can't be reached.
    private val known = MutableStateFlow<Map<Int, ShowEntry>>(emptyMap())

    // Changes made since the last try, which the try says something about. Changed with the queue, under [queueLock].
    private val told = MutableStateFlow<List<Told>>(emptyList())

    // The changes being sent right now, which Undo can no longer take out of the queue.
    @Volatile
    private var inFlight: AniListPending? = null

    // How many times each show's changes failed for a reason about the show alone. Only the sender uses it.
    private val showFailures = mutableMapOf<Int, Int>()

    private val schedule =
        SendSchedule(
            scope,
            nowMillis,
            waiting = { waiting() },
            attempt = { attempt() },
            probe = { probe() },
            cameBack = { cameBack() },
            failed = { recovered(it) },
            random = random,
        )

    /**
     * [episode] of [animeId] was watched. With no account on the TV, or one other than [forUser] where that's given,
     * nothing happens. Watched in the player, a notice says what changed, with the show's [title] for when AniList can't
     * be reached.
     */
    public fun watched(
        animeId: Int,
        episode: Int,
        forUser: Int? = null,
        title: AnimeTitle? = null,
        inPlayer: Boolean = false,
    ) {
        scope.launch {
            val spec = ToldSpec(title, byEpisode = true, fromWatching = true, NoticeChange.NotSaved(episode, watched = true))
            guarded { submit(forUser, animeId, MalChange.Watched(episode), spec.takeIf { inPlayer }, noticed = inPlayer) }
        }
    }

    /**
     * Puts back what [notice] changed, while AniList still shows what the TV set and the same user is signed in. Saved for
     * later, it takes the change out of the queue instead. With AniList out of reach, putting it back waits for it too
     * (ADR 0090). False if nothing was put back.
     */
    public suspend fun undo(notice: ListNotice): Boolean {
        val change = notice.change
        if (change is NoticeChange.NotSaved || change is NoticeChange.Refused || change is NoticeChange.CatchingUp) return false
        // The mirror is put back whether or not AniList is, and what the notice says is AniList's alone (ADR 0082).
        guarded {
            if (account()?.profile?.id == notice.userId && !settings().privateMode) mirror?.undo(notice.animeId)
            true
        }
        if (change is NoticeChange.SavedForLater) {
            return guarded {
                queueLock.withLock {
                    if (account()?.profile?.id != notice.userId || settings().privateMode) return@withLock false
                    // Sent since, it's on AniList and no longer here to take back.
                    val waiting = queue.all().firstOrNull { it.animeId == notice.animeId && it.userId == notice.userId }
                    if (waiting != change.pending || inFlight == waiting) return@withLock false
                    told.update { list -> list.filterNot { it.pending == waiting } }
                    change.replaced?.let { queue.put(it) } ?: queue.remove(notice.animeId)
                    true
                }
            }
        }
        return guarded {
            val signedIn = account()
            if (signedIn?.profile?.id != notice.userId || settings().privateMode) return@guarded false
            val before = notice.before
            val after =
                (change as? NoticeChange.Updated)?.let {
                    AppliedEntry(it.status, it.progress, before?.repeat ?: 0, it.score ?: before?.score, it.private)
                }
            val restore = MalChange.Restored(before, after)
            val unreachable = health?.state(Service.ANILIST) is ServiceState.Down
            // With AniList up, it's put back now and says whether it could be. Down or failing, it waits.
            // While the sender is busy, a restore sent now could cross a change it's sending, so it joins the queue instead.
            val sentNow =
                if (unreachable || !sendLock.tryLock()) {
                    null
                } else {
                    try {
                        sendRestore(signedIn, notice, restore)
                    } finally {
                        sendLock.unlock()
                    }
                }
            if (sentNow != null) return@guarded sentNow
            (enqueue(notice.animeId, signedIn.profile.id, listOf(restore), spec = null) != null).also { if (it) schedule.poke() }
        }
    }

    // True once it's put back, false if AniList changed since, null if AniList couldn't be reached.
    private suspend fun sendRestore(
        signedIn: SignedInAccount,
        notice: ListNotice,
        restore: MalChange.Restored,
    ): Boolean? {
        if (signedIn.token.expiresAtEpochSeconds <= now()) return null
        val read = reported(client.showEntry(signedIn.token, notice.animeId))
        if (read is AniListResult.Failure) return if (read.error.retry == Retry.Later) null else false
        val show = (read as AniListResult.Success).value
        if (!matches(show.entry, restore)) return false
        val failure = putBack(signedIn.token, notice.animeId, show.entry, restore)
        if (failure != null) return if (failure.retry == Retry.Later) null else false
        // One still waiting would change it again.
        queueLock.withLock {
            if (queue.all().any { it.animeId == notice.animeId && it.userId == notice.userId }) queue.remove(notice.animeId)
        }
        listChanged(restore.before.changed(notice.animeId, notice.userId))
        return true
    }

    /**
     * Sets [animeId]'s progress back to [progress], as asked for where AniList is further on than this TV (ADR 0050). It's
     * kept and sent like any change, and only while [forUser], whose list was read, is signed in. What waited for the show
     * comes first, so this one wins. False if it wasn't kept, so Details asks again.
     */
    public suspend fun movedBack(
        animeId: Int,
        progress: Int,
        forUser: Int?,
    ): Boolean = guarded { submit(forUser ?: return@guarded false, animeId, MalChange.MovedBack(progress), spec = null, noticed = false) }

    /**
     * [animeId] and the signed-in user's entry for it, for the list button. The changes still waiting for it are applied,
     * so it shows what the TV has done. Null when signed out, with an expired token, or when AniList can't be reached and
     * the show hasn't been read yet.
     */
    override suspend fun entry(animeId: Int): OnYourList? {
        // In private mode the list button and marks hide, as when AniList can't be reached.
        if (settings().privateMode) return null
        val signedIn = liveAccount() ?: return null
        val show =
            when (val read = reported(client.showEntry(signedIn.token, animeId))) {
                is AniListResult.Success -> read.value.also { remember(animeId, it) }
                is AniListResult.Failure -> if (read.error.retry == Retry.Later) known.value[animeId] else null
            } ?: return null
        mirror?.learned(animeId, show.malId)
        mirror?.listed(animeId, show.private)
        return OnYourList(signedIn.profile.id, withWaiting(show, animeId, signedIn.profile.id))
    }

    override suspend fun changeStatus(
        animeId: Int,
        to: ListStatus,
        forUser: Int,
    ): Boolean = guarded { submit(forUser, animeId, MalChange.Status(to), ToldSpec(), noticed = true) }

    /** The progress and nothing else changes. [to] stays within 0 and the episode count where AniList knows it (ADR 0087). */
    override suspend fun changeProgress(
        animeId: Int,
        to: Int,
        forUser: Int,
    ): Boolean = guarded { submit(forUser, animeId, MalChange.MovedBack(to), ToldSpec(), noticed = true) }

    /** Only the score changes, and MyAnimeList never gets it (ADR 0082). */
    override suspend fun changeScore(
        animeId: Int,
        score: Int,
        forUser: Int,
    ): Boolean = guarded { submit(forUser, animeId, MalChange.Scored(score), ToldSpec(), noticed = true) }

    override suspend fun changeEntry(
        animeId: Int,
        changes: List<MalChange>,
        forUser: Int,
    ): Boolean = changes.isEmpty() || guarded { submit(forUser, animeId, changes, ToldSpec(), noticed = true) }

    /** Takes [animeId] off the list of [forUser], and drops what waited for it, which would add it back. */
    override suspend fun remove(
        animeId: Int,
        forUser: Int,
    ): Boolean = guarded { submit(forUser, animeId, MalChange.Removed, ToldSpec(), noticed = true) }

    override suspend fun markWatched(
        animeId: Int,
        upTo: Int,
        forUser: Int,
        title: AnimeTitle?,
    ): Boolean =
        guarded {
            val spec = ToldSpec(title, byEpisode = true, notSaved = NoticeChange.NotSaved(upTo, watched = true))
            submit(forUser, animeId, MalChange.MarkedWatched(upTo), spec, noticed = true)
        }

    override suspend fun markUnwatched(
        animeId: Int,
        episode: Int,
        forUser: Int,
        title: AnimeTitle?,
    ): Boolean =
        guarded {
            val spec = ToldSpec(title, byEpisode = true, notSaved = NoticeChange.NotSaved(episode, watched = false))
            submit(forUser, animeId, MalChange.MarkedUnwatched(episode), spec, noticed = true)
        }

    /** Off sends nothing, and Ask only sends once the show is answered yes. Changes already queued go either way. */
    override fun watching(
        animeId: Int,
        episode: Int,
        title: AnimeTitle?,
    ) {
        // A settings file that can't be read sends nothing.
        scope.launch {
            guarded {
                val signedIn = account() ?: return@guarded false
                val updateAniList = settings().updateAniList
                // Only Ask needs the show's answer.
                val answer = if (updateAniList == UpdateAniList.ASK) answers?.answer(signedIn.profile.id, animeId) else null
                if (updateAniList.sends(answer)) {
                    watched(animeId, episode, signedIn.profile.id, title, inPlayer = true)
                } else {
                    schedule.poke()
                }
                true
            }
        }
    }

    override suspend fun asksFirst(animeId: Int): Int? {
        val now = settings()
        if (now.privateMode || now.updateAniList != UpdateAniList.ASK) return null
        val signedIn = account() ?: return null
        return signedIn.profile.id.takeIf { answers?.answer(it, animeId) == null }
    }

    override fun answer(
        animeId: Int,
        forUser: Int,
        update: Boolean,
        episode: Int,
        title: AnimeTitle?,
    ) {
        scope.launch {
            guarded {
                // Only the user who was asked can answer for their list.
                if (account()?.profile?.id != forUser || settings().privateMode) return@guarded false
                answers?.save(forUser, animeId, update)
                if (update) watched(animeId, episode, forUser, title, inPlayer = true)
                true
            }
        }
    }

    /** Tries the waiting changes now, such as when the app starts, comes to the front or the network changes. */
    public fun flush() {
        schedule.poke(urgent = true)
        mirror?.flush()
    }

    /**
     * Whether the sign-in on this TV still works, and what's waiting to go with it, or null signed out. AniList is asked,
     * unless the sign-in already ran out. A refusal only counts while AniList otherwise answers (ADR 0090).
     */
    public suspend fun checkSignIn(): SignInCheck? {
        val signedIn = account() ?: return null
        val standing =
            if (signedIn.token.expiresAtEpochSeconds <= now()) {
                SignInStanding.ENDED
            } else {
                budget?.await()
                val answer = reported(client.ping(signedIn.token))
                when {
                    answer is AniListResult.Success -> SignInStanding.WORKS

                    (answer as AniListResult.Failure).error == AniListError.SignedOut &&
                        health?.tokenRefusalMeansSignedOut(Service.ANILIST) != false -> SignInStanding.ENDED

                    else -> SignInStanding.NO_ANSWER
                }
            }
        return SignInCheck(standing, queue.all().count { it.userId == signedIn.profile.id })
    }

    // ---- Writing to the queue ----

    // Keeps [change] with what waits for [animeId] and sends it. The call returns once it's kept. False if nobody is signed
    // in as [forUser], or private mode is on. [spec] is how the try says what happened to it, if it does.
    private suspend fun submit(
        forUser: Int?,
        animeId: Int,
        change: MalChange,
        spec: ToldSpec?,
        noticed: Boolean,
    ): Boolean = submit(forUser, animeId, listOf(change), spec, noticed)

    // [changes] are kept as one, in one write, so none is kept without the rest.
    private suspend fun submit(
        forUser: Int?,
        animeId: Int,
        changes: List<MalChange>,
        spec: ToldSpec?,
        noticed: Boolean,
    ): Boolean {
        val signedIn = account() ?: return false
        if (forUser != null && signedIn.profile.id != forUser) return false
        if (settings().privateMode) return false
        val kept = enqueue(animeId, signedIn.profile.id, changes, spec, noticed) ?: return false
        // Nothing will ask AniList soon, so what it last said about the show being private counts (ADR 0107).
        if (schedule.holding || signedIn.token.expiresAtEpochSeconds <= now()) sayListed(animeId, kept.pending.changes)
        kept.sayNow?.let {
            AppLog.i(TAG, "A list change is kept for later while AniList can't be reached")
            savedForLater(it)
        }
        // The screen shows it now, without waiting for AniList (#782).
        if (health != null && health.state(Service.ANILIST) !is ServiceState.Up) showNow(kept.pending)
        schedule.poke()
        return true
    }

    private data class Kept(
        val pending: AniListPending,
        // Said saved for later at once, since nothing will try it soon.
        val sayNow: Told?,
    )

    // Merges [change] into the changes waiting for [animeId] and keeps them, or null when [userId] changed meanwhile. With
    // a [spec], the next try says what happened to it, or the notice goes now while AniList is down.
    private suspend fun enqueue(
        animeId: Int,
        userId: Int,
        added: List<MalChange>,
        spec: ToldSpec?,
        noticed: Boolean = false,
    ): Kept? =
        queueLock.withLock {
            if (account()?.profile?.id != userId) return@withLock null
            val waiting = queue.all().firstOrNull { it.animeId == animeId && it.userId == userId }
            val changes = added.fold(waiting?.changes.orEmpty()) { list, change -> list.then(change) }
            val pending = AniListPending(animeId, userId, changes, waiting?.madeAt?.takeIf { it > 0 } ?: now())
            // Watching an earlier episode again adds nothing to a later one still waiting.
            if (changes != waiting?.changes) queue.put(pending)
            // MyAnimeList gets it whether or not AniList does, except the score and private, which it never gets (ADR 0082). It's told
            // before a try can take the change, so the try's answer about the show being private always comes after.
            val mirrored = added.filter { it !is MalChange.Scored && it !is MalChange.Private && it !is MalChange.Restored }
            if (mirrored.isNotEmpty()) mirror?.changed(animeId, mirrored, noticed, checked = false)
            // The same episode again, from an earlier try, is still this change saved for later (#504).
            val fresh = waiting?.changes != changes || changes.lastOrNull() == added.last()
            val said = Told(pending, waiting, spec ?: return@withLock Kept(pending, null)).takeIf { fresh }
            when {
                said == null -> Kept(pending, null)
                schedule.holding -> Kept(pending, said)
                else -> Kept(pending, null).also { told.update { it + said } }
            }
        }

    // The show as the list shows it with [pending] done, from the last entry read, if there is one.
    private suspend fun showNow(pending: AniListPending) {
        val show = known.value[pending.animeId] ?: return
        val entry = withWaiting(show, pending.animeId, pending.userId).entry
        yourList?.forget()
        changed.tryEmit(entry.changed(pending.animeId, pending.userId))
    }

    // Tells the mirror whether [animeId] is private once [waiting] is done: as one of those set it, or else as AniList last
    // said, if it was asked since the app started.
    private fun sayListed(
        animeId: Int,
        waiting: List<MalChange>,
    ) {
        (waiting.private ?: known.value[animeId]?.private)?.let { mirror?.listed(animeId, it) }
    }

    private fun remember(
        animeId: Int,
        show: ShowEntry,
    ) {
        known.update { it + (animeId to show) }
    }

    // [show] with the changes waiting for it done.
    private suspend fun withWaiting(
        show: ShowEntry,
        animeId: Int,
        userId: Int,
    ): ShowEntry {
        val waiting = queue.all().firstOrNull { it.animeId == animeId && it.userId == userId } ?: return show
        val changes = waiting.changes
        val reset = changes.indexOfLast { it == MalChange.Removed || it is MalChange.Restored }
        val base = if (reset >= 0) show.copy(entry = (changes[reset] as? MalChange.Restored)?.before) else show
        val final = merged(base, changes.drop(reset + 1), today())?.second ?: base.entry
        return show.copy(entry = final)
    }

    // ---- Sending ----

    // Whether anything waits. A queue that can't be read is recorded, and tried again at the next start or change.
    private suspend fun waiting(): Boolean =
        try {
            queue.all().isNotEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Sending waiting changes failed", e)
            CrashContext.recovered(TAG, "Sending waiting changes failed", e)
            false
        }

    // The scheduler's try.
    private suspend fun attempt(): Attempt =
        try {
            sendLock.withLock { sendAll() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Such as a queue file that can't be read or written. What's waiting is tried next time, rather than
            // crashing the app.
            recovered(e)
            Attempt.Stalled
        }

    private fun recovered(e: Exception) {
        AppLog.w(TAG, "Sending waiting changes failed", e)
        CrashContext.recovered(TAG, "Sending waiting changes failed", e)
    }

    // One cheap question, for while AniList is down.
    private suspend fun probe(): Boolean =
        try {
            val signedIn = liveAccount()
            signedIn != null &&
                run {
                    budget?.await()
                    val answer = reported(client.ping(signedIn.token))
                    AppLog.i(TAG, if (answer is AniListResult.Success) "AniList answered again" else "AniList still isn't answering")
                    answer is AniListResult.Success
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Such as an account that can't be read. Still down, as far as sending goes.
            recovered(e)
            false
        }

    // AniList answered after being down, with changes waiting: one notice says so, then they go quietly (#786).
    private suspend fun cameBack() {
        val signedIn = account() ?: return
        val count = queue.all().count { it.userId == signedIn.profile.id }
        AppLog.i(TAG, "AniList is back with $count shows' changes waiting")
        if (count > 0) noticed.tryEmit(ListNotice(0, signedIn.profile.id, null, NoticeChange.CatchingUp(Service.ANILIST, count), null))
    }

    private suspend fun sendAll(): Attempt {
        val first = account() ?: return Attempt.Stalled
        // AniList would refuse an expired token. What's waiting stays, for when this user signs in again.
        if (first.token.expiresAtEpochSeconds <= now()) {
            sayKept()
            return Attempt.Stalled
        }
        // Oldest first (ADR 0090).
        val order = queue.all().sortedWith(compareBy<AniListPending> { it.madeAt })
        for (queued in order) {
            // Changes made before private mode, or left when it's turned on part way through, wait until it's off.
            if (settings().privateMode) return Attempt.Stalled
            // Signed out or someone else signed in meanwhile: nothing more goes with this token, and the next try
            // starts over for whoever is signed in now.
            // Compared by user: each read of the account is a new copy.
            if (account()?.profile?.id != first.profile.id) return Attempt.More
            if (queued.userId != first.profile.id) {
                dropOf(queued)
                continue
            }
            // As it is now, undone or with a newer change since the queue was read.
            val (pending, told) = takeNext(queued) ?: continue
            val failure =
                try {
                    sendOne(first.token, pending, told)
                } finally {
                    inFlight = null
                }
            if (failure == null) {
                showFailures.remove(pending.animeId)
                if (told == null) AppLog.i(TAG, "Sent a waiting list change")
                continue
            }
            // Something about this show only, tried a few times, is as good as refused, so it doesn't wait forever.
            val tries = if (failure.retry == Retry.Next) (showFailures[pending.animeId] ?: 0) + 1 else 0
            if (tries > 0) showFailures[pending.animeId] = tries
            val retry = if (tries >= SHOW_TRIES) Retry.Never else failure.retry
            AppLog.w(TAG, "List change not sent: $failure, ${if (retry == Retry.Never) "dropped" else "kept for later"}")
            if (retry == Retry.Never) {
                showFailures.remove(pending.animeId)
                // One kept for later is AniList being out of reach, which isn't for the app to fix.
                CrashContext.recovered(TAG, "List change not sent: ${failure.kind}, dropped")
                refused(pending, told)
                continue
            }
            told?.let { savedForLater(it) }
            // Something about this show only, so the rest still go.
            if (retry == Retry.Next) continue
            // AniList can't be reached, or won't take more now, so the rest would only wait to fail too.
            sayKept()
            return when {
                failure is AniListError.RateLimited -> Attempt.Limited(nowMillis() + failure.retryAfter.inWholeMilliseconds)
                failure == AniListError.SignedOut -> Attempt.Stalled
                else -> Attempt.Down
            }
        }
        // A notice about a change that's no longer waiting, such as one undone, has nothing left to say.
        queueLock.withLock {
            val left = queue.all()
            told.update { list -> list.filter { t -> left.any { it.animeId == t.pending.animeId && it.userId == t.pending.userId } } }
        }
        return Attempt.Sent
    }

    // [queued]'s show as it waits now, with the notice the try owes for it, marked as being sent. Null if nothing waits.
    private suspend fun takeNext(queued: AniListPending): Pair<AniListPending, Told?>? =
        queueLock.withLock {
            val current = queue.all().firstOrNull { it.animeId == queued.animeId && it.userId == queued.userId }
            val same: (Told) -> Boolean = { it.pending.animeId == queued.animeId && it.pending.userId == queued.userId }
            val mine = told.getAndUpdate { list -> list.filterNot(same) }.lastOrNull(same)
            inFlight = current
            current?.let { it to mine }
        }

    // Every notice still owed says the change is kept for later.
    private suspend fun sayKept() {
        queueLock.withLock { told.getAndUpdate { emptyList() } }.forEach(::savedForLater)
    }

    private suspend fun dropOf(pending: AniListPending) {
        queueLock.withLock {
            if (queue.all().any { it.animeId == pending.animeId && it.userId == pending.userId }) queue.remove(pending.animeId)
        }
    }

    // AniList refused [pending] for what it said, so it's gone. A change that replaced earlier ones waiting puts them back.
    private suspend fun refused(
        pending: AniListPending,
        told: Told?,
    ) {
        queueLock.withLock {
            val current = queue.all().firstOrNull { it.animeId == pending.animeId && it.userId == pending.userId }
            if (current == pending) {
                told
                    ?.takeIf { it.pending == pending }
                    ?.waiting
                    ?.takeIf { it != pending }
                    ?.let { queue.put(it) }
                    ?: queue.remove(pending.animeId)
            }
        }
        val spec = told?.spec
        // It has nothing to undo, so it isn't counted as a notice for the mirror.
        val notice =
            ListNotice(
                pending.animeId,
                pending.userId,
                spec?.title,
                spec?.notSaved ?: NoticeChange.Refused,
                null,
                spec?.fromWatching ?: false,
            )
        noticed.tryEmit(notice)
    }

    // Takes [pending] off the queue once it's sent. If a newer change joined it while it was in flight, that stays, and goes
    // next, judged against what was saved.
    private suspend fun sent(pending: AniListPending) {
        queueLock.withLock {
            val current = queue.all().firstOrNull { it.animeId == pending.animeId && it.userId == pending.userId }
            val sentCount = pending.changes.size
            when {
                current == pending -> {
                    queue.remove(pending.animeId)
                }

                // Only the newer changes are left to send. Sending the rest again could undo them, as a removal would.
                current != null && current.changes.size > sentCount && current.changes.take(sentCount) == pending.changes -> {
                    queue.put(current.copy(changes = current.changes.drop(sentCount)))
                }
            }
        }
    }

    private fun savedForLater(told: Told) {
        notify(
            ListNotice(
                told.pending.animeId,
                told.pending.userId,
                // From the list button there's no title with the change, but the show was read to put the button up.
                told.spec.title ?: known.value[told.pending.animeId]?.title,
                NoticeChange.SavedForLater(told.pending, told.waiting),
                null,
                fromWatching = told.spec.fromWatching,
            ),
        )
    }

    // Null once the changes need nothing more: they were saved, or AniList is already there. Otherwise why it failed.
    private suspend fun sendOne(
        token: AniListToken,
        pending: AniListPending,
        told: Told?,
    ): AniListError? {
        budget?.await()
        val show =
            when (val read = reported(client.showEntry(token, pending.animeId))) {
                is AniListResult.Success -> {
                    read.value
                }

                is AniListResult.Failure -> {
                    sayListed(pending.animeId, pending.changes)
                    return read.error
                }
            }
        remember(pending.animeId, show)
        mirror?.learned(pending.animeId, show.malId)
        mirror?.listed(pending.animeId, pending.changes.private ?: show.private)
        val changes = pending.changes
        // A removal or an Undo takes the entry back to a known place first, and what came after starts from there.
        val reset = changes.indexOfLast { it == MalChange.Removed || it is MalChange.Restored }
        var base = show
        var wrote = false
        if (reset >= 0) {
            when (val at = changes[reset]) {
                MalChange.Removed -> {
                    if (show.entry != null) {
                        removeEntry(token, show.entry)?.let { return it }
                        wrote = true
                    }
                    base = show.copy(entry = null)
                }

                is MalChange.Restored -> {
                    // Put back only while AniList still shows what the change set. Otherwise it was changed since, and Undo is moot.
                    if (matches(show.entry, at)) {
                        putBack(token, pending.animeId, show.entry, at)?.let { return it }
                        wrote = true
                        base = show.copy(entry = at.before)
                    }
                }

                else -> {}
            }
        }
        val rest = changes.drop(reset + 1)
        val result = merged(base, rest, today())
        if (result != null) {
            budget?.await()
            val saved = reported(client.saveProgress(token, pending.animeId, result.first))
            if (saved is AniListResult.Failure) return saved.error
            wrote = true
            // AniList counts a finished rewatch itself, over a count set in the same save, so that one goes again after it.
            val (update, final) = result
            val finishedRewatch = base.entry?.status == ListStatus.REWATCHING && final.status == ListStatus.COMPLETED
            if (finishedRewatch && rest.any { it is MalChange.Rewatched }) {
                budget?.await()
                val count = ProgressUpdate(update.progress, null, null, repeat = final.repeat)
                (reported(client.saveProgress(token, pending.animeId, count)) as? AniListResult.Failure)?.let { return it.error }
            }
        }
        sent(pending)
        // Nothing needed changing, such as marks AniList was already at.
        if (!wrote) return null
        val after = result?.second ?: base.entry
        listChanged(after.changed(pending.animeId, pending.userId))
        if (told != null && changes.none { it is MalChange.Restored }) say(told, show, rest, after)
        return null
    }

    // The notice for what [told] did, from AniList's entry before it ([show]) and after it ([after]).
    private fun say(
        told: Told,
        show: ShowEntry,
        rest: List<MalChange>,
        after: ListEntry?,
    ) {
        val title = told.spec.title ?: show.title
        val change =
            if (after == null) {
                // A removal of a show that wasn't there has nothing to undo.
                if (show.entry == null) return
                NoticeChange.Removed
            } else {
                val score = rest.filterIsInstance<MalChange.Scored>().lastOrNull()?.raw
                NoticeChange.Updated(after.status, after.progress, told.spec.byEpisode, score, rest.private)
            }
        val pending = told.pending
        notify(
            ListNotice(pending.animeId, pending.userId, title, change, show.entry, told.spec.fromWatching, show.coverImageUrl),
        )
    }

    private suspend fun removeEntry(
        token: AniListToken,
        entry: ListEntry,
    ): AniListError? {
        val id = entry.id ?: return null
        budget?.await()
        return (reported(client.removeEntry(token, id)) as? AniListResult.Failure)?.error
    }

    // Puts the entry back as [restore] says. AniList adds a rewatch itself when a Rewatching entry becomes Completed,
    // whatever count the save sends, so then the count is saved again once it's Completed.
    private suspend fun putBack(
        token: AniListToken,
        animeId: Int,
        now: ListEntry?,
        restore: MalChange.Restored,
    ): AniListError? {
        val before = restore.before
        if (before == null) return now?.let { removeEntry(token, it) }
        budget?.await()
        (reported(client.restoreEntry(token, animeId, before)) as? AniListResult.Failure)?.let { return it.error }
        if (now?.status != ListStatus.REWATCHING || before.status != ListStatus.COMPLETED) return null
        budget?.await()
        val rewatches = ProgressUpdate(before.progress, null, null, repeat = before.repeat)
        return (reported(client.saveProgress(token, animeId, rewatches)) as? AniListResult.Failure)?.error
    }

    // What the TV never changes must be as it was too, or Undo would put back an old score or note.
    private fun matches(
        now: ListEntry?,
        restore: MalChange.Restored,
    ): Boolean {
        val after = restore.after ?: return now == null
        val before = restore.before
        return now != null &&
            now.status == after.status &&
            now.progress == after.progress &&
            now.score == (after.score ?: now.score) &&
            (before == null || (now.notes == before.notes && now.private == (after.private ?: before.private)))
    }

    // Reports the answer to the one place that decides whether AniList is down (#787).
    private fun <T> reported(result: AniListResult<T>): AniListResult<T> {
        when (result) {
            is AniListResult.Success -> {
                health?.succeeded(Service.ANILIST)
            }

            is AniListResult.Failure -> {
                health?.failed(Service.ANILIST, result.error)
                (result.error as? AniListError.RateLimited)?.let { budget?.blockFor(it.retryAfter) }
            }
        }
        return result
    }

    private suspend fun liveAccount(): SignedInAccount? = account()?.takeIf { it.token.expiresAtEpochSeconds > now() }

    // The kept list goes first, so a screen that hears of the change reads the new one.
    private suspend fun listChanged(change: ListChange) {
        yourList?.forget()
        changed.tryEmit(change)
    }

    private fun notify(notice: ListNotice) {
        noticed.tryEmit(notice)
    }

    // An error such as a queue file that can't be read fails the change, as AniList refusing it would, rather than crashing
    // the screen that asked for it.
    private suspend fun guarded(work: suspend () -> Boolean): Boolean =
        scope
            .async {
                try {
                    work()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.w(TAG, "A list change failed", e)
                    CrashContext.recovered(TAG, "A list change failed", e)
                    false
                }
            }.await()
}

// A show that isn't on the list has nothing private about it.
private val ShowEntry.private: Boolean get() = entry?.private == true

// What the changes leave private at, or null when none sets it. An Undo puts back what it was.
private val List<MalChange>.private: Boolean?
    get() =
        when (val last = lastOrNull { it is MalChange.Private || it is MalChange.Restored }) {
            is MalChange.Private -> last.on
            is MalChange.Restored -> last.before?.private == true
            else -> null
        }

internal val ListEntry.details: EntryDetails get() = EntryDetails(startedAt, completedAt, repeat, private)

// How a try says what happened to a change: the show's [title] in case AniList can't be read, whether an episode watched
// or marked made it ([byEpisode]), whether the player did ([fromWatching]), and what a refusal says.
private data class ToldSpec(
    val title: AnimeTitle? = null,
    val byEpisode: Boolean = false,
    val fromWatching: Boolean = false,
    val notSaved: NoticeChange.NotSaved? = null,
)

// A change made to the list, which the next try says something about: the [pending] changes it made, the [waiting]
// ones it was merged into.
private data class Told(
    val pending: AniListPending,
    val waiting: AniListPending?,
    val spec: ToldSpec,
)

private const val TAG = "AniList"

// Changes are never waited on, so a screen that's slow to collect can't hold up sync. Screens that miss one read the
// entry when they open.
private const val CHANGES_KEPT = 8

// Tries at a show's changes that fail for that show alone before they're dropped.
private const val SHOW_TRIES = 5

// What went wrong without AniList's own words, which can quote the show, for crash reports.
private val AniListError.kind: String
    get() = if (this is AniListError.Http) "HTTP $statusCode" else this::class.simpleName ?: "Error"

// What to do with a change AniList didn't take (#714). Keeping it is safer than dropping it.
private enum class Retry {
    // AniList can't be reached, is down, is throttling or refused the token: this and the rest wait for the next try.
    Later,

    // Something about this show only, such as one AniList can't find now, or an answer the app can't read: it waits, and
    // the rest go on.
    Next,

    // AniList refused the change itself, saying what's wrong with it, so it never will take it.
    Never,
}

// A refused token is kept too: signing in again as the same user sends it. A page that isn't AniList's answer, such as
// a maintenance page, comes as a network error.
private val AniListError.retry: Retry
    get() =
        when (this) {
            is AniListError.Network, is AniListError.RateLimited, AniListError.SignedOut -> {
                Retry.Later
            }

            is AniListError.Unexpected -> {
                Retry.Next
            }

            is AniListError.Http -> {
                when (statusCode) {
                    400, 422 -> Retry.Never
                    408, 429 -> Retry.Later
                    in 400..499 -> Retry.Next
                    else -> Retry.Later
                }
            }
        }
