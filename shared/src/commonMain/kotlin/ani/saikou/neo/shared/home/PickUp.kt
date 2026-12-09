package ani.saikou.neo.shared.home

import ani.saikou.neo.shared.account.AniListSync
import ani.saikou.neo.shared.account.ListNotice
import ani.saikou.neo.shared.account.ListedProgress
import ani.saikou.neo.shared.account.NoticeChange
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

/** Where Details carries on with a show, from this TV's place and AniList's (ADR 0050). */
public sealed interface PickUp {
    /** Where to carry on while nothing's been picked. */
    public val place: WatchProgress

    /** Carry on at [place] without asking. */
    public data class At(
        override val place: WatchProgress,
    ) : PickUp

    /** The two disagree, so the viewer picks [aniList], its last episode watched, or [thisTv]. */
    public data class Ask(
        val aniList: WatchProgress,
        val thisTv: WatchProgress,
    ) : PickUp {
        override val place: WatchProgress get() = thisTv
    }
}

/**
 * Where to pick up, from this TV's place [onTv] and [listed] AniList's. One side alone, or both at the same episode,
 * picks up there, with this TV's position. AniList further on picks up there unless this TV has a part-watched episode.
 * Every other disagreement asks.
 */
public fun pickUp(
    onTv: WatchProgress?,
    listed: ListedProgress?,
): PickUp? {
    // Its last episode, watched to the end, as Continue watching keeps it (ADR 0049).
    val aniList =
        listed?.let {
            val length = it.episodeMinutes?.minutes ?: USUAL_EPISODE
            WatchProgress(it.progress, length, length, null, it.updatedAt)
        }
    return when {
        onTv == null -> aniList?.let { PickUp.At(it) }
        aniList == null || onTv.picksUpAt == aniList.picksUpAt -> PickUp.At(onTv)
        aniList.picksUpAt > onTv.picksUpAt && onTv.resumeAtMs(onTv.episode) == null -> PickUp.At(aniList)
        else -> PickUp.Ask(aniList, onTv)
    }
}

/** What answering "where to pick up" changes on each side. */
public interface PickUpSides {
    /** AniList's [place] was picked, so this TV carries on there. */
    public fun saveHere(
        animeId: Int,
        place: WatchProgress,
    )

    /** This TV's place was picked, so AniList moves from [listed] to [watched] episodes. */
    public suspend fun moveAniList(
        animeId: Int,
        watched: Int,
        listed: ListedProgress,
    )

    /**
     * A mark on Details is about to set [userId]'s AniList progress to [progress]. Its notice can show, and Undo be pressed,
     * before [markedHere] says where it moved this TV, so Undo then keeps this TV's place where it was (#722).
     */
    public fun marking(
        animeId: Int,
        userId: Int,
        progress: Int,
    ) {
    }

    /** The mark [marking] told of didn't reach AniList, so there's nothing of it to undo. */
    public fun markFailed(
        animeId: Int,
        userId: Int,
        progress: Int,
    ) {
    }

    /**
     * A mark on Details set [userId]'s AniList progress to [progress] and moved this TV's place from [before] to [place],
     * or left it where it was with null. Undo on the mark's notice puts this TV's place back too (#722).
     */
    public fun markedHere(
        animeId: Int,
        userId: Int,
        progress: Int,
        before: WatchProgress?,
        place: WatchProgress?,
    ) {
        place?.let { saveHere(animeId, it) }
    }
}

/**
 * Saves AniList's place in [history] as of [now], in seconds. Moves AniList with [sync], only for the user whose list
 * was read: forward by the usual rules (ADR 0047), or back to exactly the count. [yourList] keeps the new count once
 * it's sent or queued.
 */
