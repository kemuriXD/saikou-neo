package ani.saikou.neo.tv

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Choreographer
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.tv.material3.Surface
import ani.saikou.neo.extension.api.ExtensionApi
import ani.saikou.neo.shared.account.AniListAccountClient
import ani.saikou.neo.shared.account.KeystoreAccountStore
import ani.saikou.neo.shared.account.KeystoreMalAccountStore
import ani.saikou.neo.shared.account.ListButtonState
import ani.saikou.neo.shared.account.ListButtonViewModel
import ani.saikou.neo.shared.account.ServiceState
import ani.saikou.neo.shared.account.connectedUser
import ani.saikou.neo.shared.account.malAccountChanges
import ani.saikou.neo.shared.account.removeMalAccount
import ani.saikou.neo.shared.catalogue.AirDate
import ani.saikou.neo.shared.catalogue.AniListClient
import ani.saikou.neo.shared.catalogue.AniZipClient
import ani.saikou.neo.shared.catalogue.AnimeSeason
import ani.saikou.neo.shared.catalogue.ArtLibrary
import ani.saikou.neo.shared.catalogue.FanartTvClient
import ani.saikou.neo.shared.catalogue.KitsuClient
import ani.saikou.neo.shared.catalogue.MalClient
import ani.saikou.neo.shared.catalogue.OmdbClient
import ani.saikou.neo.shared.catalogue.TmdbClient
import ani.saikou.neo.shared.crash.CrashContext
import ani.saikou.neo.shared.details.DetailsState
import ani.saikou.neo.shared.details.DetailsViewModel
import ani.saikou.neo.shared.details.Raters
import ani.saikou.neo.shared.discover.DiscoverViewModel
import ani.saikou.neo.shared.home.ContinueWatchingViewModel
import ani.saikou.neo.shared.home.HomeRow
import ani.saikou.neo.shared.home.HomeViewModel
import ani.saikou.neo.shared.home.Logo
import ani.saikou.neo.shared.home.PopularArtViewModel
import ani.saikou.neo.shared.home.SeeMoreViewModel
import ani.saikou.neo.shared.library.LibraryViewModel
import ani.saikou.neo.shared.pairing.PairedPhoneHandOffs
import ani.saikou.neo.shared.pairing.PairedPhonesViewModel
import ani.saikou.neo.shared.pairing.PrefsPairedPhoneStore
import ani.saikou.neo.shared.pairing.TvAccountViewModel
import ani.saikou.neo.shared.pairing.TvDiscordViewModel
import ani.saikou.neo.shared.pairing.TvReachability
import ani.saikou.neo.shared.pairing.TvSignInState
import ani.saikou.neo.shared.pairing.TvSignInViewModel
import ani.saikou.neo.shared.pairing.discordOnThisTv
import ani.saikou.neo.shared.pairing.openTvPairing
import ani.saikou.neo.shared.pairing.openTvSourcesPairing
import ani.saikou.neo.shared.pairing.thisTv
import ani.saikou.neo.shared.playback.ControlsViewModel
import ani.saikou.neo.shared.playback.NextPlay
import ani.saikou.neo.shared.playback.PlayServer
import ani.saikou.neo.shared.playback.PlayerPhase
import ani.saikou.neo.shared.playback.PlayerViewModel
import ani.saikou.neo.shared.playback.ServersViewModel
import ani.saikou.neo.shared.playback.playRequest
import ani.saikou.neo.shared.report.ClosedPrompt
import ani.saikou.neo.shared.report.ClosedUnexpectedlyViewModel
import ani.saikou.neo.shared.report.PastReportsViewModel
import ani.saikou.neo.shared.report.ReportBugViewModel
import ani.saikou.neo.shared.report.ReportCategory
import ani.saikou.neo.shared.report.captureWindow
import ani.saikou.neo.shared.report.closedRunReportLog
import ani.saikou.neo.shared.report.reportJpeg
import ani.saikou.neo.shared.report.scaledForReport
import ani.saikou.neo.shared.schedule.DeviceScheduleZone
import ani.saikou.neo.shared.schedule.PrefsScheduleFilterStore
import ani.saikou.neo.shared.schedule.ScheduleEvent
import ani.saikou.neo.shared.schedule.ScheduleViewModel
import ani.saikou.neo.shared.search.SearchViewModel
import ani.saikou.neo.shared.settings.PlayerSubtitlesViewModel
import ani.saikou.neo.shared.settings.SettingsViewModel
import ani.saikou.neo.shared.settings.StartScreen
import ani.saikou.neo.shared.settings.SubtitleSettings
import ani.saikou.neo.shared.settings.SubtitleSettingsViewModel
import ani.saikou.neo.shared.settings.appVersion
import ani.saikou.neo.shared.setup.SetupViewModel
import ani.saikou.neo.shared.sources.FromPhoneState
import ani.saikou.neo.shared.sources.PickedSources
import ani.saikou.neo.shared.sources.ShortCodes
import ani.saikou.neo.shared.sources.SourceChecker
import ani.saikou.neo.shared.sources.SourceChecksViewModel
import ani.saikou.neo.shared.sources.SourceDownloads
import ani.saikou.neo.shared.sources.SourceUpdatesViewModel
import ani.saikou.neo.shared.sources.SourcesFromPhoneViewModel
import ani.saikou.neo.shared.sources.SourcesOnTv
import ani.saikou.neo.shared.sources.SourcesViewModel
import ani.saikou.neo.shared.sources.toTvSources
import ani.saikou.neo.shared.update.AppUpdateViewModel
import ani.saikou.neo.tv.details.DetailsScreen
import ani.saikou.neo.tv.details.StreamsActions
import ani.saikou.neo.tv.details.StreamsPanel
import ani.saikou.neo.tv.discover.DiscoverScreen
import ani.saikou.neo.tv.discover.GenreScreen
import ani.saikou.neo.tv.discover.genreYears
import ani.saikou.neo.tv.home.HomeScreen
import ani.saikou.neo.tv.home.SeeMoreScreen
import ani.saikou.neo.tv.home.displayTitle
import ani.saikou.neo.tv.library.LibraryActions
import ani.saikou.neo.tv.library.LibraryScreen
import ani.saikou.neo.tv.player.DiscordWhilePlaying
import ani.saikou.neo.tv.player.LookActions
import ani.saikou.neo.tv.player.Looks
import ani.saikou.neo.tv.player.OnScreen
import ani.saikou.neo.tv.player.PlayerActions
import ani.saikou.neo.tv.player.PlayerScreen
import ani.saikou.neo.tv.player.PlayersOnScreen
import ani.saikou.neo.tv.player.Sample
import ani.saikou.neo.tv.player.StreamVideo
import ani.saikou.neo.tv.player.rememberExoPlayback
import ani.saikou.neo.tv.schedule.ScheduleActions
import ani.saikou.neo.tv.schedule.ScheduleScreen
import ani.saikou.neo.tv.search.SearchScreen
import ani.saikou.neo.tv.settings.AboutSettings
import ani.saikou.neo.tv.settings.AccountSettings
import ani.saikou.neo.tv.settings.AddBy
import ani.saikou.neo.tv.settings.AppUpdates
import ani.saikou.neo.tv.settings.FromPhone
import ani.saikou.neo.tv.settings.OfferedSourcesHost
import ani.saikou.neo.tv.settings.OfferedSourcesPanel
import ani.saikou.neo.tv.settings.PairedPhones
import ani.saikou.neo.tv.settings.PastActions
import ani.saikou.neo.tv.settings.ReportBug
import ani.saikou.neo.tv.settings.ReportFromError
import ani.saikou.neo.tv.settings.Service
import ani.saikou.neo.tv.settings.SettingsCategory
import ani.saikou.neo.tv.settings.SettingsScreen
import ani.saikou.neo.tv.settings.SourceActions
import ani.saikou.neo.tv.settings.SubtitleActions
import ani.saikou.neo.tv.settings.hasPhone
import ani.saikou.neo.tv.setup.FirstRunSetup
import ani.saikou.neo.tv.setup.SetupBoards
import ani.saikou.neo.tv.signin.ProfileSignedOutScreen
import ani.saikou.neo.tv.signin.SignInScreen
import ani.saikou.neo.tv.sources.sourceThreads
import ani.saikou.neo.tv.theme.Look
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.ClosedUnexpectedlyDialog
import ani.saikou.neo.tv.ui.NoticeActions
import ani.saikou.neo.tv.ui.NoticeKeys
import ani.saikou.neo.tv.ui.NoticeOverScreens
import ani.saikou.neo.tv.ui.PopularArt
import ani.saikou.neo.tv.ui.PopularArtHost
import ani.saikou.neo.tv.ui.ReportThis
import ani.saikou.neo.tv.ui.ReportThisHost
import ani.saikou.neo.tv.ui.Section
import ani.saikou.neo.tv.ui.SectionPlaceholder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.TimeZone
import ani.saikou.neo.shared.account.Service as ListService
import ani.saikou.neo.shared.settings.Settings as NeoSettings

