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
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The screens of first-run setup, in the order they show. Your list is beside that order: only Sign in on the welcome
 * opens it, and it goes on to How you watch (ADR 0106).
 */
public enum class SetupStep { WELCOME, YOUR_LIST, HOW_YOU_WATCH, ADD_A_SOURCE, ALL_SET }

/** A value of setup's one row for openings and endings. */
public sealed interface OpeningsAndEndings {
    /** The same thing for both. */
    public data class Both(
        val choice: SkipChoice,
    ) : OpeningsAndEndings

    /** Settings has them set differently. */
    public data class Custom(
        val openings: SkipChoice,
        val endings: SkipChoice,
    ) : OpeningsAndEndings
}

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
    /** The different values openings and endings had during this setup, so they can be picked again. */
    private val custom: OpeningsAndEndings.Custom?,
) {
    val openingsAndEndings: OpeningsAndEndings
        get() = settings.custom() ?: OpeningsAndEndings.Both(settings.skipOpenings)

    /** What the row offers, with Custom first when there is one. */
    val openingsAndEndingsChoices: List<OpeningsAndEndings>
        get() = listOfNotNull(custom) + SkipChoice.entries.map(OpeningsAndEndings::Both)
}

private fun Settings.custom(): OpeningsAndEndings.Custom? =
    if (skipOpenings == skipEndings) null else OpeningsAndEndings.Custom(skipOpenings, skipEndings)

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
    private val step = MutableStateFlow(SetupStep.WELCOME)
    private val account = MutableStateFlow<AniListProfile?>(null)

    private val custom = MutableStateFlow<OpeningsAndEndings.Custom?>(null)
    private val watching =
        combine(store.settings.onEach { settings -> settings.custom()?.let { custom.value = it } }, custom, ::Pair)

    public val state: StateFlow<SetupState?> =
        combine(store.setupDone, step, watching, account, sources) { done, step, (settings, custom), account, sources ->
            SetupState(done, step, settings, account, sources, custom)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        refresh()
    }

    /** Reads the account again, such as after signing in from a phone. */
    public fun refresh() {
        viewModelScope.launch { account.value = withContext(io) { accounts.readAccount() }?.profile }
    }

    public fun chooseSubOrDub(choice: SubOrDub): Unit = change { it.copy(subOrDub = choice) }

    public fun chooseOpeningsAndEndings(choice: OpeningsAndEndings): Unit =
        change {
            when (choice) {
                is OpeningsAndEndings.Both -> it.copy(skipOpenings = choice.choice, skipEndings = choice.choice)
                is OpeningsAndEndings.Custom -> it.copy(skipOpenings = choice.openings, skipEndings = choice.endings)
            }
        }

    public fun chooseNextEpisode(choice: NextEpisode): Unit = change { it.copy(nextEpisode = choice) }

    /** Goes to the next step. On the last one, it finishes setup. */
    public fun next() {
        val after = if (step.value == SetupStep.YOUR_LIST) SetupStep.HOW_YOU_WATCH else Steps.getOrNull(Steps.indexOf(step.value) + 1)
        if (after == null) setDone(true) else step.value = after
    }

    /** Opens Your list, to sign in from a phone. */
    public fun signIn() {
        step.value = SetupStep.YOUR_LIST
    }

    /** Goes back a step. False on the first one, where there's nowhere to go back to. */
    public fun back(): Boolean {
        val before = if (step.value == SetupStep.YOUR_LIST) SetupStep.WELCOME else Steps.getOrNull(Steps.indexOf(step.value) - 1)
        if (before == null) return false
        step.value = before
        return true
    }

    /** Skip setup: it doesn't show again, and what's been chosen stays. */
    public fun skip(): Unit = setDone(true)

    /** Run setup again, from the first step. Every setting stays as it is. */
    public fun runAgain() {
        step.value = SetupStep.WELCOME
        // The settings may not change again, so Custom is offered now if they already differ.
        custom.value = state.value?.settings?.custom()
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

// Without Your list, which only Sign in opens.
private val Steps = SetupStep.entries - SetupStep.YOUR_LIST
