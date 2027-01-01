package ani.saikou.neo.shared.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.saikou.neo.shared.catalogue.AnimeTitle
import ani.saikou.neo.shared.library.EditDraft
import ani.saikou.neo.shared.library.EntryDetails
import ani.saikou.neo.shared.library.EntryEdits
import ani.saikou.neo.shared.library.LibraryShow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The AniList calls behind the list button, which [AniListSync] makes. */
public interface YourListEntries : EntryEdits {
    /** Each change made from this TV, so every button for the show agrees. */
    public val changes: Flow<ListChange>

    public suspend fun entry(animeId: Int): OnYourList?
}

public sealed interface ListButtonState {
    /** Signed out, or the entry couldn't be read: there's no button. */
    public data object Hidden : ListButtonState

    /** The show's [status] on the list, or null when it isn't on it, and how many [episodes] AniList knows of. */
    public data class Shown(
        val status: ListStatus?,
        val episodes: Int?,
        /** The entry as the edit panel takes it, for its score and progress, while the show is on the list. */
        val entry: EditDraft? = null,
    ) : ListButtonState
}

/**
 * The list button on Home's spotlight and Details, for one show (ADR 0051). It reads the signed-in user's entry, and a
 * status picked or a remove shows straight away, goes to AniList for that user, and goes back if AniList doesn't take
 * it. A change from another button for the show shows here too.
 */
public class ListButtonViewModel(
    private val animeId: Int,
    private val entries: YourListEntries,
) : ViewModel() {
    private val mutableState = MutableStateFlow<ListButtonState>(ListButtonState.Hidden)
    public val state: StateFlow<ListButtonState> = mutableState.asStateFlow()

    // The user whose entry is shown. Changes are only sent for them.
    private var userId: Int? = null
    private var show: ShowEntry? = null
    private val lock = Mutex()

    init {
        viewModelScope.launch {
            val read = entries.entry(animeId) ?: return@launch
            userId = read.userId
            show = read.show
            val entry = read.show.entry
            mutableState.value =
                ListButtonState.Shown(null, read.show.episodes).with(
                    entry?.status,
                    entry?.progress,
                    read.show.scoreFormat.fromRaw(entry?.score ?: 0),
                    entry?.details,
                )
            entries.changes
                .filter { it.animeId == animeId && it.userId == read.userId }
                .collect { change ->
                    mutableState.update {
                        (it as? ListButtonState.Shown)?.with(change.status, change.progress, details = change.details)
                            ?: it
                    }
                }
        }
    }

    public fun pick(status: ListStatus): Unit = change(status) { entries.changeStatus(animeId, status, it) }

    public fun remove(): Unit = change(null) { entries.remove(animeId, it) }

    /** Picks [status], or removes the show with null, as the list panel says. */
    public fun change(status: ListStatus?): Unit = if (status == null) remove() else pick(status)

    /** Saves what the edit panel changed, which shows straight away as a status does. */
    public fun save(draft: EditDraft) {
        if (draft.changed) change(draft.status, draft.progress, draft.score, draft.details) { draft.save(entries, it) }
    }

    private fun change(
        to: ListStatus?,
        progress: Int? = null,
        score: Double? = null,
        details: EntryDetails? = null,
        send: suspend (userId: Int) -> Boolean,
    ) {
        val user = userId ?: return
        val before = mutableState.value as? ListButtonState.Shown ?: return
        val after = before.with(to, progress, score, details)
        if (before == after) return
        mutableState.value = after
        viewModelScope.launch {
            lock.withLock {
                // Unless another pick has shown since.
                if (!send(user)) mutableState.update { if ((it as? ListButtonState.Shown)?.status == to) before else it }
            }
        }
    }

    // The button with the show at [status], and its entry to match. What isn't given stays as it was.
    private fun ListButtonState.Shown.with(
        status: ListStatus?,
        progress: Int? = null,
        score: Double? = null,
        details: EntryDetails? = null,
    ): ListButtonState.Shown {
        val read = show ?: return copy(status = status)
        val now = entry?.show
        val entry =
            status?.let {
                LibraryShow(
                    id = animeId,
                    title = read.title ?: AnimeTitle(null, null, null),
                    coverImageUrl = read.coverImageUrl,
                    status = it,
                    progress = progress ?: now?.progress ?: 0,
                    score = score ?: now?.score ?: 0.0,
                    episodes = read.episodes,
                    airing = !read.finished,
                    nextEpisode = null,
                    nextAiringAt = null,
                    updatedAt = null,
                    details = details ?: now?.details ?: EntryDetails(),
                )
            }
        return copy(status = status, entry = entry?.let { EditDraft(it, read.scoreFormat) })
    }
}