class MainActivity :
    ComponentActivity(),
    ReportThisHost,
    PopularArtHost {
    private val app get() = application as NeoApp

    // Report this on an error screen (#559), in builds that can send reports: the screen as it is, then Report a bug
    // on its own over it.
    private val fromError by viewModels<ReportFromErrorHost> { viewModelFactory { initializer { ReportFromErrorHost() } } }
    override val reportThis by lazy {
        if (!app.bugReports.canSend) {
            null
        } else {
            ReportThis { category, back ->
                val context = CrashContext.snapshot()
                captureWindow(this) { screen ->
                    val shot = screen?.let { full -> full.scaledForReport().also { if (it !== full) full.recycle() } }
                    fromError.show(FromError(category, shot, context, back))
                }
            }
        }
    }

    // Asked on every request, so lists follow the setting from the next one on, and the token follows sign-in.
    private val client by lazy {
        AniListClient(
            showUnreleased = { app.settings.value?.showUnairedAnime ?: false },
            isOnline = ::isOnline,
            token = app.catalogueToken,
            saved = app.savedResponses,
            backup = app.backupCatalogue,
            health = app.serviceHealth,
            budget = app.aniListBudget,
        )
    }
    private val aniZip by lazy { AniZipClient() }
    private val library by lazy {
        ArtLibrary(client, aniZip, FanartTvClient(BuildConfig.FANART_TV_API_KEY), TmdbClient(BuildConfig.TMDB_API_KEY))
    }
    private val popularArtSource by viewModels<PopularArtViewModel> {
        viewModelFactory { initializer { PopularArtViewModel(client, library) } }
    }
    override val popularArt by lazy { PopularArt(popularArtSource.picture, popularArtSource::load) }
    private val mal by lazy { MalClient() }
    private val raters by lazy { Raters(mal, OmdbClient(BuildConfig.OMDB_API_KEY)) }
    private val heldKeys =
        HeldKeys(
            systemScale = { Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) },
            afterNextFrame = { drawn -> Choreographer.getInstance().postFrameCallback { drawn() } },
        )

    private val absence = LongAbsence()

    // Paired phones can reach the TV only while the app is in the foreground (ADR 0044).
    private val reachability by lazy { TvReachability(applicationContext, sourcesForPhones()) }

    // Sources a paired phone sent without a code (#773), over whichever screen is showing.
    private val offered by viewModels<OfferedSourcesHost> { viewModelFactory { initializer { OfferedSourcesHost() } } }

    private fun sourcesForPhones() =
        SourcesOnTv(
            has = {
                app.sources.installed
                    .filterNotNull()
                    .first()
                    .toTvSources(ExtensionApi.MIN_VERSION..ExtensionApi.VERSION)
            },
            offer = { phone, picked ->
                // What's installed decides how each one shows, so it must be known first.
                app.sources.installed
                    .filterNotNull()
                    .first()
                // The phone may have been removed since it connected. Phones are answered off the main thread, so this can read.
                val paired = pairedPhoneStore.readPhones().any { it.id == phone.id && it.key == phone.key }
                paired && withContext(Dispatchers.Main) { offered.offer(phone, picked) }
            },
        )

    private val pairedPhoneStore by lazy { PrefsPairedPhoneStore(applicationContext) }

    // What the app knew on the screen Settings opened over, for Report a bug, as Settings would only name itself.
    private var beforeSettings: Map<String, String>? = null

    // The way to add a source picked on an episode with none to play it, for Settings to start as it opens.
    private var addBy by mutableStateOf<AddBy?>(null)

    private fun keepScreenBeforeSettings() {
        beforeSettings = CrashContext.snapshot()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Opened again after a long time away, the app starts on Home rather than where it was left.
        super.onCreate(absence.restore(savedInstanceState))
        // AniList updates that couldn't be sent before go now, on every start, restored or not. Only the TV does this, so
        // the phone never opens the queue. The notice listens from the start, so no change the TV makes goes unsaid (ADR 0056).
        app.notices
        app.sync.flush()
        // Where the system splash shows, it goes with a plain cut to the same lockup in the window background (ADR 0018).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { it.remove() }
        }
        // The window's animations run at the speed HeldKeys sets.
        setContent(parent = window.decorView.createLifecycleAwareWindowRecomposer(heldKeys, lifecycle)) {
            // The settings take a moment to read at start, and nothing shows until they're in.
            val settings = app.settings.collectAsStateWithLifecycle().value ?: return@setContent
            // An episode picked in the player, for the Details under it to open as the player goes.
            var episodeFromPlayer by remember { mutableStateOf<Int?>(null) }
            var showFromPlayer by remember { mutableStateOf(false) }
            // The show, episode and server the player played last, for that episode's servers page to focus the server.
            var played by remember { mutableStateOf<Triple<Int, Int, PlayServer>?>(null) }
            // The servers that stopped answering in the player, by show and episode, for the servers page to mark (#760).
            var failedServers by remember { mutableStateOf(emptyMap<Pair<Int, Int>, Set<PlayServer>>()) }
            // The AniList account on this TV, for Profile and Settings > Connections. Read again once Sign in saves one.
            // With it, the MyAnimeList user the TV mirrors to, while the AniList user it was sent for is signed in, read
            // again whenever a phone connects it or the TV drops it.
            val account =
                viewModel {
                    val store = KeystoreAccountStore(applicationContext)
                    val mal = KeystoreMalAccountStore(applicationContext)
                    TvAccountViewModel(
                        store,
                        readMalUser = { mal.connectedUser(store.readAccount()?.profile?.id)?.name },
                        removeMal = mal::removeMalAccount,
                        malChanges = malAccountChanges,
                        checkAniList = app.sync::checkSignIn,
                    )
                }
            // Discord on this TV (ADR 0045), for Settings > Connections.
            val discordAccount =
                viewModel {
                    val discord = discordOnThisTv(applicationContext)
                    TvDiscordViewModel(discord::read, discord::check, discord::disconnect)
                }
            val profile by account.profile.collectAsStateWithLifecycle()
            val accountRead by account.read.collectAsStateWithLifecycle()
            val malUser by account.malUser.collectAsStateWithLifecycle()
            val signInCheck by account.signIn.collectAsStateWithLifecycle()
            val health by app.serviceHealth.all.collectAsStateWithLifecycle()
            val accountSettings =
                AccountSettings(
                    profile,
                    onSignOut = account::signOut,
                    malUser = malUser,
                    onRemoveMal = account::removeMal,
                    signIn = signInCheck,
                    malDown = health[ListService.MYANIMELIST] is ServiceState.Down,
                    onTryAgain = {
                        when (it) {
                            Service.ANILIST -> account.check()
                            Service.MAL -> app.retryMyAnimeList()
                            Service.DISCORD -> discordAccount.refresh()
                        }
                    },
                )
            // Sources are checked for updates each time the app comes to the front, at most every 12 hours (ADR 0046), so a
            // TV left on for days still checks. Settings counts them.
            val sourceUpdates = viewModel { SourceUpdatesViewModel(app.sources, SourceDownloads(), app.settingsStore) }
            LifecycleEventEffect(Lifecycle.Event.ON_START) { sourceUpdates.checkIfDue() }
            // In-app updates (#78), in builds that check: when the app starts, and again on coming back after 6 hours.
            // On resume, since Android TV shows the install permission as a side panel that only pauses the app.
            val appUpdates = if (app.checksForUpdates) viewModel { app.newAppUpdates() } else null
            val appUpdate = appUpdates?.state?.collectAsStateWithLifecycle()?.value
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { appUpdates?.checkIfDue() }
            // The AniList notice (ADR 0056): Up next shows it in the player, and it shows over every other screen.
            val notice by app.notices.shown.collectAsStateWithLifecycle()
            val noticeActions = remember { NoticeActions(app.notices::undo, app.notices::undoFocused) }
            val players = remember { PlayersOnScreen(app.notices::playing) }
            val noticeKeys = remember { NoticeKeys() }
            val screens = remember { FocusRequester() }
            val homeFocus = remember { FocusRequester() }
            val navigation = remember { NavigationActions() }
            // First-run setup (#707), until it's finished or skipped, and again when Settings runs it.
            val setup = viewModel { SetupViewModel(app.settingsStore, KeystoreAccountStore(applicationContext), app.sources.installed) }
            val setupState by setup.state.collectAsStateWithLifecycle()
            // The screens start once setup is first done, and stay while it runs again.
            var appShown by rememberSaveable { mutableStateOf(false) }
            LaunchedEffect(setupState?.done) { if (setupState?.done == true) appShown = true }
            // Once setup run again is done, focus goes back to Run setup again in Settings.
            val runSetupFocus = remember { FocusRequester() }
            // Where focus goes in setup when something over it, such as the crash report, closes.
            val setupFocus = remember { FocusRequester() }
            var setupRan by remember { mutableStateOf(false) }
            LaunchedEffect(setupState?.done) {
                when (setupState?.done) {
                    false -> {
                        setupRan = appShown
                    }

                    true -> {
                        if (setupRan) {
                            setupRan = false
                            if (!runCatching { runSetupFocus.requestFocus() }.getOrDefault(false)) {
                                val _ = runCatching { screens.requestFocus() }
                            }
                        }
                    }

                    null -> {}
                }
            }
            NeoTheme(Look(settings.titleArtwork, settings.moveLess, settings.clock)) {
                // Every key passes through HeldKeys before it can move focus, and tells the run of episodes someone's
                // there (ADR 0055). While the AniList notice's Undo shows focused, its keys come first (ADR 0056). Test
                // tags double as resource IDs, so :benchmark-tv can find the cards.
                Surface(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .semantics { testTagsAsResourceId = true }
                            .onPreviewKeyEvent {
                                if (it.type == KeyEventType.KeyDown) app.watchingRun.pressed()
                                noticeKeys.onKey(it) || heldKeys.drop(it.nativeKeyEvent)
                            },
                ) {
                    // The screens, which take focus back when the closed-unexpectedly prompt closes. The first time, setup
                    // comes before them; run again from Settings, it shows over them and they wait underneath.
                    Box(Modifier.focusRequester(screens).focusGroup()) {
                        if (!appShown) return@Box
                        NeoNavigation(
                            home = { openDetails, openSeeMore ->
                                // Showing unaired anime or not changes the rows, so Home loads them again.
                                val home =
                                    viewModel(key = "home-${settings.showUnairedAnime}") {
                                        HomeViewModel(client, library, season(), year(), app.history, app.yourList)
                                    }
                                // Continue watching adds your AniList list, so signing in or out reads it again.
                                LaunchedEffect(profile?.id) { home.signedInAs(profile?.id) }
                                val state by home.state.collectAsStateWithLifecycle()
                                // A list button for each featured show, read once, so it's ready as the spotlight moves on.
                                val lists =
                                    state.spotlight?.shows.orEmpty().associate { card ->
                                        card.id to listButton(card.id, profile?.id, settings.privateMode)
                                    }
                                val listStates = lists.mapValues { (_, list) -> list.state.collectAsStateWithLifecycle().value }
                                HomeScreen(
                                    state = state,
                                    onOpen = openDetails,
                                    onPick = home::pick,
                                    onSpotlightInView = home::watchSpotlight,
                                    onSeeMore = openSeeMore,
                                    onRest = home::rest,
                                    onRetry = home::retry,
                                    onNetworkSettings = ::openNetworkSettings,
                                    onOfflineInView = home::watchOffline,
                                    onSavedInView = home::watchSaved,
                                    list = { listStates[it] ?: ListButtonState.Hidden },
                                    onListChange = { animeId, status -> lists[animeId]?.change(status) },
                                    onListSave = { animeId, draft -> lists[animeId]?.save(draft) },
                                    malConnected = malUser != null,
                                    privateMode = settings.privateMode && profile != null,
                                    update = appUpdate?.available?.let { appVersion(it.version.toString(), it.channel.name.lowercase()) },
                                    onOpenUpdate = navigation::updates,
                                    spotlightChoice = settings.spotlight,
                                    rows = settings.homeRows,
                                )
                            },
                            seeMore = { row, openDetails ->
                                // Continue watching comes from this TV's history and your AniList list, the other rows from AniList.
                                if (row == HomeRow.CONTINUE_WATCHING) {
                                    val watching = viewModel { ContinueWatchingViewModel(client, library, app.history, app.yourList) }
                                    val state by watching.state.collectAsStateWithLifecycle()
                                    SeeMoreScreen(
                                        row,
                                        state,
                                        onOpen = openDetails,
                                        onLoadMore = {},
                                        onRetry = watching::retry,
                                        onRest = watching::rest,
                                    )
                                } else {
                                    val seeMore = viewModel { SeeMoreViewModel(client, library, row, season(), year()) }
                                    val state by seeMore.state.collectAsStateWithLifecycle()
                                    SeeMoreScreen(
                                        row,
                                        state,
                                        onOpen = openDetails,
                                        onLoadMore = seeMore::loadMore,
                                        onRetry = seeMore::retry,
                                        onRest = seeMore::rest,
                                    )
                                }
                            },
                            details = { animeId, openDetails, openRecommendations, openSources, openPlayer ->
                                // Private mode changes what Details may send, so turning it on or off reads the show again.
                                val details =
                                    viewModel(key = "details-$animeId-${settings.privateMode}") {
                                        DetailsViewModel(
                                            client,
                                            library,
                                            aniZip,
                                            raters,
                                            animeId,
                                            today(),
                                            settings.showUpcomingEpisodes,
                                            progress = app.history.shows.map { it[animeId] },
                                            listed = { app.yourList.shows().firstOrNull { it.animeId == animeId } },
                                            sides = app.pickUpSides,
                                            marks = app.sync,
                                            zoneOffsetSeconds = TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 1000,
                                            warmSources = app.sourceWarmUp::warm,
                                            asksWhereToPickUp = !settings.privateMode,
                                            lastServer = app.history.lastServers.map { it[animeId] },
                                            installed = app.sources.installed,
                                            chiaki = app.chiaki::watchOrder,
                                            malCover = mal::cover,
                                            sendsWatching = { userId -> app.settingsStore.sendsWatching(userId, animeId) },
                                        )
                                    }
                                val state by details.state.collectAsStateWithLifecycle()
                                val list = listButton(animeId, profile?.id, settings.privateMode)
                                val listState by list.state.collectAsStateWithLifecycle()
                                // The episode plays on the show's last server, or its servers open (#499).
                                val play = { next: NextPlay? ->
                                    when (next) {
                                        is NextPlay.Play -> {
                                            openPlayer(next.request)
                                        }

                                        is NextPlay.Choose -> {
                                            episodeFromPlayer = next.episode
                                        }

                                        null -> {}
                                    }
                                }
                                DetailsScreen(
                                    state,
                                    onRetry = details::retry,
                                    onFailedInView = details::watchFailed,
                                    hideSpoilers = settings.hideSpoilers,
                                    onOpen = openDetails,
                                    onRecommendations = { openRecommendations(animeId) },
                                    onWatchOrderShown = details::showWatchOrder,
                                    onRecommendationsShown = details::showRecommendations,
                                    streams = { episode, back, focus ->
                                        val show = (state as? DetailsState.Loaded)?.details ?: return@DetailsScreen
                                        // Asks the sources installed when the episode is picked, with the setting then.
                                        val servers =
                                            viewModel(key = "servers-$animeId-$episode") {
                                                ServersViewModel(
                                                    app.serverFinder,
                                                    app.sources.installed,
                                                    show,
                                                    episode,
                                                    settings.subOrDub,
                                                    siteChecking = app.sourceHost.siteChecking,
                                                    // An episode still to air by AniList's schedule asks no source (#721).
                                                    airing = (state as? DetailsState.Loaded)?.airing(episode),
                                                )
                                            }
                                        // The model outlives the page, so coming back checks whether the episode has aired.
                                        LaunchedEffect(servers) { servers.opened() }
                                        val serversState by servers.state.collectAsStateWithLifecycle()
                                        val episodeTitle =
                                            (state as? DetailsState.Loaded)
                                                ?.episodes
                                                ?.episodes
                                                ?.firstOrNull { it.number == episode }
                                                ?.title
                                        StreamsPanel(
                                            serversState,
                                            episode,
                                            show.card.displayTitle(),
                                            onPick = { source, server ->
                                                openPlayer(
                                                    serversState
                                                        .playRequest(
                                                            source,
                                                            server,
                                                            show,
                                                            episode,
                                                            episodeTitle,
                                                            (state as? DetailsState.Loaded)?.backdrop,
                                                            (state as? DetailsState.Loaded)?.logo ?: Logo.None,
                                                        ).copy(
                                                            episodes = (state as? DetailsState.Loaded)?.episodes,
                                                            progress = (state as? DetailsState.Loaded)?.place,
                                                        ),
                                                )
                                            },
                                            onEdition = servers::showEdition,
                                            onRetry = servers::retry,
                                            actions =
                                                StreamsActions(
                                                    onRetry = servers::retry,
                                                    onBack = back,
                                                    onAddFromPhone = {
                                                        addBy = AddBy.PHONE
                                                        openSources()
                                                    },
                                                    onTypeLink = {
                                                        addBy = AddBy.LINK
                                                        openSources()
                                                    },
                                                    // The answers outlive the page, so reopening it gives a failed source another chance.
                                                    onOpen = servers::retry,
                                                ),
                                            focus = focus,
                                            film = show.card.format == "MOVIE",
                                            played = played?.takeIf { it.first == animeId && it.second == episode }?.third,
                                            failed = failedServers[animeId to episode].orEmpty(),
                                        )
                                    },
                                    onPlay = { play(details.play()) },
                                    onPlayEpisode = { play(details.play(it)) },
                                    openStreams = episodeFromPlayer,
                                    closeStreams = showFromPlayer,
                                    onStreamsOpened = {
                                        episodeFromPlayer = null
                                        showFromPlayer = false
                                    },
                                    onKeepAniList = details::keepAniList,
                                    onKeepThisTv = details::keepThisTv,
                                    list = listState,
                                    onListChange = list::change,
                                    onListSave = list::save,
                                    malConnected = malUser != null,
                                    onReset = details::resetProgress,
                                    onMark = { episode, watched ->
                                        if (watched) details.markWatched(episode) else details.markUnwatched(episode)
                                    },
                                )
                            },
                            recommendations = { animeId, openDetails ->
                                val recommendations = viewModel { SeeMoreViewModel.recommendations(client, library, animeId) }
                                val state by recommendations.state.collectAsStateWithLifecycle()
                                SeeMoreScreen(
                                    title = stringResource(R.string.details_recommendations),
                                    state = state,
                                    onOpen = openDetails,
                                    onLoadMore = recommendations::loadMore,
                                    onRetry = recommendations::retry,
                                    onRest = recommendations::rest,
                                    eyebrow = state.show?.displayTitle(),
                                )
                            },
                            search = { openDetails, openGenre ->
                                val search = viewModel { SearchViewModel(client, KitsuClient(), app.recentSearches, library::art) }
                                val state by search.state.collectAsStateWithLifecycle()
                                val nothingTyped = state.query.isEmpty()
                                LaunchedEffect(nothingTyped) { if (nothingTyped) search.showStart() }
                                SearchScreen(
                                    state,
                                    onText = search::edit,
                                    onSearch = search::searchNow,
                                    onType = search::type,
                                    onDelete = search::delete,
                                    onClear = search::clear,
                                    onRetry = search::retry,
                                    onOpen = {
                                        search.openedResult()
                                        openDetails(it)
                                    },
                                    onGenre = openGenre,
                                    onFilter = search::filter,
                                    onRecent = search::searchAgain,
                                )
                            },
                            genre = { genre, order, openDetails ->
                                val shows = viewModel { SeeMoreViewModel.genre(client, library, genre, order) }
                                val state by shows.state.collectAsStateWithLifecycle()
                                GenreScreen(
                                    genre,
                                    state,
                                    years = genreYears(year(), settings.showUnairedAnime),
                                    onOpen = openDetails,
                                    onLoadMore = shows::loadMore,
                                    onRetry = shows::retry,
                                    onFilter = shows::filter,
                                    onRest = shows::rest,
                                )
                            },
                            discover = { openDetails, openSeeMore ->
                                val discover = viewModel { DiscoverViewModel(client, library, season(), year()) }
                                val state by discover.state.collectAsStateWithLifecycle()
                                DiscoverScreen(
                                    state,
                                    onOpen = openDetails,
                                    onSeeMore = openSeeMore,
                                    onRetry = discover::retry,
                                    onNetworkSettings = ::openNetworkSettings,
                                    onOfflineInView = discover::watchOffline,
                                    onRest = discover::rest,
                                )
                            },
                            schedule = { openDetails ->
                                val schedule =
                                    viewModel {
                                        ScheduleViewModel(
                                            app.schedule,
                                            KeystoreAccountStore(applicationContext),
                                            PrefsScheduleFilterStore(applicationContext),
                                            app.settingsStore.settings,
                                            DeviceScheduleZone(),
                                        )
                                    }
                                val state by schedule.state.collectAsStateWithLifecycle()
                                var cantOpen by remember { mutableStateOf<ScheduleEvent.CantOpen?>(null) }
                                LaunchedEffect(schedule) {
                                    schedule.events.collect { event ->
                                        when (event) {
                                            is ScheduleEvent.OpenDetails -> openDetails(event.aniListId)
                                            is ScheduleEvent.CantOpen -> cantOpen = event
                                        }
                                    }
                                }
                                ScheduleScreen(
                                    state,
                                    actions =
                                        ScheduleActions(
                                            onSelectDay = schedule::selectDay,
                                            onFilter = schedule::showFilter,
                                            onOpen = schedule::open,
                                            onRetry = schedule::retry,
                                            onCantOpenShown = { cantOpen = null },
                                        ),
                                    cantOpen = cantOpen,
                                )
                            },
                            section = { section, openSignIn ->
                                if (section ==
                                    Section.SETTINGS
                                ) {
                                    SettingsSection(
                                        SettingsCategory.BROWSING,
                                        openSignIn,
                                        navigation::pairPhone,
                                        accountSettings,
                                        sourceUpdates,
                                        appUpdates,
                                        discordAccount,
                                        setup::runAgain,
                                        runSetupFocus,
                                    )
                                } else {
                                    SectionPlaceholder(section)
                                }
                            },
                            sources = { openSignIn ->
                                SettingsSection(
                                    SettingsCategory.SOURCES,
                                    openSignIn,
                                    navigation::pairPhone,
                                    accountSettings,
                                    sourceUpdates,
                                    appUpdates,
                                    discordAccount,
                                    setup::runAgain,
                                    runSetupFocus,
                                )
                            },
                            updates = { openSignIn ->
                                SettingsSection(
                                    SettingsCategory.ABOUT,
                                    openSignIn,
                                    navigation::pairPhone,
                                    accountSettings,
                                    sourceUpdates,
                                    appUpdates,
                                    discordAccount,
                                    setup::runAgain,
                                    runSetupFocus,
                                )
                            },
                            library = { openDetails, browse, openSignIn ->
                                val lists =
                                    viewModel {
                                        LibraryViewModel(
                                            account = { KeystoreAccountStore(applicationContext).readAccount() },
                                            client = AniListAccountClient(),
                                            choices = app.settingsStore,
                                            changes = app.sync.changes,
                                        )
                                    }
                                val listsState by lists.state.collectAsStateWithLifecycle()
                                // Opened as the app starts, before the account is read, this can be for nobody.
                                if (profile == null && accountRead) ProfileSignedOutScreen(onSignIn = openSignIn)
                                profile?.let { signedIn ->
                                    LibraryScreen(
                                        listsState,
                                        signedIn,
                                        LibraryActions(
                                            onPick = lists::pick,
                                            onFilter = lists::filter,
                                            onSort = lists::sort,
                                            onOpen = openDetails,
                                            onRetry = lists::retry,
                                            onBrowse = browse,
                                            onSignIn = openSignIn,
                                            canEdit = !settings.privateMode,
                                            malConnected = malUser != null,
                                            onSave = { draft -> draft.save(app.sync, signedIn.id) },
                                            onRemove = { show -> app.sync.remove(show.id, signedIn.id) },
                                        ),
                                    )
                                }
                            },
                            signedIn = { profile != null },
                            startOn = settings.openOn.section(),
                            profile = profile,
                            signedOutProfile = { openSignIn -> ProfileSignedOutScreen(onSignIn = openSignIn) },
                            signIn = { purpose, leave, goHome ->
                                val signIn = viewModel { newSignIn() }
                                val state by signIn.state.collectAsStateWithLifecycle()
                                LaunchedEffect(state is TvSignInState.SignedIn) { if (state is TvSignInState.SignedIn) account.refresh() }
                                // No pairing in the background: a phone can't finish signing in while nobody's watching.
                                LifecycleEventEffect(Lifecycle.Event.ON_STOP) { signIn.cancel() }
                                // Leaving clears the ViewModel, which closes the listener and any phone without signing in.
                                SignInScreen(
                                    state,
                                    onNewCode = signIn::newCode,
                                    onLeave = leave,
                                    onHome = goHome,
                                    onNetwork = ::openNetworkSettings,
                                    purpose = purpose,
                                )
                            },
                            player = { request, back, playNext ->
                                val player =
                                    viewModel {
                                        PlayerViewModel(
                                            app.streamFinder,
                                            request,
                                            history = app.history,
                                            updates = app.sync,
                                            servers = app.serverFinder,
                                            run = app.watchingRun,
                                            lastServers = app.history,
                                            skipTimes = app.skipTimes,
                                            // Read as each part, Up next or server comes, so a change applies straight away.
                                            settings = { app.settings.value ?: NeoSettings() },
                                        )
                                    }
                                val state by player.state.collectAsStateWithLifecycle()
                                LaunchedEffect(state.failed) {
                                    if (state.failed.isEmpty()) return@LaunchedEffect
                                    val key = request.show.card.id to request.episode
                                    failedServers = failedServers + (key to failedServers[key].orEmpty() + state.failed)
                                }
                                // A server that plays is no longer marked, whichever player marked it.
                                val playing = state.phase is PlayerPhase.Playing
                                LaunchedEffect(playing, state.server) {
                                    val key = request.show.card.id to request.episode
                                    val marked = failedServers[key] ?: return@LaunchedEffect
                                    if (!playing) return@LaunchedEffect
                                    val now = state.server
                                    val left = marked.filterNot { it.source.id == now.source.id && it.server.id == now.server.id }.toSet()
                                    failedServers = failedServers + (key to left)
                                }
                                // A notice from watching waits while the video is full screen, for Up next or the way out.
                                OnScreen(players, fullScreen = state.upNext == null)
                                // On to the next episode, or its servers page when the same server or audio isn't there (ADR 0054).
                                LaunchedEffect(state.going) {
                                    when (val going = state.going) {
                                        is NextPlay.Play -> {
                                            playNext(going.request)
                                        }

                                        is NextPlay.Choose -> {
                                            episodeFromPlayer = going.episode
                                            back()
                                        }

                                        null -> {}
                                    }
                                }
                                // Where to go once "Update AniList as you watch?" is answered (ADR 0053).
                                var leaving by remember { mutableStateOf<(() -> Unit)?>(null) }
                                val leaveThen = { go: () -> Unit -> if (player.leave()) leaving = go else go() }
                                val playback = rememberExoPlayback()
                                DiscordWhilePlaying(app.discordNowPlaying, state, request, playback)
                                val subtitles =
                                    viewModel {
                                        PlayerSubtitlesViewModel(
                                            app.settingsStore.subtitles,
                                            app.settingsStore::updateSubtitles,
                                            request.show.card.id,
                                            request.show.card.displayTitle(),
                                        )
                                    }
                                val looks by subtitles.state.collectAsStateWithLifecycle()
                                val controls = viewModel { ControlsViewModel() }
                                val shown by controls.state.collectAsStateWithLifecycle()
                                val track = playback.subtitles.firstOrNull { it.selected }?.let { it.label ?: "${it.group}:${it.track}" }
                                LaunchedEffect(track, playback.subtitleStyled) { subtitles.onTrack(track, playback.subtitleStyled) }
                                val sample =
                                    Sample(stringResource(R.string.player_look_sample), stringResource(R.string.player_look_sample_label))
                                PlayerScreen(
                                    state,
                                    request,
                                    PlayerActions(
                                        onResume = player::resume,
                                        onStartOver = player::startOver,
                                        onStarted = player::started,
                                        onFailed = player::failed,
                                        onTryNext = player::tryNext,
                                        onTryAgain = player::tryAgain,
                                        // The servers page for the episode playing, which after Next isn't the one Details opened.
                                        onChooseAnother = {
                                            episodeFromPlayer = request.episode
                                            back()
                                        },
                                        onBackToShow = {
                                            leaveThen {
                                                showFromPlayer = true
                                                back()
                                            }
                                        },
                                        onQuality = player::changeQuality,
                                        onAudio = player::changeAudio,
                                        onServer = player::changeServer,
                                        onEpisode = { episode ->
                                            player.movingOn(episode)
                                            leaveThen {
                                                episodeFromPlayer = episode
                                                back()
                                            }
                                        },
                                        // Back to the servers of the episode playing, which after Up next or Next isn't the one
                                        // Details opened, with the server playing focused.
                                        onLeave = {
                                            leaveThen {
                                                episodeFromPlayer = request.episode
                                                played = Triple(request.show.card.id, request.episode, state.server)
                                                back()
                                            }
                                        },
                                        onAnswer = { update ->
                                            if (update == null) player.noAnswer() else player.answer(update)
                                            leaving?.invoke()
                                            leaving = null
                                        },
                                        onNext = player::playNext,
                                        onUpNext = player::reachedUpNext,
                                        onWatchCredits = player::watchCredits,
                                        onAt = player::at,
                                        onSkip = player::skip,
                                    ),
                                    playback,
                                    controls,
                                    video = { subtitlesAbove ->
                                        StreamVideo(
                                            state,
                                            state.server.server.edition,
                                            playback,
                                            player::started,
                                            player::failed,
                                            app.sourceHost.client,
                                            looks.drawing,
                                            onPlayed = player::played,
                                            onEnded = { if (player.ended()) leaveThen(back) },
                                            sample = sample.takeIf { shown.looks },
                                            subtitlesAbove = subtitlesAbove,
                                            online = ::isOnline,
                                        )
                                    },
                                    looks =
                                        Looks(
                                            looks,
                                            LookActions(
                                                subtitles::preview,
                                                subtitles::keep,
                                                subtitles::changeSize,
                                                subtitles::changePosition,
                                                subtitles::useMyLook,
                                            ),
                                            settings.audio,
                                            settings.subtitleLanguage,
                                        ),
                                    notice = notice,
                                    noticeActions = noticeActions,
                                )
                            },
                            homeFocus = homeFocus,
                            beforeSettings = ::keepScreenBeforeSettings,
                            actions = navigation,
                        )
                    }
                    if (setupState?.done == false) {
                        FirstRunSetup(
                            checkNotNull(setupState),
                            setup,
                            boards =
                                SetupBoards(
                                    newSignIn = ::newSignIn,
                                    newFromPhone = { newFromPhone() },
                                    newSources = { SourcesViewModel(app.sources, ShortCodes(), SourceDownloads()) },
                                ),
                            onSignedIn = account::refresh,
                            onNetwork = ::openNetworkSettings,
                            modifier = Modifier.focusRequester(setupFocus),
                        )
                    }
                    if (!players.inPlayer) NoticeOverScreens(notice, noticeActions, noticeKeys)
                    ReportOverError(fromError, navigation)
                    // After a crash or freeze, the first screen offers a report (#546).
                    val closed =
                        viewModel {
                            ClosedUnexpectedlyViewModel(
                                app.unexpectedCloses,
                                app.bugReports.canSend,
                                PairedPhoneHandOffs(app),
                            ) { category, description ->
                                app.bugReports.send(category, description, screenshot = null) { closedRunReportLog(app) }
                            }
                        }
                    val prompt by closed.state.collectAsStateWithLifecycle()
                    // Never over the player, setup or something else asking a question: the phone hears the TV is busy.
                    val busy = players.inPlayer || setupState?.done != true || fromError.open != null || prompt != ClosedPrompt.Hidden
                    OfferedSourcesPanel(offered, busy, newModel = { picked -> newFromPhone(picked) })
                    ClosedUnexpectedlyDialog(
                        prompt,
                        onSend = closed::send,
                        onClose = closed::close,
                        onAddOnPhone = closed::addOnPhone,
                        onPairPhone = {
                            closed.close()
                            navigation.pairPhone()
                        },
                    )
                    // Once it closes, focus goes back into the screen under it, such as to Home's Play.
                    var prompted by remember { mutableStateOf(false) }
                    LaunchedEffect(prompt == ClosedPrompt.Hidden) {
                        if (prompt != ClosedPrompt.Hidden) {
                            prompted = true
                        } else if (prompted) {
                            prompted = false
                            // Setup over the screens takes it back; else Home's own requester skips the rail, and any
                            // other screen is entered as usual.
                            val inSetup = setupState?.done == false && runCatching { setupFocus.requestFocus() }.getOrDefault(false)
                            val home = inSetup || runCatching { homeFocus.requestFocus() }.getOrDefault(false)
                            if (!home) {
                                val _ = runCatching { screens.requestFocus() }
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Settings with the installed sources and their [updates], opened on [start]. Account shows [accountSettings] and
     * opens Sign in with [openSignIn], with Discord from [discordAccount]. Pair a phone opens [openPairPhone]. Updates shows [appUpdates], in builds that
     * check.
     */
    @Composable
    private fun SettingsSection(
        start: SettingsCategory,
        openSignIn: () -> Unit,
        openPairPhone: () -> Unit,
        accountSettings: AccountSettings,
        updates: SourceUpdatesViewModel,
        appUpdates: AppUpdateViewModel?,
        discordAccount: TvDiscordViewModel,
        onRunSetup: () -> Unit,
        runSetup: FocusRequester,
    ) {
        val settingsScreen = viewModel { SettingsViewModel(app.settingsStore) }
        val state by settingsScreen.state.collectAsStateWithLifecycle()
        val sourcesScreen = viewModel { SourcesViewModel(app.sources, ShortCodes(), SourceDownloads()) }
        val sources by sourcesScreen.state.collectAsStateWithLifecycle()
        val checksScreen =
            viewModel {
                SourceChecksViewModel(
                    SourceChecker(
                        app.sources::extension,
                        app.sourceHost.services,
                        sourceThreads,
                        siteChecking = app.sourceHost.siteChecking,
                    ),
                )
            }
        val checks by checksScreen.checks.collectAsStateWithLifecycle()
        // Discord on this TV (ADR 0045), read and checked with Discord each time Settings opens.
        LaunchedEffect(discordAccount) { discordAccount.refresh() }
        // And whether AniList still takes the sign-in.
        LaunchedEffect(Unit) { accountSettings.onTryAgain(Service.ANILIST) }
        val discord by discordAccount.state.collectAsStateWithLifecycle()
        val updatesState by updates.state.collectAsStateWithLifecycle()
        val subtitlesScreen = viewModel { SubtitleSettingsViewModel(app.settingsStore.subtitles, app.settingsStore::updateSubtitles) }
        val subtitles by subtitlesScreen.state.collectAsStateWithLifecycle()
        // Add from my phone (ADR 0042): each time it opens is a new board, kept only while it's open. Closing it, or
        // the app going to the background, ends the connection. Which board is open lives in a ViewModel, not saved
        // state, so a board never opens by itself when the app comes back after the system ended it.
        val fromPhoneHost = viewModel { FromPhoneHost() }
        val fromPhoneBoard =
            fromPhoneHost.run?.let { run ->
                viewModel(viewModelStoreOwner = fromPhoneHost, key = "from-phone-$run") {
                    newFromPhone()
                }
            }
        val fromPhoneState = fromPhoneBoard?.state?.collectAsStateWithLifecycle()?.value
        val boardInUse = fromPhoneState?.hasPhone == true
        DisposableEffect(boardInUse) {
            offered.boardInUse = boardInUse
            onDispose { offered.boardInUse = false }
        }
        // Report a bug (#99), in builds that can send reports. Each visit to Settings starts a new report.
        val reports = app.bugReports
        val reportScreen =
            if (reports.canSend) {
                // The TV can't take a screenshot of the screen before Settings, so the report goes without one.
                val context = beforeSettings ?: CrashContext.snapshot()
                viewModel {
                    ReportBugViewModel(context, preview = reports::preview, phones = PairedPhoneHandOffs(app)) { category, screen ->
                        reports.send(category, "", screenshot = null, context = screen)
                    }
                }
            } else {
                null
            }
        val report = reportScreen?.state?.collectAsStateWithLifecycle()?.value
        // Past reports (#558), the reports sent from this TV.
        val pastScreen =
            if (reports.canSend) {
                viewModel {
                    PastReportsViewModel(
                        app.pastReports,
                        clock = System::currentTimeMillis,
                    )
                }
            } else {
                null
            }
        val past = pastScreen?.state?.collectAsStateWithLifecycle()?.value
        // Paired phones (ADR 0044), the phones that can reach this TV.
        val phonesScreen = viewModel { PairedPhonesViewModel(pairedPhoneStore) }
        val aboutScreen = viewModel { app.newAbout() }
        val aboutState by aboutScreen.state.collectAsStateWithLifecycle()
        val pairedPhones by phonesScreen.state.collectAsStateWithLifecycle()
        val closeFromPhone = {
            fromPhoneBoard?.cancel()
            fromPhoneHost.close()
        }
        // The board's steps lead a paired phone to send without the code, so its sources take the board's place.
        val offeredId = offered.open?.id
        LaunchedEffect(offeredId) { if (offeredId != null && !boardInUse) closeFromPhone() }
        // Sources already installing carry on, and the panel still shows how they went when the app comes back.
        LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
            if ((fromPhoneState as? FromPhoneState.Installing)?.done != false) closeFromPhone()
        }
        state?.let {
            SettingsScreen(
                it,
                onChoose = settingsScreen::choose,
                onTick = settingsScreen::tick,
                sources = sources,
                sourceActions =
                    SourceActions(
                        sourcesScreen::add,
                        sourcesScreen::dismiss,
                        sourcesScreen::remove,
                        sourcesScreen::toggle,
                        sourcesScreen::addTicked,
                        checksScreen::check,
                        { checksScreen.checkAll(sources.installed.orEmpty()) },
                        checksScreen::stop,
                        onFromPhone = { fromPhoneHost.run = System.currentTimeMillis() },
                        onCheckUpdates = updates::check,
                        onUpdate = updates::update,
                        onUpdateAll = updates::updateAll,
                        adding = addBy,
                        onAdding = { addBy = null },
                    ),
                start = start,
                checks = checks,
                updates = updatesState,
                subtitles = subtitles ?: SubtitleSettings(),
                subtitleActions =
                    SubtitleActions(
                        subtitlesScreen::step,
                        subtitlesScreen::use,
                        subtitlesScreen::addLook,
                        subtitlesScreen::edit,
                        subtitlesScreen::reset,
                        subtitlesScreen::delete,
                        subtitlesScreen::clearShow,
                        subtitlesScreen::resetAll,
                    ),
                account = accountSettings.copy(onSignIn = openSignIn, discord = discord, onDisconnectDiscord = discordAccount::disconnect),
                report =
                    ReportBug(
                        report,
                        onPick = { reportScreen?.pick(it) },
                        onSend = { reportScreen?.send() },
                        onDone = { reportScreen?.done() },
                        onAddOnPhone = { reportScreen?.addOnPhone() },
                        onPairPhone = openPairPhone,
                        past = past,
                        pastActions =
                            PastActions(
                                onOpen = { pastScreen?.open() },
                                onClose = { pastScreen?.close() },
                                onDelete = { pastScreen?.delete(it) },
                                onUndo = { pastScreen?.undo() },
                                onAskClear = { pastScreen?.askToClear() },
                                onClear = { pastScreen?.clear() },
                                onKeep = { pastScreen?.keep() },
                            ),
                    ),
                phones =
                    PairedPhones(
                        pairedPhones,
                        onShow = phonesScreen::refresh,
                        onAskRemove = phonesScreen::askToRemove,
                        onKeep = phonesScreen::keep,
                        onRemove = phonesScreen::remove,
                        onPairPhone = openPairPhone,
                    ),
                fromPhone =
                    FromPhone(
                        fromPhoneState,
                        onNewCode = { fromPhoneBoard?.newCode() },
                        onMatch = { shown -> fromPhoneBoard?.confirmCodes(shown) },
                        onNoMatch = { fromPhoneBoard?.codesDontMatch() },
                        onInstall = { fromPhoneBoard?.install() },
                        onClose = closeFromPhone,
                    ),
                appUpdates =
                    AppUpdates(
                        appUpdates?.state?.collectAsStateWithLifecycle()?.value,
                        onCheck = { appUpdates?.checkNow() },
                        onInstall = { release -> appUpdates?.install(release) },
                        onCancel = { appUpdates?.cancel() },
                        onOpenPermission = { appUpdates?.openPermission() },
                        onFollow = { channel -> appUpdates?.followChannel(channel) },
                    ),
                about = AboutSettings(aboutState, aboutScreen::openWhatsNew, aboutScreen::closeWhatsNew),
                onRunSetup = onRunSetup,
                runSetup = runSetup,
            )
        }
    }

    /**
     * Report a bug over the error screen [host] has open, if any. Closing it puts focus back on Report this. Pair a phone
     * closes it and opens Pair a phone through [navigation].
     */
    @Composable
    private fun ReportOverError(
        host: ReportFromErrorHost,
        navigation: NavigationActions,
    ) {
        var returnTo by remember { mutableStateOf<FocusRequester?>(null) }
        LaunchedEffect(returnTo) {
            returnTo?.let { val _ = runCatching { it.requestFocus() } }
            returnTo = null
        }
        val open = host.open ?: return
        val reports = app.bugReports
        val report =
            viewModel(viewModelStoreOwner = host, key = "report-from-error-${open.id}") {
                ReportBugViewModel(
                    open.context,
                    preview = reports::preview,
                    picked = open.category,
                    phones = PairedPhoneHandOffs(app),
                ) { category, context ->
                    val jpeg = open.shot?.let { withContext(Dispatchers.Default) { reportJpeg(it) } }
                    reports.send(category, "", screenshot = jpeg, context = context)
                }
            }
        val state by report.state.collectAsStateWithLifecycle()
        val image = remember(open) { open.shot?.asImageBitmap() }
        ReportFromError(
            ReportBug(
                state,
                onPick = report::pick,
                onSend = report::send,
                onAddOnPhone = report::addOnPhone,
                onPairPhone = {
                    host.close()
                    navigation.pairPhone()
                },
            ),
            screenshot = image,
            onClose = {
                host.close()
                returnTo = open.back
            },
        )
    }

    /** True while the TV has a network that reaches the internet, so AniList calls without one fail at once. */
    private fun isOnline(): Boolean {
        val connectivity = getSystemService(ConnectivityManager::class.java)
        return connectivity
            .getNetworkCapabilities(
                connectivity.activeNetwork,
            )?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ==
            true
    }

    /** The TV's network settings, or its main settings where there's no network screen to open. */
    private fun openNetworkSettings() {
        try {
            startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    override fun onStart() {
        super.onStart()
        // Still open after a long time away, the app starts over too, in a new screen with nothing kept.
        if (absence.startedAgain()) {
            startActivity(Intent.makeRestartActivityTask(componentName))
            finish()
            return
        }
        reachability.start()
        // Changes waiting for AniList or MyAnimeList go as soon as the app is in front or a network comes back (#785).
        app.sync.flush()
        try {
            getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(networkBack)
        } catch (_: RuntimeException) {
            // Without it, changes still go on the next start, and each time the service answers.
        }
    }

    private val networkBack =
        object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                app.sync.flush()
            }
        }

    override fun onStop() {
        super.onStop()
        try {
            getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(networkBack)
        } catch (_: RuntimeException) {
            // It never registered.
        }
        reachability.stop()
        absence.stopped()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        absence.save(outState)
    }

    // This season, for the This season row and its page.

    /**
     * [animeId]'s list button, read again for whoever [userId] is signed in now (ADR 0051), and when [privateMode] turns
     * on or off, which hides it (ADR 0053).
     */
    @Composable
    private fun listButton(
        animeId: Int,
        userId: Int?,
        privateMode: Boolean,
    ): ListButtonViewModel = viewModel(key = "list-$animeId-$userId-$privateMode") { ListButtonViewModel(animeId, app.sync) }

    /** Sign in with a phone (#116), for Sign in and setup's Your list. */
    private fun newSignIn() =
        TvSignInViewModel(
            open = { code -> openTvPairing(applicationContext, code) },
            viewer = AniListAccountClient()::viewer,
            store = KeystoreAccountStore(applicationContext),
            tv = { thisTv(applicationContext) },
            phones = PrefsPairedPhoneStore(applicationContext),
        )

    /** Add from my phone (ADR 0042), for Sources and setup's Add a source, or the picks that [arrived] without it (#773). */
    private fun newFromPhone(arrived: PickedSources? = null) =
        SourcesFromPhoneViewModel(
            open = { code -> openTvSourcesPairing(applicationContext, code) },
            store = app.sources,
            downloads = SourceDownloads(),
            api = ExtensionApi.MIN_VERSION..ExtensionApi.VERSION,
            arrived = arrived,
        )

    private fun season() = AnimeSeason.forMonth(Calendar.getInstance().get(Calendar.MONTH) + 1)

    private fun year() = Calendar.getInstance().get(Calendar.YEAR)

    // Today on this TV, to tell the episodes out from those still to air.
    private fun today() =
        Calendar.getInstance().let { AirDate(it.get(Calendar.YEAR), it.get(Calendar.MONTH) + 1, it.get(Calendar.DAY_OF_MONTH)) }
}

/** Report this pressed on an error with [category], [shot] the screen then and [context] what the app knew there. */
private class FromError(
    val category: ReportCategory,
    val shot: Bitmap?,
    val context: Map<String, String>,
    val back: FocusRequester,
) {
    val id = System.nanoTime()
}

/** The Report a bug open over an error screen, if any, and where its ViewModel lives until it closes. */
private class ReportFromErrorHost :
    androidx.lifecycle.ViewModel(),
    androidx.lifecycle.ViewModelStoreOwner {
    override val viewModelStore = androidx.lifecycle.ViewModelStore()

    var open by mutableStateOf<FromError?>(null)
        private set

    fun show(error: FromError) {
        close()
        open = error
    }

    fun close() {
        open = null
        viewModelStore.clear()
    }

    override fun onCleared() = viewModelStore.clear()
}

/**
 * Which Add from my phone board is open, if any, and where its ViewModel lives. Kept through a rotation, but not when the
 * system ends the app. Closing clears the board's ViewModel, so closed boards don't pile up.
 */
private class FromPhoneHost :
    androidx.lifecycle.ViewModel(),
    androidx.lifecycle.ViewModelStoreOwner {
    override val viewModelStore = androidx.lifecycle.ViewModelStore()

    var run by mutableStateOf<Long?>(null)

    fun close() {
        run = null
        viewModelStore.clear()
    }

    override fun onCleared() = viewModelStore.clear()
}

private fun StartScreen.section() =
    when (this) {
        StartScreen.HOME -> Section.HOME
        StartScreen.DISCOVER -> Section.DISCOVER
        StartScreen.SCHEDULE -> Section.SCHEDULE
        StartScreen.YOUR_LIST -> Section.PROFILE
    }
