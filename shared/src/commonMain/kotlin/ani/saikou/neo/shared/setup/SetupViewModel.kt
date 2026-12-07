package ani.saikou.neo.shared.setup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.saikou.neo.shared.account.AccountStore
import ani.saikou.neo.shared.account.AniListProfile
import ani.saikou.neo.shared.playback.SkipChoice
import ani.saikou.neo.shared.settings.NextEpisode
import ani.saikou.neo.shared.settings.Settings
import ani.saikou.neo.shared.settings.SettingsStore
import ani.saikou.neo.shared.settings.SubOrDub
import ani.saikou.neo.shared.sources.InstalledSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The screens of first-run setup, in the order they show. */
public enum class SetupStep { HOW_YOU_WATCH, YOUR_LIST, ADD_A_SOURCE }

/** What setup shows. */
public data class SetupState(
    /** Setup was finished or skipped, so it doesn't show. */
    val done: Boolean,
    val step: SetupStep,
    /** The settings now, which How you watch starts from. */
    val settings: Settings,
    /** The AniList account this device is signed in to, or null while signed out. */
    val account: AniListProfile?,
    /** The installed sources, or null until they've been read. */
    val sources: List<InstalledSource>?,
) {
    /** The one choice for openings and endings, or null when Settings has them set differently. */
    val openingsAndEndings: SkipChoice?
        get() = settings.skipOpenings.takeIf { it == settings.skipEndings }
}

/**
 * First-run setup. A choice is saved as soon as it's made, so going on, going back or skipping never changes a setting
 * by itself. [state] is null until it's known whether setup is done.
 */
public class SetupViewModel(
    private val store: SettingsStore,
    private val accounts: AccountStore,
    sources: StateFlow<List<InstalledSource>?>,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val step = MutableStateFlow(SetupStep.HOW_YOU_WATCH)
    private val account = MutableStateFlow<AniListProfile?>(null)

    public val state: StateFlow<SetupState?> =
        combine(store.setupDone, step, store.settings, account, sources, ::SetupState)
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        refresh()
    }

    /** Reads the account again, such as after signing in from a phone. */
    public fun refresh() {
        viewModelScope.launch { account.value = withContext(io) { accounts.readAccount() }?.profile }
    }

    public fun chooseSubOrDub(choice: SubOrDub): Unit = change { it.copy(subOrDub = choice) }

    public fun chooseOpeningsAndEndings(choice: SkipChoice): Unit = change { it.copy(skipOpenings = choice, skipEndings = choice) }

    public fun chooseNextEpisode(choice: NextEpisode): Unit = change { it.copy(nextEpisode = choice) }

    /** Goes to the next step. On the last one, it finishes setup. */
    public fun next() {
        val after = SetupStep.entries.getOrNull(step.value.ordinal + 1)
        if (after == null) setDone(true) else step.value = after
    }

    /** Goes back a step. False on the first one, where there's nowhere to go back to. */
    public fun back(): Boolean {
        val before = SetupStep.entries.getOrNull(step.value.ordinal - 1) ?: return false
        step.value = before
        return true
    }

    /** Skip setup: it doesn't show again, and what's been chosen stays. */
    public fun skip(): Unit = setDone(true)

    /** Run setup again, from the first step. Every setting stays as it is. */
    public fun runAgain() {
        step.value = SetupStep.HOW_YOU_WATCH
        refresh()
        setDone(false)
    }

    private fun setDone(done: Boolean) {
        viewModelScope.launch { store.setSetupDone(done) }
    }

    private fun change(change: (Settings) -> Settings) {
        viewModelScope.launch { store.update(change) }
    }
}
