package ani.saikou.neo.phone

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ani.saikou.neo.shared.account.AccountState
import ani.saikou.neo.shared.account.MalConnectViewModel
import ani.saikou.neo.shared.account.PhoneAccountViewModel
import ani.saikou.neo.shared.crash.CrashContext
import ani.saikou.neo.shared.discord.DiscordPhoneViewModel
import ani.saikou.neo.shared.discord.DiscordTvsState
import ani.saikou.neo.shared.discord.DiscordTvsViewModel
import ani.saikou.neo.shared.discord.status.DiscordStatusViewModel
import ani.saikou.neo.shared.pairing.PairCodeViewModel
import ani.saikou.neo.shared.pairing.PairTvState
import ani.saikou.neo.shared.pairing.PairTvViewModel
import ani.saikou.neo.shared.pairing.PairingRequest
import ani.saikou.neo.shared.pairing.ReportsFromTvsViewModel
import ani.saikou.neo.shared.report.ClosedUnexpectedlyViewModel
import ani.saikou.neo.shared.settings.Setting
import ani.saikou.neo.shared.settings.SettingsViewModel
import ani.saikou.neo.shared.sources.SendSourcesState
import ani.saikou.neo.shared.sources.SendSourcesViewModel
import ani.saikou.neo.shared.update.AppUpdateState
import kotlinx.coroutines.launch

/**
 * The screens on the tabs, each tab with a back stack of its own ([PhonePlaces]). Account is the Profile tab's first
 * page. Pair is 3.4 to 3.8, which follow [PairTvViewModel]. SendScan and SendType find the TV for Send a source, and
 * Send is 4.2 to 4.10, which follow [SendSourcesViewModel]. Report is 5.1 to 5.3 from Profile, and Finish is 5.4 to 5.6
 * for a report from a TV. Updates is 8.3 to 8.8, from Home or Profile. MyAnimeList is 9.1 to 9.6 from Profile, and
 * MalPicker is 9.2. Discord is 10.1 and 10.2 from Profile, DiscordPicker is 10.3, and DiscordStatus is 10.8 and 10.9
 * from Discord.
 */
internal enum class PhoneScreen {
    Home,
    Account,
    Scan,
    Type,
    Pair,
    SendScan,
    SendType,
    Send,
    Report,
    Finish,
    Updates,
    MyAnimeList,
    MalPicker,
    Discord,
    DiscordPicker,
    DiscordStatus,
}

/** The screen's name in crash reports: the account [state]'s screen, or the [top] one once signed in. */
internal fun reportName(
    state: AccountState,
    top: PhoneScreen,
): String =
    when (state) {
        AccountState.Loading -> "loading"
        AccountState.Verifying -> "checking"
        is AccountState.SignedOut -> if (state.problem == null) "welcome" else "sign_in_problem"
        is AccountState.SignedIn if state.justSignedIn -> "signed_in"
        is AccountState.SignedIn -> top.name.replace(Regex("(?<=[a-z])(?=[A-Z])"), "_").lowercase()
    }

/**
 * The title a bug report shows for the screen [reportName] called [name], or null for a name it doesn't know, such as
 * one from an older version (#741).
 */
@StringRes
internal fun reportTitle(name: String): Int? =
    when (name) {
        "loading" -> R.string.report_screen_loading
        "checking" -> R.string.report_screen_checking
        "welcome" -> R.string.report_screen_welcome
        "sign_in_problem" -> R.string.report_screen_sign_in_problem
        "signed_in" -> R.string.report_screen_signed_in
        "home" -> R.string.report_screen_home
        "account" -> R.string.account_title
        "scan", "type" -> R.string.pair_title
        "pair" -> R.string.report_screen_pair
        "send_scan", "send_type", "send" -> R.string.send_title
        "report" -> R.string.report_title
        "finish" -> R.string.report_finish_title
        "updates" -> R.string.phone_updates_title
        "my_anime_list" -> R.string.mal_title
        "mal_picker" -> R.string.report_screen_mal_picker
        "discord" -> R.string.discord_title
        "discord_picker" -> R.string.report_screen_discord_picker
        "discord_status" -> R.string.discord_status_title
        else -> null
    }