public class SyncedSides(
    private val history: WatchHistory,
    private val sync: AniListSync?,
    private val yourList: YourList?,
    private val now: () -> Long = { Clock.System.now().epochSeconds },
) : PickUpSides {
    // Marks from Details for Undo on their notices, each by show, user and the progress it set (#722). Marks still on their
    // way to AniList are kept apart from those that said where they moved this TV, so neither replaces the other.
    private val marks = MutableStateFlow(Marks())

    override fun saveHere(
        animeId: Int,
        place: WatchProgress,
    ): Unit = history.save(animeId, place.copy(savedAt = now()))

    override fun marking(
        animeId: Int,
        userId: Int,
        progress: Int,
    ) {
        val key = MarkKey(animeId, userId, progress)
        // A newer mark to the same count has the notice now, so the older one's place is no longer the one to put back.
        marks.update { it.copy(pending = it.pending + (key to false), done = it.done - key) }
    }

    override fun markFailed(
        animeId: Int,
        userId: Int,
        progress: Int,
    ) {
        marks.update { it.copy(pending = it.pending - MarkKey(animeId, userId, progress)) }
    }

    override fun markedHere(
        animeId: Int,
        userId: Int,
        progress: Int,
        before: WatchProgress?,
        place: WatchProgress?,
    ) {
        val saved = place?.copy(savedAt = now())
        // Saved before the mark is kept, so an Undo from now on finds the place where the mark put it.
        saved?.let { history.save(animeId, it) }
        val key = MarkKey(animeId, userId, progress)
        var undone = false
        marks.update {
            undone = it.pending[key] == true
            val done = if (undone) it.done - key else it.done + (key to MarkHere(before, saved))
            it.copy(pending = it.pending - key, done = done)
        }
        // Undone while AniList was being told: this TV's place goes back too.
        if (undone && saved != null) before?.let { history.save(animeId, it) } ?: history.forget(animeId)
    }

    override suspend fun moveAniList(
        animeId: Int,
        watched: Int,
        listed: ListedProgress,
    ) {
        val moved =
            if (watched > listed.progress) {
                sync?.watched(animeId, watched, listed.userId)
                true
            } else {
                sync?.movedBack(animeId, watched, listed.userId) == true
            }
        if (moved) yourList?.moved(animeId, watched)
    }

    /**
     * Puts back what [notice] changed on AniList. For a mark from Details, this TV's place goes back too, while it's still
     * where the mark put it, so the two agree as they did before (#722). False if AniList wasn't put back.
     */
    public suspend fun undo(notice: ListNotice): Boolean {
        if (sync?.undo(notice) != true) return false
        val change = notice.change as? NoticeChange.Updated ?: return true
        if (notice.fromWatching || !change.byEpisode) return true
        val key = MarkKey(notice.animeId, notice.userId, change.progress)
        var found: MarkHere? = null
        marks.update {
            found = null
            when {
                // Not moved here yet: the place stays where it is once the mark says where it went.
                key in it.pending -> {
                    it.copy(pending = it.pending + (key to true))
                }

                key in it.done -> {
                    found = it.done[key]
                    it.copy(done = it.done - key)
                }

                else -> {
                    it
                }
            }
        }
        val mark = found ?: return true
        // Watched here since, or a mark that didn't move it: this TV's place stays.
        val moved = mark.place ?: return true
        if (history.shows.first()[notice.animeId] != moved) return true
        mark.before?.let { history.save(notice.animeId, it) } ?: history.forget(notice.animeId)
        return true
    }
}

// A mark from Details: on [animeId] for [userId], setting AniList to [progress].
private data class MarkKey(
    val animeId: Int,
    val userId: Int,
    val progress: Int,
)

// A mark that moved this TV's place from [before] to [place], or left it where it was with a null [place].
private data class MarkHere(
    val before: WatchProgress?,
    val place: WatchProgress?,
)

// Marks still [pending] on AniList, true once Undo came first, and those [done] that said where they moved this TV.
private data class Marks(
    val pending: Map<MarkKey, Boolean> = emptyMap(),
    val done: Map<MarkKey, MarkHere> = emptyMap(),
)
