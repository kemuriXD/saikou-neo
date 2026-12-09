package ani.saikou.neo.shared.library

import ani.saikou.neo.shared.account.ListStatus

/** The changes Library's edit panel makes to the signed-in user's AniList entry (ADR 0087). `AniListSync` does them. */
public interface EntryEdits {
    public suspend fun changeStatus(
        animeId: Int,
        to: ListStatus,
        forUser: Int,
    ): Boolean

    public suspend fun changeProgress(
        animeId: Int,
        to: Int,
        forUser: Int,
    ): Boolean

    /** [score] is out of 100. */
    public suspend fun changeScore(
        animeId: Int,
        score: Int,
        forUser: Int,
    ): Boolean

    public suspend fun remove(
        animeId: Int,
        forUser: Int,
    ): Boolean

    /**
     * One edit's [status], [progress] and [score], each null where it didn't change, kept and sent together so the entry
     * never ends up with only some of them (#782).
     */
    public suspend fun changeEntry(
        animeId: Int,
        status: ListStatus?,
        progress: Int?,
        score: Int?,
        forUser: Int,
    ): Boolean =
        (status == null || changeStatus(animeId, status, forUser)) &&
            (progress == null || changeProgress(animeId, progress, forUser)) &&
            (score == null || changeScore(animeId, score, forUser))
}

/**
 * A show's entry as the edit panel shows it while it's being changed: the [show] as it was, and the [status], [score] (in
 * the user's [scoreFormat]) and [progress] picked so far. Nothing is sent until [save].
 */
public data class EditDraft(
    val show: LibraryShow,
    val scoreFormat: ScoreFormat,
    val status: ListStatus = show.status,
    val score: Double = show.score,
    val progress: Int = show.progress,
) {
    val statusChanged: Boolean get() = status != show.status
    val scoreChanged: Boolean get() = score != show.score
    val progressChanged: Boolean get() = progress != show.progress
    val changed: Boolean get() = statusChanged || scoreChanged || progressChanged

    /** The most episodes progress can reach: the show's total, or an arbitrary ceiling where AniList doesn't know it. */
    val maxProgress: Int get() = show.episodes ?: UNKNOWN_TOTAL_CEILING

    /** MyAnimeList follows status and progress, never the score (ADR 0082), so a draft with only a score for it is AniList only. */
    val reachesMyAnimeList: Boolean get() = statusChanged || progressChanged

    /**
     * The next status after this one in the lists' order, or the one before when [presses] is negative. Rewatching sits
     * on Watching's place, so going round back to it on a show being rewatched keeps the rewatch rather than ending it.
     */
    public fun statusMoved(presses: Int): EditDraft {
        val order = ListOrder
        val at = order.indexOf(if (status == ListStatus.REWATCHING) ListStatus.WATCHING else status)
        val next = order[(at + presses).mod(order.size)]
        return copy(status = if (next == ListStatus.WATCHING && show.status == ListStatus.REWATCHING) ListStatus.REWATCHING else next)
    }

    public fun scoreMoved(presses: Int): EditDraft = copy(score = scoreFormat.moved(score, presses))

    public fun progressMoved(presses: Int): EditDraft = copy(progress = (progress + presses).coerceIn(0, maxProgress))

    /**
     * Sends what changed for [userId] as one change: the status, the progress and the score. True once it's kept,
     * including when nothing changed.
     */
    public suspend fun save(
        edits: EntryEdits,
        userId: Int,
    ): Boolean {
        if (!statusChanged && !progressChanged && !scoreChanged) return true
        return edits.changeEntry(
            show.id,
            status.takeIf { statusChanged },
            progress.takeIf { progressChanged },
            scoreFormat.toRaw(score).takeIf { scoreChanged },
            userId,
        )
    }
}

private val ListOrder = listOf(ListStatus.WATCHING, ListStatus.PLANNING, ListStatus.COMPLETED, ListStatus.PAUSED, ListStatus.DROPPED)

private const val UNKNOWN_TOTAL_CEILING = 9999
