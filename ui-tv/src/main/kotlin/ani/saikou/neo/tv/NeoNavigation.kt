package ani.saikou.neo.tv

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import ani.saikou.neo.shared.account.AniListProfile
import ani.saikou.neo.shared.catalogue.GenreOrder
import ani.saikou.neo.shared.crash.CrashContext
import ani.saikou.neo.shared.discover.DiscoverRow
import ani.saikou.neo.shared.home.HomeRow
import ani.saikou.neo.shared.playback.PlayRequest
import ani.saikou.neo.shared.search.SearchGenre
import ani.saikou.neo.tv.signin.SignInPurpose
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.BesideRail
import ani.saikou.neo.tv.ui.Section
import ani.saikou.neo.tv.ui.SectionPlaceholder

/**
 * The app's screens. Home is always at the bottom of the back stack. A show can be opened again further up, such as a
 * season from its prequel's Related row, so each visit has its own [Visited.visit] number to keep its state apart.
 */
sealed interface Screen {
    data object Home : Screen

    data class SeeMore(
        val row: HomeRow,
    ) : Screen

    /** One of the sidebar's sections other than Home. */
    data class Section(
        val section: ani.saikou.neo.tv.ui.Section,
    ) : Screen

    /** Settings, on Sources, opened from an episode with no sources to play it. */
    data object Sources : Screen

    /** Settings, on Updates, opened from Home's Update available (#78). */
    data object Updates : Screen

    /** The anime of one genre: the most popular first from Search, or trending first from Discover. */
    data class Genre(
        val genre: SearchGenre,
        val order: GenreOrder = GenreOrder.POPULAR,
    ) : Screen

    data class Details(
        val animeId: Int,
        override val visit: Int = 0,
    ) : Visited

    /** All the anime recommended for one. */
    data class Recommendations(
        val animeId: Int,
        override val visit: Int = 0,
    ) : Visited

    /**
     * Sign in with a phone, opened from Profile or Settings > Connections, or Pair a phone, opened from Paired phones or a bug
     * report: the same pairing, worded for [purpose]. Pairing doesn't outlive the app, so it isn't saved.
     */
    data class SignIn(
        val purpose: SignInPurpose = SignInPurpose.SignIn,
    ) : Screen

    /** Profile while the TV is signed out, which leads to Sign in. Not saved, as the TV may have signed in since. */
    data object SignedOutProfile : Screen

    /** The player, over the Details it was opened from. Its stream doesn't outlive the app, so it isn't saved. */
    data class Player(
        val request: PlayRequest,
    ) : Screen

    /** A screen that can be on the back stack more than once. */
    sealed interface Visited : Screen {
        val visit: Int
    }
}

/** The screen's name in crash reports. It never carries an ID. */
internal fun Screen.reportName(): String =
    when (this) {
        Screen.Home -> "home"
        is Screen.SeeMore -> "see_more"
        is Screen.Section -> section.name.lowercase()
        Screen.Sources -> "settings_sources"
        Screen.Updates -> "settings_updates"
        is Screen.Genre -> "genre"
        is Screen.Details -> "details"
        is Screen.Recommendations -> "recommendations"
        is Screen.SignIn -> "sign_in"
        Screen.SignedOutProfile -> "signed_out_profile"
        is Screen.Player -> "player"
    }

/** A number no screen on [stack] has, for the next one opened. */
private fun nextVisit(stack: List<Screen>) = (stack.filterIsInstance<Screen.Visited>().maxOfOrNull { it.visit } ?: 0) + 1