/**
 * Welcome until the phone is signed in, then 1.3 Signed in once and Home, then the tabs: Home, with pairing behind
 * its buttons, and Profile. A sign-in that didn't work shows 1.4 in place of Welcome.
 */
@Composable
internal fun PhoneApp(
    accounts: PhoneAccountViewModel,
    pairing: PairTvViewModel,
    sources: SendSourcesViewModel,
    settings: SettingsViewModel,
    closed: ClosedUnexpectedlyViewModel,
    version: String,
    openInBrowser: (url: String) -> Unit,
    waiting: ReportsFromTvsViewModel,
    reports: PhoneReports,
    appUpdate: AppUpdateState? = null,
    updates: PhoneUpdates = PhoneUpdates(),
    mal: MalConnectViewModel? = null,
    discord: DiscordPhoneViewModel? = null,
    discordTvs: DiscordTvsViewModel? = null,
    discordStatus: DiscordStatusViewModel? = null,
) {
    val state by accounts.state.collectAsStateWithLifecycle()
    LaunchedEffect(accounts) { accounts.browser.collect(openInBrowser) }
    val browse by rememberUpdatedState(openInBrowser)
    LaunchedEffect(mal) { mal?.browser?.collect { browse(it) } }
    LaunchedEffect(discord) { discord?.browser?.collect { browse(it) } }
    LaunchedEffect(discordTvs) { discordTvs?.browser?.collect { browse(it) } }
    var places by rememberSaveable(stateSaver = PhonePlaces.Saver) { mutableStateOf(PhonePlaces()) }
    // Crash reports say which screen was on show.
    val onShow = reportName(state, places.screen)
    LaunchedEffect(onShow) { CrashContext.screen(onShow) }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        // A fade between Welcome, checking, the result and Home, in place of a hard cut.
        AnimatedContent(
            state,
            transitionSpec = { accountFade() },
            contentKey = ::screenOf,
            label = "account",
        ) { current ->
            when (current) {
                AccountState.Loading -> {
                    Box(Modifier.fillMaxSize())
                }

                is AccountState.SignedIn if current.justSignedIn -> {
                    // Back from 1.3 goes Home; Pair a TV goes to scanning, with Home behind it.
                    BackHandler(onBack = accounts::confirmSignIn)
                    SignedInScreen(current.profile) {
                        places = PhonePlaces().open(PhoneScreen.Scan)
                        accounts.confirmSignIn()
                    }
                }

                is AccountState.SignedIn -> {
                    BackHandler(enabled = places.canGoBack) { places = places.back() }
                    val signOut = {
                        // Next time the phone signs in, it starts on Home.
                        places = PhonePlaces()
                        accounts.signOut()
                    }
                    SignedIn(
                        current,
                        PhoneModels(pairing, sources, settings, waiting, reports, mal, discord, discordTvs, discordStatus),
                        PhoneUpdateModel(appUpdate, updates),
                        places,
                        version,
                        openInBrowser,
                        signOut,
                    ) { change -> places = change(places) }
                }

                is AccountState.SignedOut -> {
                    val problem = current.problem
                    if (problem == null) {
                        val saved by settings.state.collectAsStateWithLifecycle()
                        WelcomeScreen(
                            onSignIn = accounts::signIn,
                            crashReports = saved?.crashReports ?: true,
                            onCrashReports = { settings.choose(Setting.CRASH_REPORTS, it) },
                        )
                    } else {
                        // Back from 1.4 goes to plain Welcome.
                        BackHandler(onBack = accounts::dismissProblem)
                        SignInProblemScreen(problem, onTryAgain = accounts::signIn)
                    }
                }

                AccountState.Verifying -> {
                    CheckingScreen()
                }
            }
        }
        // 5.7 over whichever screen opens first, once the saved account is read.
        if (state != AccountState.Loading) {
            val prompt by closed.state.collectAsStateWithLifecycle()
            ClosedUnexpectedlyDialog(prompt, onSend = closed::send, onClose = closed::close)
        }
    }
}

