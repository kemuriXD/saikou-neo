package ani.saikou.neo.tv.setup

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import ani.saikou.neo.shared.pairing.TvSignInState
import ani.saikou.neo.shared.pairing.TvSignInViewModel
import ani.saikou.neo.shared.setup.SetupState
import ani.saikou.neo.shared.setup.SetupViewModel
import ani.saikou.neo.shared.sources.Adding
import ani.saikou.neo.shared.sources.SourcesFromPhoneViewModel
import ani.saikou.neo.shared.sources.SourcesViewModel
import ani.saikou.neo.tv.settings.FromPhone
import ani.saikou.neo.tv.settings.FromPhoneBoard
import ani.saikou.neo.tv.settings.FromPhonePanel
import ani.saikou.neo.tv.settings.SourceActions
import ani.saikou.neo.tv.settings.SourcePanel
import ani.saikou.neo.tv.settings.SourcesPanels
import ani.saikou.neo.tv.settings.SourcesUi
import ani.saikou.neo.tv.settings.onBoard
import ani.saikou.neo.tv.signin.SignInScreen

/**
 * How setup makes its boards' ViewModels: [newSignIn] for Sign in's, and [newFromPhone] and [newSources] for adding a
 * source from a phone or with a code. Each is made when its screen shows and cleared when it goes, with the connection
 * it listens on.
 */
class SetupBoards(
    val newSignIn: () -> TvSignInViewModel,
    val newFromPhone: () -> SourcesFromPhoneViewModel,
    val newSources: () -> SourcesViewModel,
)

/**
 * First-run setup with what its screens need: [state] and [setup] for the choices and moving on, and [boards] for the
 * boards that wait for a phone. [onSignedIn] hears when a phone signs the TV in.
 */
@Composable
fun FirstRunSetup(
    state: SetupState,
    setup: SetupViewModel,
    boards: SetupBoards,
    onSignedIn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ui = remember { SourcesUi() }
    val typeCode = remember { FocusRequester() }
    // Whether Add a source has a panel open or is installing, which keeps its board and ViewModels until it's done.
    var addingSource by remember { mutableStateOf(false) }
    SetupScreen(
        state,
        SetupActions(
            onSubOrDub = setup::chooseSubOrDub,
            onOpeningsAndEndings = setup::chooseOpeningsAndEndings,
            onNextEpisode = setup::chooseNextEpisode,
            onNext = setup::next,
            onBack = setup::back,
            onSkip = setup::skip,
            onTypeCode = { ui.panel = SourcePanel.Add },
        ),
        signIn = { chrome -> OwnViewModels { SetupSignIn(chrome, boards, onSignedIn, onLeave = setup::next, onRefresh = setup::refresh) } },
        addSource = { chrome ->
            OwnViewModels {
                SetupAddSource(chrome, ui, typeCode, boards, onBusy = { addingSource = it })
            }
        },
        typeCode = typeCode,
        addingSource = addingSource,
        modifier = modifier,
    )
}

/**
 * Your list's Sign in board, with [signIn] from [boards]. [onSignedIn] hears when a phone signs the TV in, then
 * [onRefresh] reads the account. [onLeave] moves on, as Later does.
 */
@Composable
private fun SetupSignIn(
    chrome: SetupChrome,
    boards: SetupBoards,
    onSignedIn: () -> Unit,
    onLeave: () -> Unit,
    onRefresh: () -> Unit,
    signIn: TvSignInViewModel = viewModel { boards.newSignIn() },
) {
    val signInState by signIn.state.collectAsStateWithLifecycle()
    val signedIn by rememberUpdatedState(onSignedIn)
    val refresh by rememberUpdatedState(onRefresh)
    LaunchedEffect(signInState is TvSignInState.SignedIn) {
        if (signInState is TvSignInState.SignedIn) {
            signedIn()
            refresh()
        }
    }
    // No pairing in the background, as on Sign in.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { signIn.cancel() }
    // Cancel and Not now move on, as Later does.
    SignInScreen(signInState, onNewCode = signIn::newCode, onLeave = onLeave, onHome = onRefresh, setup = chrome)
}

/**
 * Add a source's board, with [board] and [sources] from [boards], and the panels they open.
 * [onBusy] hears whether a panel is open or sources are installing, which keeps this until they're done.
 */
@Composable
private fun SetupAddSource(
    chrome: SetupChrome,
    ui: SourcesUi,
    typeCode: FocusRequester,
    boards: SetupBoards,
    onBusy: (Boolean) -> Unit,
    board: SourcesFromPhoneViewModel = viewModel { boards.newFromPhone() },
    sources: SourcesViewModel = viewModel { boards.newSources() },
) {
    val boardState by board.state.collectAsStateWithLifecycle()
    val sourcesState by sources.state.collectAsStateWithLifecycle()
    // Leaving a board on setup gives a new one, as setup's screen stays.
    val again = {
        board.cancel()
        board.newCode()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { board.cancel() }
    val fromPhone =
        FromPhone(
            boardState,
            onNewCode = board::newCode,
            onMatch = board::confirmCodes,
            onNoMatch = board::codesDontMatch,
            onInstall = board::install,
            onClose = again,
        )
    Box(Modifier.fillMaxSize()) {
        // What the phone sent shows in a panel over setup's ink, as it does over Sources.
        if (boardState.onBoard) FromPhoneBoard(fromPhone, chrome)
        FromPhonePanel(fromPhone)
        val actions = SourceActions(sources::add, sources::dismiss, onToggle = sources::toggle, onAddTicked = sources::addTicked)
        SourcesPanels(sourcesState, ui, actions, emptyMap())
    }
    val busy = !boardState.onBoard || ui.panel != null || sourcesState.adding is Adding.Choosing
    val reportBusy by rememberUpdatedState(onBusy)
    LaunchedEffect(busy) { reportBusy(busy) }
    // Leaving the board some other way, such as Back, starts it afresh next time.
    DisposableEffect(Unit) {
        onDispose {
            reportBusy(false)
            ui.panel = null
        }
    }
    // Once Add a source's panel closes with nothing added, focus goes back to Type a code.
    var typing by remember { mutableStateOf(false) }
    LaunchedEffect(ui.panel) {
        if (ui.panel == null && typing) {
            val _ = runCatching { typeCode.requestFocus() }
        }
        typing = ui.panel != null
    }
}

/** ViewModels that last while [content] shows, rather than as long as the screen. */
@Composable
private fun OwnViewModels(content: @Composable () -> Unit) {
    val owner =
        remember {
            object : ViewModelStoreOwner {
                override val viewModelStore = ViewModelStore()
            }
        }
    DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner, content = content)
}
