package ani.saikou.neo.shared.account

// How waiting changes to a show combine and apply, for AniList's queue and MyAnimeList's alike (ADR 0090).

/**
 * What a change set on an entry, as Undo checks it's still there. [score] is out of 100, where the service keeps one, and
 * [private] is null unless the change set it.
 */
public data class AppliedEntry(
    val status: ListStatus,
    val progress: Int,
    val repeat: Int,
    val score: Int? = null,
    val private: Boolean? = null,
)

// [changes] to [show] as one update, with the entry it leaves, or null when they leave the entry as it is.
internal fun merged(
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
internal fun update(
    show: ShowEntry,
    change: MalChange,
    today: ListDate,
): ProgressUpdate? {
    val entry = show.entry
    return when (change) {
        is MalChange.Scored -> {
            ProgressUpdate(entry?.progress ?: 0, null, null, score = change.raw.coerceIn(0, MAX_SCORE)).takeIf {
                entry != null && change.raw.coerceIn(0, MAX_SCORE) != entry.score
            }
        }

        is MalChange.Started -> {
            ProgressUpdate(entry?.progress ?: 0, null, change.date, clearStart = change.date == null).takeIf {
                entry != null && entry.startedAt != change.date?.onEntry
            }
        }

        is MalChange.Finished -> {
            ProgressUpdate(entry?.progress ?: 0, null, null, change.date, clearFinish = change.date == null).takeIf {
                entry != null && entry.completedAt != change.date?.onEntry
            }
        }

        is MalChange.Rewatched -> {
            ProgressUpdate(entry?.progress ?: 0, null, null, repeat = change.times.coerceAtLeast(0)).takeIf {
                entry != null && entry.repeat != change.times.coerceAtLeast(0)
            }
        }

        is MalChange.Private -> {
            ProgressUpdate(entry?.progress ?: 0, null, null, private = change.on).takeIf { entry != null && entry.private != change.on }
        }

        is MalChange.Restored -> {
            null
        }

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
            // It stays within 0 and the episode count, where the service knows it (ADR 0087).
            val progress = change.progress.coerceIn(0, show.episodes?.coerceAtLeast(0) ?: Int.MAX_VALUE)
            ProgressUpdate(progress, null, null).takeIf { entry != null && entry.progress != progress }
        }

        MalChange.Removed -> {
            null
        }
    }
}

// [next] saved after this one. Each saves only the fields it has, so the later one wins each field it has.
internal fun ProgressUpdate.then(next: ProgressUpdate) =
    ProgressUpdate(
        next.progress,
        next.status ?: status,
        next.startedAt ?: startedAt.takeUnless { next.clearStart },
        next.completedAt ?: completedAt.takeUnless { next.clearFinish },
        next.repeat ?: repeat,
        next.score ?: score,
        clearStart = next.clearStart || (clearStart && next.startedAt == null),
        clearFinish = next.clearFinish || (clearFinish && next.completedAt == null),
        private = next.private ?: private,
    )

// The entry once [update] is saved over it. A show that wasn't on the list is added as Watching unless it says otherwise.
internal fun ListEntry?.after(update: ProgressUpdate): ListEntry {
    val base = this ?: ListEntry(ListStatus.WATCHING, 0, hasStartDate = false)
    val startedAt = update.startedAt?.onEntry ?: base.startedAt.takeUnless { update.clearStart }
    val completedAt = update.completedAt?.onEntry ?: base.completedAt.takeUnless { update.clearFinish }
    return base.copy(
        status = update.status ?: base.status,
        progress = update.progress,
        hasStartDate = startedAt != null || (base.hasStartDate && !update.clearStart),
        startedAt = startedAt,
        hasFinishDate = completedAt != null || (base.hasFinishDate && !update.clearFinish),
        completedAt = completedAt,
        repeat = update.repeat ?: base.repeat,
        score = update.score ?: base.score,
        private = update.private ?: base.private,
    )
}

/**
 * [change] added to the [MalChange]s waiting for a show. A removal leaves nothing before it to send, and an episode
 * watched replaces the one waiting just before it, unless that's a later one. A score or a progress set replaces one
 * just before it. A date, a rewatch count or private sets one field outright, so it replaces any earlier one.
 */
internal fun List<MalChange>.then(change: MalChange): List<MalChange> {
    val last = lastOrNull()
    return when {
        change == MalChange.Removed || change is MalChange.Restored -> {
            listOf(change)
        }

        change is MalChange.Scored && last is MalChange.Scored -> {
            dropLast(1) + change
        }

        change is MalChange.Started || change is MalChange.Finished || change is MalChange.Rewatched || change is MalChange.Private -> {
            filterNot { it::class == change::class } + change
        }

        // A progress set straight after another replaces it, so a long outage doesn't pile them up.
        change is MalChange.MovedBack && last is MalChange.MovedBack -> {
            dropLast(1) + change
        }

        change is MalChange.Watched && last is MalChange.Watched -> {
            if (last.episode >= change.episode) this else dropLast(1) + change
        }

        else -> {
            this + change
        }
    }
}

internal const val MAX_SCORE = 100