// Home is implied, so only the screens above it are saved, each as a letter and numbers: See more as "s" and its row's
// position, a section as "t" and its position, a genre as "g" and the positions of it
// and its order, Details as "d" and its anime id and visit, and recommendations as "r" and theirs.
// Settings opened on Sources is "o", and on Updates "u". The player isn't saved, so the app comes back on Details.
private val BackStackSaver =
    listSaver<SnapshotStateList<Screen>, String>(
        save = { stack ->
            stack.mapNotNull { screen ->
                when (screen) {
                    Screen.Home, is Screen.SignIn, Screen.SignedOutProfile, is Screen.Player -> null
                    is Screen.SeeMore -> "s${screen.row.ordinal}"
                    is Screen.Section -> "t${screen.section.ordinal}"
                    Screen.Sources -> "o"
                    Screen.Updates -> "u"
                    is Screen.Genre -> "g${screen.genre.ordinal}.${screen.order.ordinal}"
                    is Screen.Details -> "d${screen.animeId}.${screen.visit}"
                    is Screen.Recommendations -> "r${screen.animeId}.${screen.visit}"
                }
            }
        },
        restore = { saved ->
            mutableStateListOf<Screen>(Screen.Home).apply {
                addAll(
                    saved.map {
                        if (it == "o") return@map Screen.Sources
                        if (it == "u") return@map Screen.Updates
                        val (number, visit) = it.drop(1).split('.').map(String::toInt) + 0
                        when (it.first()) {
                            's' -> Screen.SeeMore(HomeRow.entries[number])
                            't' -> Screen.Section(Section.entries[number])
                            'g' -> Screen.Genre(SearchGenre.entries[number], GenreOrder.entries[visit])
                            'r' -> Screen.Recommendations(number, visit)
                            else -> Screen.Details(number, visit)
                        }
                    },
                )
            }
        },
    )

/** Opens screens from outside [NeoNavigation], such as from a dialog over them. */
class NavigationActions {
    internal var openPairPhone: () -> Unit = {}
    internal var openUpdates: () -> Unit = {}

    /** Opens Pair a phone, worded as pairing rather than signing in. */
    fun pairPhone() = openPairPhone()

    /** Opens Settings on Updates. */
    fun updates() = openUpdates()
}

/**
 * Moves between [home], a row's [seeMore] page and [details], which can open another show's Details or all of its
 * [recommendations], your [library] lists, Settings on [sources], or the [player] for an episode. Home opens Settings on [updates] through [actions]. Settings opens [signIn], which leaves to where it was opened
 * from or goes Home. The sidebar down the left opens each [section]; Back from a section goes to Home. [search]
 * opens Details or a [genre]'s page, [discover] opens Details, a genre's page or this season's, and [schedule] opens Details. Each screen
 * keeps its saved state and ViewModels while it's on the back stack, so Back finds Home as it was left. Back on Home
 * leaves the app.
 */
