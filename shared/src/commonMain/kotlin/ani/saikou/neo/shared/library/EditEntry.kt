package ani.saikou.neo.shared.library

import ani.saikou.neo.shared.account.ListDate
import ani.saikou.neo.shared.account.ListStatus
import ani.saikou.neo.shared.account.MalChange
import ani.saikou.neo.shared.account.onEntry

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

    /** One edit's [changes], kept and sent together so the entry never ends up with only some of them (#782). */
    public suspend fun changeEntry(
        animeId: Int,
        changes: List<MalChange>,
        forUser: Int,
    ): Boolean
}

/**
 * A show's entry as the edit panel shows it while it's being changed: the [show] as it was, and the [status], [score] (in
 * the user's [scoreFormat]), [progress] and [details] picked so far. Nothing is sent until [save].
 */
public data class EditDraft(
    val show: LibraryShow,
    val scoreFormat: ScoreFormat,
    val status: ListStatus = show.status,
    val score: Double = show.score,
    val progress: Int = show.progress,
    val details: EntryDetails = show.details,
) {
    val statusChanged: Boolean get() = status != show.status
    val scoreChanged: Boolean get() = score != show.score
    val progressChanged: Boolean get() = progress != show.progress
    val changed: Boolean get() = statusChanged || scoreChanged || progressChanged || details != show.details

    /** The most episodes progress can reach: the show's total, or an arbitrary ceiling where AniList doesn't know it. */
    val maxProgress: Int get() = show.episodes ?: UNKNOWN_TOTAL_CEILING

    /**
     * This draft once its changes are on their way: the same picks, with nothing left to send. Moving a show to Completed
     * fills in the rest as `AniListSync` does on AniList: every episode, [today] for a date with none, and a rewatch it
     * finishes.
     */
    public fun sent(today: ListDate): EditDraft {
        val done = if (statusChanged && status == ListStatus.COMPLETED) completed(today) else this
        return done.copy(show = show.copy(status = status, score = score, progress = done.progress, details = done.details))
    }

    private fun completed(today: ListDate): EditDraft {
        val was = show.details
        return copy(
            progress = if (progressChanged) progress else show.episodes ?: progress,
            details =
                details.copy(
                    started = if (details.started == was.started) was.started ?: today.onEntry else details.started,
                    finished = if (details.finished == was.finished) was.finished ?: today.onEntry else details.finished,
                    rewatches =
                        if (show.status == ListStatus.REWATCHING && details.rewatches == was.rewatches) {
                            was.rewatches + 1
                        } else {
                            details.rewatches
                        },
                ),
        )
    }

    public fun scoreMoved(presses: Int): EditDraft = copy(score = scoreFormat.moved(score, presses))

    public fun progressMoved(presses: Int): EditDraft = copy(progress = (progress + presses).coerceIn(0, maxProgress))

    public fun rewatchesMoved(presses: Int): EditDraft =
        copy(details = details.copy(rewatches = (details.rewatches + presses).coerceIn(0, MOST_REWATCHES)))

    /**
     * Sends what changed for [userId] as one change. True once it's kept,
     * including when nothing changed.
     */
    public suspend fun save(
        edits: EntryEdits,
        userId: Int,
    ): Boolean {
        val was = show.details
        val changes =
            buildList {
                // The status first, as Completed fills in what the rest may then set.
                if (statusChanged) add(MalChange.Status(status))
                if (progressChanged) add(MalChange.MovedBack(progress))
                if (scoreChanged) add(MalChange.Scored(scoreFormat.toRaw(score)))
                if (details.started != was.started) add(MalChange.Started(details.started?.whole()))
                if (details.finished != was.finished) add(MalChange.Finished(details.finished?.whole()))
                if (details.rewatches != was.rewatches) add(MalChange.Rewatched(details.rewatches))
                if (details.private != was.private) add(MalChange.Private(details.private))
            }
        return changes.isEmpty() || edits.changeEntry(show.id, changes, userId)
    }
}

private const val UNKNOWN_TOTAL_CEILING = 9999
private const val MOST_REWATCHES = 999