/**
 * Checking appears at once, since it's what the app comes back from the browser on; a fade from Welcome would show
 * Welcome during the return. Everything after it fades.
 */
private fun AnimatedContentTransitionScope<AccountState>.accountFade(): ContentTransform =
    if (targetState == AccountState.Verifying) {
        EnterTransition.None togetherWith ExitTransition.None
    } else {
        fadeIn() togetherWith fadeOut()
    }

/** Which account screen a state shows. The fade runs only when this changes, not when the profile updates. */
private fun screenOf(state: AccountState): Any =
    when (state) {
        is AccountState.SignedIn -> state.justSignedIn
        is AccountState.SignedOut -> state.problem ?: "welcome"
        else -> state
    }

/** The models the signed-in screens follow. */
private class PhoneModels(
    val pairing: PairTvViewModel,
    val sources: SendSourcesViewModel,
    val settings: SettingsViewModel,
    val waiting: ReportsFromTvsViewModel,
    val reports: PhoneReports,
    /** Null in builds that can't sign in to MyAnimeList. */
    val mal: MalConnectViewModel?,
    /** Null in builds without a Discord application ID. */
    val discord: DiscordPhoneViewModel?,
    /** Your TVs on Settings > Discord, with [discord]. */
    val discordTvs: DiscordTvsViewModel?,
    /** What the Discord status shows. Null in builds without a Discord application ID. */
    val discordStatus: DiscordStatusViewModel?,
)

/** In-app updates (#642): where they are, null in builds that don't check, and what Updates does. */
private class PhoneUpdateModel(
    val state: AppUpdateState?,
    val actions: PhoneUpdates,
)