@Composable
fun NeoNavigation(
    home: @Composable (openDetails: (animeId: Int) -> Unit, openSeeMore: (row: HomeRow) -> Unit) -> Unit,
    seeMore: @Composable (row: HomeRow, openDetails: (animeId: Int) -> Unit) -> Unit,
    details: @Composable (
        animeId: Int,
        openDetails: (animeId: Int) -> Unit,
        openRecommendations: (animeId: Int) -> Unit,
        openSources: () -> Unit,
        openPlayer: (PlayRequest) -> Unit,
    ) -> Unit,
    recommendations: @Composable (animeId: Int, openDetails: (animeId: Int) -> Unit) -> Unit = { _, _ -> },
    section: @Composable (section: Section, openSignIn: () -> Unit) -> Unit = { it, _ -> SectionPlaceholder(it) },
    search: @Composable (openDetails: (animeId: Int) -> Unit, openGenre: (genre: SearchGenre) -> Unit) -> Unit = { _, _ -> },
    genre: @Composable (genre: SearchGenre, order: GenreOrder, openDetails: (animeId: Int) -> Unit) -> Unit = { _, _, _ -> },
    discover: @Composable (openDetails: (animeId: Int) -> Unit, openSeeMore: (row: DiscoverRow) -> Unit) -> Unit = { _, _ ->
        SectionPlaceholder(Section.DISCOVER)
    },
    schedule: @Composable (openDetails: (animeId: Int) -> Unit) -> Unit = {
        SectionPlaceholder(Section.SCHEDULE)
    },
    sources: @Composable (openSignIn: () -> Unit) -> Unit = { section(Section.SETTINGS, it) },
    updates: @Composable (openSignIn: () -> Unit) -> Unit = { section(Section.SETTINGS, it) },
    signIn: @Composable (purpose: SignInPurpose, leave: () -> Unit, goHome: () -> Unit) -> Unit = { _, _, _ -> },
    // Asked when Profile is chosen: signed out, it opens [signedOutProfile] rather than the profile.
    signedIn: () -> Boolean = { true },
    // The AniList account signed in on this TV, for the rail's profile. Null while signed out.
    profile: AniListProfile? = null,
    signedOutProfile: @Composable (openSignIn: () -> Unit) -> Unit = {},
    // Your lists, as Profile opens them while signed in. Browse opens Discover.
    library: @Composable (
        openDetails: (animeId: Int) -> Unit,
        browse: () -> Unit,
        openSignIn: () -> Unit,
    ) -> Unit = { _, _, _ -> SectionPlaceholder(Section.PROFILE) },
    player: @Composable (request: PlayRequest, back: () -> Unit, playNext: (PlayRequest) -> Unit) -> Unit = { _, _, _ -> },
    // Takes focus back to what last had it on Home, or Home's first button. Given by the caller to bring focus back after
    // something over the screens closes.
    homeFocus: FocusRequester = remember { FocusRequester() },
    // Called as Settings opens, while the screen before it is still the one on show, so Report a bug can name that screen.
    beforeSettings: () -> Unit = {},
    // Lets what shows over the screens open them, such as Pair a phone on a sent report.
    actions: NavigationActions = remember { NavigationActions() },
    // The section the app opens on, over Home.
    startOn: Section = Section.HOME,
) {
    val backStack =
        rememberSaveable(saver = BackStackSaver) {
            mutableStateListOf<Screen>(Screen.Home).apply { if (startOn != Section.HOME) add(Screen.Section(startOn)) }
        }
    SideEffect {
        actions.openPairPhone = {
            if (backStack.lastOrNull() !is Screen.SignIn) backStack.add(Screen.SignIn(SignInPurpose.PairPhone))
        }
        actions.openUpdates = {
            beforeSettings()
            backStack.add(Screen.Updates)
        }
    }
    // Crash reports say which screen was on show.
    val onShow = backStack.lastOrNull()?.reportName()
    LaunchedEffect(onShow) { onShow?.let(CrashContext::screen) }
    // One crossfade each way. The default Back preview shrinks the screen as for a phone's back swipe, which a remote doesn't have.
    val dimensions = NeoTheme.dimensions
    val fade = tween<Float>(dimensions.durationBackdropMillis, easing = dimensions.easeStandard)
    val crossfade = fadeIn(fade) togetherWith fadeOut(fade)
    NavDisplay(
        backStack = backStack,
        onBack = { backStack.removeLastOrNull() },
        entryDecorators =
            listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
        transitionSpec = { crossfade },
        popTransitionSpec = { crossfade },
        predictivePopTransitionSpec = { crossfade },
        entryProvider =
            entryProvider {
                val openDetails: (Int) -> Unit = { animeId -> backStack.add(Screen.Details(animeId, nextVisit(backStack))) }
                val openSignIn: () -> Unit = { backStack.add(Screen.SignIn()) }

                fun openSection(section: Section) {
                    if (section == Section.SETTINGS) beforeSettings()
                    backStack.goTo(
                        when {
                            section == Section.HOME -> Screen.Home
                            section == Section.PROFILE && !signedIn() -> Screen.SignedOutProfile
                            else -> Screen.Section(section)
                        },
                    )
                }

                // A screen fading out keeps its focus until the next one takes it, which can wait for that screen to load.
                // Only the top screen takes the remote's keys, so a quick press can't move focus on the one left behind.
                // Nor can it take focus back: a screen that places focus when it has none would take it from the next one.
                @Composable
                fun Screen.TakesKeysOnTop(content: @Composable () -> Unit) {
                    val screen = this
                    Box(
                        Modifier
                            .onPreviewKeyEvent { it.key != Key.Back && screen != backStack.lastOrNull() }
                            .focusProperties { onEnter = { if (screen != backStack.lastOrNull()) cancelFocusChange() } }
                            .focusGroup(),
                    ) { content() }
                }

                // The sidebar is part of each screen, so it fades in and out with it, marking the section the screen is in.
                @Composable
                fun Screen.WithRail(
                    onReturn: (() -> Unit)? = null,
                    content: @Composable () -> Unit,
                ) {
                    // Not read again as the stack changes, or the mark would move on a screen that's on its way out.
                    val section = remember { backStack.take(backStack.indexOf(this) + 1).railSection() }
                    TakesKeysOnTop {
                        BesideRail(
                            section = section,
                            onSelect = ::openSection,
                            profile = profile,
                            top = ownSection() != null,
                            hidden = section == Section.SETTINGS,
                            onReturn = onReturn,
                            content = content,
                        )
                    }
                }
                entry<Screen.Home> {
                    // Home remembers what had focus, for the sidebar to send it back to. The restorer sets how focus
                    // enters the group after it. When a section that had focus closes, focus enters Home again from the top
                    // left, which is the sidebar's corner, so it's sent past.
                    it.WithRail(onReturn = { homeFocus.requestFocus() }) {
                        Box(Modifier.focusRequester(homeFocus).focusRestorer().focusGroup()) {
                            home(openDetails) { row -> backStack.add(Screen.SeeMore(row)) }
                        }
                    }
                }
                entry<Screen.Section> {
                    it.WithRail {
                        when (it.section) {
                            Section.SEARCH -> {
                                search(openDetails) { genre -> backStack.add(Screen.Genre(genre)) }
                            }

                            Section.DISCOVER -> {
                                discover(openDetails) { row ->
                                    backStack.add(
                                        when (row) {
                                            is DiscoverRow.Season -> Screen.SeeMore(HomeRow.THIS_SEASON)
                                            is DiscoverRow.Genre -> Screen.Genre(row.genre, GenreOrder.TRENDING)
                                        },
                                    )
                                }
                            }

                            Section.SCHEDULE -> {
                                schedule(openDetails)
                            }

                            Section.PROFILE -> {
                                library(
                                    openDetails,
                                    { backStack.add(Screen.Section(Section.DISCOVER)) },
                                    openSignIn,
                                )
                            }

                            else -> {
                                section(it.section, openSignIn)
                            }
                        }
                    }
                }
                entry<Screen.Genre> { it.WithRail { genre(it.genre, it.order, openDetails) } }
                entry<Screen.SeeMore> { it.WithRail { seeMore(it.row, openDetails) } }
                entry<Screen.Details> {
                    it.WithRail {
                        details(
                            it.animeId,
                            openDetails,
                            { animeId -> backStack.add(Screen.Recommendations(animeId, nextVisit(backStack))) },
                            {
                                beforeSettings()
                                backStack.add(Screen.Sources)
                            },
                            { request -> backStack.add(Screen.Player(request)) },
                        )
                    }
                }
                entry<Screen.Sources> { it.WithRail { sources(openSignIn) } }
                entry<Screen.Updates> { it.WithRail { updates(openSignIn) } }
                entry<Screen.SignedOutProfile> {
                    it.WithRail { signedOutProfile(openSignIn) }
                }
                entry<Screen.SignIn> {
                    it.TakesKeysOnTop {
                        signIn(it.purpose, { if (backStack.lastOrNull() is Screen.SignIn) backStack.removeLastOrNull() }) {
                            backStack.retainAll(listOf(Screen.Home))
                        }
                    }
                }
                entry<Screen.Player> {
                    it.TakesKeysOnTop {
                        player(it.request, { backStack.removeLastOrNull() }) { next ->
                            // The next episode takes this one's place, so Back still returns to Details.
                            if (backStack.lastOrNull() is Screen.Player) backStack[backStack.lastIndex] = Screen.Player(next)
                        }
                    }
                }
                entry<Screen.Recommendations> { it.WithRail { recommendations(it.animeId, openDetails) } }
            },
    )
}