@Composable
private fun SignedIn(
    account: AccountState.SignedIn,
    models: PhoneModels,
    updates: PhoneUpdateModel,
    places: PhonePlaces,
    version: String,
    openInBrowser: (url: String) -> Unit,
    signOut: () -> Unit,
    go: ((PhonePlaces) -> PhonePlaces) -> Unit,
) {
    val open = { screen: PhoneScreen -> go { it.open(screen) } }
    val back = { go { it.back() } }
    val pairing = models.pairing
    val sources = models.sources
    val settings = models.settings
    val reports = models.reports
    val codes: PairCodeViewModel = viewModel { PairCodeViewModel() }
    val tvs by pairing.tvs.collectAsStateWithLifecycle()
    val reachable by pairing.reachable.collectAsStateWithLifecycle()
    val outdated by pairing.outdated.collectAsStateWithLifecycle()
    val waiting by models.waiting.reports.collectAsStateWithLifecycle()
    val appUpdate = updates.state
    // Each report gets a model of its own, so a new one starts empty. Finish names the TV report by its code.
    var reportRun by rememberSaveable { mutableIntStateOf(0) }
    var finishing by rememberSaveable { mutableStateOf("") }
    var opening by remember { mutableStateOf<OpeningReport?>(null) }
    val scope = rememberCoroutineScope()
    val reportBug = {
        // The screen on show is taken before Report a bug covers it.
        scope.launch {
            val context = CrashContext.snapshot()
            opening = OpeningReport(reports.capture(), context)
            reportRun++
            open(PhoneScreen.Report)
        }
        Unit
    }
    // Scanning or typing gives way to pairing, so Back from any pairing screen goes Home.
    val pair = { request: PairingRequest ->
        pairing.start(request)
        go { it.home(PhoneScreen.Pair) }
    }
    val openType = {
        codes.clearCode()
        open(PhoneScreen.Type)
    }
    // The TV whose options opened Send a source. Its name heads the screens that follow.
    var sendTo by rememberSaveable { mutableStateOf("") }
    val send = { request: PairingRequest ->
        sources.start(request)
        go { it.home(PhoneScreen.Send) }
    }
    val leavePairing = {
        // While the account is going to the TV, stay and wait for its answer.
        if ((pairing.state.value as? PairTvState.CheckCode)?.sending != true) {
            pairing.cancel()
            go { it.home() }
        }
    }

    // A TV just connected to Discord: back from the picker to Settings > Discord, which says so (10.4).
    val discordSnackbars = remember { SnackbarHostState() }
    var justConnected by rememberSaveable { mutableStateOf<String?>(null) }
    val leavePicker by rememberUpdatedState { go { it.leave(PhoneScreen.DiscordPicker) } }
    LaunchedEffect(models.discordTvs) {
        models.discordTvs?.connected?.collect { name ->
            justConnected = name
            leavePicker()
        }
    }

    TabbedScreen(places, onSelect = { tab -> go { it.select(tab) } }) { screen ->
        when (screen) {
            PhoneScreen.Home -> {
                // Back on Home, ask Your TVs again, so a TV that signed out meanwhile shows it (#602).
                LaunchedEffect(Unit) { models.waiting.refresh() }
                HomeScreen(
                    account.profile,
                    onAccount = { go { it.select(PhoneTab.Profile) } },
                    tvs = tvs,
                    reachable = reachable,
                    outdated = outdated,
                    onScan = { open(PhoneScreen.Scan) },
                    onType = { openType() },
                    onRemoveTv = { pairing.removeTv(it.id) },
                    onRenameTv = { tv, name -> pairing.renameTv(tv.id, name) },
                    onSendSource = {
                        sendTo = it.name
                        // A paired TV needs no code (#773). One that can't be reached offers its code then.
                        if (!it.needsPairing) {
                            sources.start(it)
                            go { it.home(PhoneScreen.Send) }
                        } else {
                            open(PhoneScreen.SendScan)
                        }
                    },
                    onSendSourceToAnyTv = {
                        sendTo = ""
                        open(PhoneScreen.SendScan)
                    },
                    waiting = if (reports.canSend) waiting else emptyList(),
                    onFinishReport = {
                        finishing = it.code
                        reportRun++
                        open(PhoneScreen.Finish)
                    },
                    onDismissReport = { models.waiting.dismiss(it.code) },
                    update = appUpdate?.available,
                    onOpenUpdate = { open(PhoneScreen.Updates) },
                )
            }

            PhoneScreen.Report -> {
                val model =
                    viewModel(key = "report-$reportRun") {
                        opening.let {
                            reports.newReport(
                                it?.shot,
                                it?.context ?: CrashContext.snapshot(),
                            )
                        }
                    }
                ReportRoute(model, reports, version, opening?.context?.get("screen"), openInBrowser, leave = back)
            }

            PhoneScreen.Finish -> {
                FinishReport(waiting, finishing, reportRun, start = reports.finish, gone = back) { model ->
                    ReportRoute(model, reports, version, screen = null, openInBrowser, leave = back)
                }
            }

            PhoneScreen.Account -> {
                val saved by settings.state.collectAsStateWithLifecycle()
                AccountScreen(
                    account.profile,
                    version,
                    onOpen = openInBrowser,
                    onSignOut = signOut,
                    crashReports = saved?.crashReports ?: true,
                    onCrashReports = { settings.choose(Setting.CRASH_REPORTS, it) },
                    onReportBug = reportBug.takeIf { reports.canSend },
                    updates = appUpdate?.available?.let { stringResource(R.string.phone_updates_available, releaseName(it)) },
                    onUpdates = { open(PhoneScreen.Updates) }.takeIf { appUpdate != null },
                    onMyAnimeList = { open(PhoneScreen.MyAnimeList) }.takeIf { models.mal != null },
                    onDiscord = { open(PhoneScreen.Discord) }.takeIf { models.discord != null },
                )
            }

            PhoneScreen.MyAnimeList -> {
                models.mal?.let { mal ->
                    val malState by mal.state.collectAsStateWithLifecycle()
                    // Each time it shows, and on coming back to the app, look again for which TVs are in reach and which still
                    // have MyAnimeList, such as one signed out on the TV meanwhile (#774).
                    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { mal.refresh() }
                    MalScreen(malState, MalActions(back, { open(PhoneScreen.MalPicker) }, mal::retry, mal::dismiss))
                }
            }

            PhoneScreen.MalPicker -> {
                models.mal?.let { mal ->
                    val malState by mal.state.collectAsStateWithLifecycle()
                    LaunchedEffect(Unit) { mal.refresh() }
                    MalPickerScreen(malState, onBack = back) { tvId ->
                        // The browser comes back to MyAnimeList, which shows how it went.
                        mal.connect(tvId)
                        back()
                    }
                }
            }

            PhoneScreen.Discord -> {
                models.discord?.let { discord ->
                    val discordState by discord.state.collectAsStateWithLifecycle()
                    val tvs = models.discordTvs
                    val connectedText = justConnected?.let { stringResource(R.string.discord_tvs_connected, it) }
                    LaunchedEffect(connectedText) {
                        connectedText ?: return@LaunchedEffect
                        discordSnackbars.showSnackbar(connectedText)
                        justConnected = null
                    }
                    val signOut = {
                        // Sign out also disconnects every TV it can reach (10.6, 10.7).
                        tvs?.signOut()
                        discord.signOut()
                    }
                    val tvState = tvs?.state?.collectAsStateWithLifecycle()?.value
                    LaunchedEffect(tvs) { tvs?.refresh() }
                    val slots = if (tvs != null && tvState != null) discordTvSlots(tvState, discordTvActions(tvs, open)) else DiscordSlots()
                    val status =
                        models.discordStatus?.let { model ->
                            @Composable {
                                val page by model.state.collectAsStateWithLifecycle()
                                YourDiscordStatus(page.settings) { open(PhoneScreen.DiscordStatus) }
                            }
                        }
                    DiscordScreen(
                        discordState,
                        DiscordActions(back, discord::connect, discord::retry, discord::dismiss, signOut),
                        slots,
                        discordSnackbars,
                        status,
                    )
                }
            }

            PhoneScreen.DiscordPicker -> {
                models.discordTvs?.let { tvs ->
                    val tvState by tvs.state.collectAsStateWithLifecycle()
                    LaunchedEffect(Unit) { tvs.refresh() }
                    DiscordPickerScreen(tvState, back, tvs::connect, discordTvActions(tvs, open))
                }
            }

            PhoneScreen.DiscordStatus -> {
                val discord = models.discord
                val model = models.discordStatus
                if (discord != null && model != null) {
                    val profile =
                        discord.state
                            .collectAsStateWithLifecycle()
                            .value.profile
                    val page by model.state.collectAsStateWithLifecycle()
                    // Each time it shows, Your TVs are read again and any TV behind is caught up.
                    LaunchedEffect(Unit) { model.refresh() }
                    // Signed out meanwhile: there's no profile to preview.
                    if (profile == null) LaunchedEffect(back) { back() } else DiscordStatusScreen(page, profile, back, model::choose)
                }
            }

            PhoneScreen.Updates -> {
                // Only builds that check for updates open it (#642).
                appUpdate?.let { UpdatesScreen(it, updates.actions, onBack = back) }
            }

            PhoneScreen.Scan -> {
                PairScanRoute(
                    onClose = back,
                    onType = { openType() },
                    onQrCode = { text -> codes.scanned(text)?.also(pair) != null },
                )
            }

            PhoneScreen.Type -> {
                val code by codes.state.collectAsStateWithLifecycle()
                PairCodeScreen(code, onCodeChange = codes::onCodeChange, onConnect = { codes.connect()?.let(pair) }, onBack = back)
            }

            PhoneScreen.SendScan -> {
                PairScanRoute(
                    onClose = back,
                    onType = {
                        codes.clearCode()
                        open(PhoneScreen.SendType)
                    },
                    onQrCode = { text -> codes.scanned(text)?.also(send) != null },
                    title = R.string.send_title,
                    body = R.string.send_scan_body,
                )
            }

            PhoneScreen.SendType -> {
                val code by codes.state.collectAsStateWithLifecycle()
                PairCodeScreen(code, onCodeChange = codes::onCodeChange, onConnect = { codes.connect()?.let(send) }, onBack = back)
            }

            PhoneScreen.Send -> {
                SendRoute(
                    sources,
                    sendTo.ifEmpty { stringResource(R.string.send_your_tv) },
                ) { next -> go { it.home(next) } }
            }

            PhoneScreen.Pair -> {
                val state by pairing.state.collectAsStateWithLifecycle()
                // Nothing in progress, such as after the app was closed mid-pairing: there's nothing to show here.
                LaunchedEffect(state) { if (state == PairTvState.Idle) leavePairing() }
                BackHandler(onBack = leavePairing)
                PairTvScreen(
                    state,
                    PairTvActions(
                        close = leavePairing,
                        confirm = pairing::confirm,
                        reject = pairing::reject,
                        retry = pairing::retry,
                        scanNew = {
                            pairing.cancel()
                            go { it.home(PhoneScreen.Scan) }
                        },
                        done = leavePairing,
                        // AniList refused this phone's account on the TV: sign out, so Welcome offers a fresh sign-in.
                        signInAgain = {
                            pairing.cancel()
                            signOut()
                        },
                        typeAgain = {
                            pairing.cancel()
                            codes.clearCode()
                            go { it.home(PhoneScreen.Type) }
                        },
                    ),
                    typed = pairing.typed,
                )
            }
        }
    }
}

/** The screen on show, with the bottom bar over it where it has one. */
@Composable
internal fun TabbedScreen(
    places: PhonePlaces,
    onSelect: (PhoneTab) -> Unit,
    screen: @Composable (PhoneScreen) -> Unit,
) {
    val layer = rememberGraphicsLayer()
    var barHeight by remember { mutableStateOf(USUAL_BAR_HEIGHT) }
    val density = LocalDensity.current
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalBarSpace provides if (places.showsBar) barHeight else 0.dp) {
            Box(if (places.showsBar) Modifier.behindBar(layer) else Modifier) { KeptPlaces(places, screen) }
        }
        if (places.showsBar) {
            PhoneNavBar(
                places.tab,
                onSelect,
                Modifier.align(Alignment.BottomCenter).onSizeChanged { barHeight = with(density) { it.height.toDp() } },
                behind = layer,
            )
        }
    }
}

/** The bar and the space under it, until it has been measured. */
private val USUAL_BAR_HEIGHT = 88.dp

/** 4.2 to 4.10. Back on the picks goes back to the link; anywhere else it leaves, as Close does, for [leave]. */
@Composable
private fun SendRoute(
    sources: SendSourcesViewModel,
    tvName: String,
    leave: (then: PhoneScreen?) -> Unit,
) {
    val state by sources.state.collectAsStateWithLifecycle()
    val close = {
        // While the picks are going to the TV, stay and wait for its answer.
        if ((sources.state.value as? SendSourcesState.Pick)?.sending != true) {
            sources.cancel()
            leave(null)
        }
    }
    // Nothing in progress, such as after the app was closed mid-way: there's nothing to show here.
    LaunchedEffect(state) { if (state == SendSourcesState.Idle) leave(null) }
    BackHandler { if (state is SendSourcesState.Pick) sources.backToLink() else close() }
    SendSourcesScreen(
        state,
        tvName,
        SendSourcesActions(
            close = close,
            confirm = sources::confirm,
            reject = sources::reject,
            linkChange = sources::onLinkChange,
            check = sources::check,
            toggle = sources::toggle,
            back = sources::backToLink,
            send = sources::send,
            scanAgain = {
                sources.cancel()
                leave(PhoneScreen.SendScan)
            },
            retry = sources::retry,
        ),
    )
}

private fun discordTvActions(
    tvs: DiscordTvsViewModel,
    open: (PhoneScreen) -> Unit,
) = DiscordTvActions({ open(PhoneScreen.DiscordPicker) }, tvs::disconnect, tvs::retry, tvs::dismiss, tvs::dismissStillShowing)

/** Your TVs on Settings > Discord (10.2), their messages at the top (10.13), and 10.7 once signed out. */
private fun discordTvSlots(
    state: DiscordTvsState,
    actions: DiscordTvActions,
): DiscordSlots =
    DiscordSlots(
        signedInTop = { DiscordTvMessage(state.problem, actions) },
        signedOutTop = { DiscordStillShowing(state.stillShowing, actions.dismissStillShowing) },
        tvs = { DiscordTvList(state, actions) },
    )
