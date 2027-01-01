package ani.saikou.neo.tv

import android.app.Application
import android.os.Build
import ani.saikou.neo.shared.about.AboutBuild
import ani.saikou.neo.shared.about.AboutViewModel
import ani.saikou.neo.shared.about.deviceName
import ani.saikou.neo.shared.account.AniListAccountClient
import ani.saikou.neo.shared.account.AniListSync
import ani.saikou.neo.shared.account.AniListToken
import ani.saikou.neo.shared.account.KeystoreAccountStore
import ani.saikou.neo.shared.account.KeystoreMalAccountStore
import ani.saikou.neo.shared.account.ListDate
import ani.saikou.neo.shared.account.ListNotice
import ani.saikou.neo.shared.account.ListNotices
import ani.saikou.neo.shared.account.MalAccountClient
import ani.saikou.neo.shared.account.MalIdStore
import ani.saikou.neo.shared.account.MalMirror
import ani.saikou.neo.shared.account.MalQueueStore
import ani.saikou.neo.shared.account.MalTvAccess
import ani.saikou.neo.shared.account.MyAnimeListClient
import ani.saikou.neo.shared.account.RequestBudget
import ani.saikou.neo.shared.account.ServiceHealth
import ani.saikou.neo.shared.account.SyncQueueStore
import ani.saikou.neo.shared.account.accountChanges
import ani.saikou.neo.shared.catalogue.AniListClient
import ani.saikou.neo.shared.catalogue.AnimeScheduleClient
import ani.saikou.neo.shared.catalogue.BackupCatalogue
import ani.saikou.neo.shared.catalogue.ChiakiClient
import ani.saikou.neo.shared.catalogue.ChiakiShelfStore
import ani.saikou.neo.shared.catalogue.FileSavedResponses
import ani.saikou.neo.shared.catalogue.PrefsShowMatchStore
import ani.saikou.neo.shared.catalogue.ShowMatcher
import ani.saikou.neo.shared.crash.CrashReporter
import ani.saikou.neo.shared.crash.CrashReports
import ani.saikou.neo.shared.crash.NoCrashReporter
import ani.saikou.neo.shared.crash.deviceFacts
import ani.saikou.neo.shared.crash.networkTypes
import ani.saikou.neo.shared.discord.status.DiscordNowPlaying
import ani.saikou.neo.shared.discord.status.DiscordStatusText
import ani.saikou.neo.shared.home.AniListYourList
import ani.saikou.neo.shared.home.SyncedSides
import ani.saikou.neo.shared.home.WatchHistoryStore
import ani.saikou.neo.shared.log.AppLog
import ani.saikou.neo.shared.log.LogSession
import ani.saikou.neo.shared.log.installAppLog
import ani.saikou.neo.shared.pairing.tvDiscordStatus
import ani.saikou.neo.shared.playback.AniSkipClient
import ani.saikou.neo.shared.playback.WatchingRun
import ani.saikou.neo.shared.report.BugReportSender
import ani.saikou.neo.shared.report.BugReports
import ani.saikou.neo.shared.report.ClosedRunLog
import ani.saikou.neo.shared.report.NoBugReportSender
import ani.saikou.neo.shared.report.PastReportsStore
import ani.saikou.neo.shared.report.ReportAccount
import ani.saikou.neo.shared.report.ReportsOwner
import ani.saikou.neo.shared.report.UnexpectedCloses
import ani.saikou.neo.shared.report.forgetUnexpectedClose
import ani.saikou.neo.shared.report.startRunTracking
import ani.saikou.neo.shared.schedule.AnimeScheduleSource
import ani.saikou.neo.shared.search.RecentSearchesStore
import ani.saikou.neo.shared.settings.Settings
import ani.saikou.neo.shared.settings.SettingsStore
import ani.saikou.neo.shared.settings.SettingsStoreOwner
import ani.saikou.neo.shared.sources.SourceHost
import ani.saikou.neo.shared.sources.SourceWarmUp
import ani.saikou.neo.shared.update.AppReleases
import ani.saikou.neo.shared.update.AppUpdateViewModel
import ani.saikou.neo.shared.update.AppUpdatesOwner
import ani.saikou.neo.shared.update.ReleaseChannel
import ani.saikou.neo.shared.update.ReleaseVersion
import ani.saikou.neo.shared.update.SessionInstaller
import ani.saikou.neo.shared.update.UpdateDownload
import ani.saikou.neo.tv.sources.ApkSourceStore
import ani.saikou.neo.tv.sources.ExtensionServerFinder
import ani.saikou.neo.tv.sources.ExtensionStreamFinder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import java.io.File
import java.util.Calendar

/**
 * Holds what lives as long as the app: the settings, recent searches, sources and last servers, each of which only one
 * store may have open, as can the watch history. Schedule's week is kept here too, so it outlasts the screen.
 */
open class NeoApp :
    Application(),
    SettingsStoreOwner,
    ReportsOwner,
    AppUpdatesOwner {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Where crash reports go, set once the app is created. */
    lateinit var crashReporter: CrashReporter
        private set

    /** The app module gives builds with Firebase a real reporter. */
    protected open fun crashReporter(): CrashReporter = NoCrashReporter

    /** The app module gives builds with Firebase somewhere to send bug reports. */
    protected open fun bugReportSender(): BugReportSender = NoBugReportSender

    /** The build's channel, which the app module knows. */
    protected open val channel: String = "unknown"

    /** The day of the commit this build was made from, as an ISO 8601 date, or null when the build didn't know. */
    protected open val builtOn: String? = null

    /** The app's release list, which What's new reads in every build, even one that doesn't check for updates. */
    protected open val releasesUrl: String = ""

    /** Settings > About, for this build on this device (#724). */
    fun newAbout(): AboutViewModel {
        val version = packageManager.getPackageInfo(packageName, 0).versionName ?: "unknown"
        val build = AboutBuild(version, channel, builtOn, deviceName(Build.MANUFACTURER, Build.MODEL), Build.VERSION.RELEASE)
        return AboutViewModel(build, AppReleases(releasesUrl))
    }

    /** Where in-app updates look for releases (#78), which the app module knows. Null in builds that don't check. */
    protected open val updatesUrl: String? = null

    /** The stable app's ID, which a preview build installs beside itself from Other versions (#638). */
    protected open val stableAppId: String? = null

    /** Whether the TV screens open on this device, which the app module decides. Called off the main thread. */
    protected open fun opensTvScreens(): Boolean = true

    // What goes with a crash report. Not lazy: it starts with the app, on the phone too.
    private lateinit var crashReports: CrashReports

    override fun onCreate() {
        super.onCreate()
        crashReporter = crashReporter()
        // Before the log starts, so its first line is in the trail too.
        crashReports =
            CrashReports(crashReporter, scope).apply {
                start(
                    facts = { deviceFacts(this@NeoApp, channel, opensTvScreens()) },
                    settings = settingsStore.settings,
                    account = accountChanges.map { KeystoreAccountStore(this@NeoApp).readAccount() },
                    network = networkTypes(this@NeoApp),
                )
            }
        installAppLog(this, packageManager.getPackageInfo(packageName, 0).versionName ?: "unknown")
        findUnexpectedClose()
    }

    /** Set at start when a run crashed or froze and hasn't been asked about, for the first screen to offer a report (#546). */
    override val unexpectedCloses = UnexpectedCloses { forgetUnexpectedClose(this) }

    /**
     * Gives this run an ID, which its crash reports carry as the `run` key and a report about it names, and finds out
     * whether a run closed unexpectedly. Before any screen starts, so a crash on the first screen is noticed. The closed
     * run's log is kept for the report, as a start in the background could come first and move it along.
     */
    private fun findUnexpectedClose() {
        val start = startRunTracking(this)
        val _ = runCatching { crashReporter.setKey(RUN_KEY, start.run) }
        AppLog.i(TAG, "Run ${start.run}")
        start.closed?.let {
            if (start.isNew) {
                AppLog.i(TAG, "The last run closed unexpectedly: ${it.kind.name.lowercase()}")
                scope.launch { ClosedRunLog(this@NeoApp).keep(AppLog.read(LogSession.Previous)) }
            } else {
                AppLog.i(TAG, "Run ${it.run} closed unexpectedly and hasn't been asked about")
            }
            unexpectedCloses.found(it)
        }
    }

    /** Sends the bug reports the user asks to send, with the same details and cleaned log a crash report has. */
    override val bugReports by lazy {
        BugReports(
            sender = bugReportSender(),
            scrubber = crashReports.scrubber,
            device = {
                deviceFacts(this, channel, opensTvScreens()) +
                    mapOf(
                        "version" to (packageManager.getPackageInfo(packageName, 0).versionName ?: "unknown"),
                        "model" to Build.MODEL,
                        "manufacturer" to Build.MANUFACTURER,
                        "android" to "${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT})",
                    )
            },
            account = { KeystoreAccountStore(this).readAccount()?.profile?.let { ReportAccount(it.id.toString(), it.name) } },
            past = pastReports,
        )
    }

    /** The bug reports sent from this device, for Past reports. */
    val pastReports by lazy {
        PastReportsStore.at(File(filesDir, "past_reports.preferences_pb").absolutePath, scope, clock = System::currentTimeMillis)
    }

    override val settingsStore by lazy { SettingsStore.at(File(filesDir, "settings.preferences_pb").absolutePath, scope) }

    /** The settings now, or null until they've been read. */
    val settings: StateFlow<Settings?> by lazy { settingsStore.settings.stateIn(scope, SharingStarted.Eagerly, null) }

    // The version and channel updates are checked for, or null when this build doesn't check (#78).
    private val updateTarget by lazy {
        val version = ReleaseVersion.parse(packageManager.getPackageInfo(packageName, 0).versionName.orEmpty())
        val channel = ReleaseChannel.fromFlavor(channel)
        if (updatesUrl != null && version != null && channel != null) version to channel else null
    }

    /** Whether this build checks for updates of itself (#78). */
    override val checksForUpdates: Boolean get() = updateTarget != null

    /** In-app updates (#78), for a build that [checksForUpdates]. The APK waits in the cache until Android has it. */
    override fun newAppUpdates(): AppUpdateViewModel {
        val url = checkNotNull(updatesUrl)
        val (version, channel) = checkNotNull(updateTarget)
        // Only a test build pointed at a list on this computer reads plain http.
        val download = UpdateDownload(allowHttp = url.startsWith("http://"))
        val file = File(cacheDir, "update.apk").toOkioPath()
        return AppUpdateViewModel(
            AppReleases(url),
            download,
            SessionInstaller(this, stableAppId),
            version,
            channel,
            settingsStore,
            file,
            FileSystem.SYSTEM,
        )
    }

    val recentSearches by lazy { RecentSearchesStore.at(File(filesDir, "recent_searches.preferences_pb").absolutePath, scope) }

    /** Chiaki's watch orders, kept on disk for a week so a series is asked for once (ADR 0088). */
    val chiaki by lazy {
        ChiakiClient(ChiakiShelfStore.at(File(filesDir, "chiaki.preferences_pb").absolutePath, scope, clock = System::currentTimeMillis))
    }

    /** The shared HTTP client, Cloudflare clearance and WebView extraction every source and the player use. */
    val sourceHost by lazy { SourceHost(this) }

    /**
     * The sources added on this TV, read from its files at start. Their names and IDs are kept out of crash reports;
     * the store's lines are held back until the first list is read.
     */
    val sources by lazy {
        ApkSourceStore(this, scope, sourceHost.services).also { store ->
            scope.launch {
                store.installed.filterNotNull().collect { list ->
                    crashReports.addSourceTerms(list.flatMapTo(mutableSetOf()) { listOf(it.id, it.name) })
                }
            }
        }
    }

    /** Gets the sources' sites, and any browser check they have, ready before an episode is played. */
    val sourceWarmUp by lazy { SourceWarmUp(sources.installed, sources::extension, sourceHost.services, scope) }

    /** Asks the installed sources for an episode's servers. */
    val serverFinder by lazy { ExtensionServerFinder(sources::extension) }

    /** Asks the installed sources for a server's stream. */
    val streamFinder by lazy { ExtensionStreamFinder(sources::extension) }

    /** How far this TV got in each show. */
    val history by lazy { WatchHistoryStore.at(File(filesDir, "watch_history.preferences_pb").absolutePath, scope) }

    /** Opening and ending times for the player (#76). */
    val skipTimes by lazy { AniSkipClient() }

    /** What's playing, as the Discord status of a TV connected to Discord (#436). Nothing goes out without one. */
    val discordNowPlaying by lazy {
        val discord = tvDiscordStatus(this)
        DiscordNowPlaying(
            show = discord::show,
            clear = discord::clear,
            settings = discord::settings,
            text =
                DiscordStatusText(
                    appName = getString(R.string.app_name),
                    logoImage = getString(R.string.discord_logo),
                    watchingAnime = getString(R.string.discord_status_watching_anime),
                    episode = { number, total ->
                        if (total == null) {
                            getString(R.string.discord_status_episode, number)
                        } else {
                            getString(R.string.discord_status_episode_of, number, total)
                        }
                    },
                    viewOnAniList = getString(R.string.discord_status_view_on_anilist),
                    watchOnSaikouNeo = getString(R.string.discord_status_watch_on_saikou_neo),
                    episodeTitled = { episode, title -> getString(R.string.discord_status_episode_titled, episode, title) },
                ),
            nowMillis = System::currentTimeMillis,
        )
    }

    /** How many episodes Up next has played on with no button pressed, which decides when it asks (ADR 0055). */
    val watchingRun by lazy { WatchingRun { settingsStore.settings.first().stillWatching } }

    /** Whether AniList and MyAnimeList can be reached, which decides how list changes are kept and sent (ADR 0090). */
    val serviceHealth by lazy { ServiceHealth { System.currentTimeMillis() } }

    // AniList allows 30 requests a minute while it's under strain (ADR 0090). The catalogue and changes share this.
    val aniListBudget by lazy { RequestBudget(limit = ANILIST_REQUESTS_A_MINUTE) }

    // MyAnimeList says nothing about its limit, so changes go out slowly.
    private val malBudget by lazy { RequestBudget(limit = MAL_REQUESTS_A_MINUTE) }

    /** Moves the signed-in user's AniList progress as episodes are watched, and sends what's waiting (ADR 0047). */
    val sync by lazy {
        AniListSync(
            scope,
            account = { KeystoreAccountStore(this).readAccount() },
            client = AniListAccountClient(serviceHealth, aniListBudget),
            health = serviceHealth,
            budget = aniListBudget,
            queue = SyncQueueStore.at(File(filesDir, "anilist_queue.preferences_pb").absolutePath, scope),
            today = ::today,
            // Update AniList and private mode gate it (ADR 0053).
            settings = { settingsStore.settings.first() },
            answers = settingsStore,
            // Every change drops the list Home and Details keep, so they follow it.
            yourList = yourList,
            mirror = malMirror,
        )
    }

    /** Copies each list change to MyAnimeList, once one is connected (ADR 0082). */
    val malMirror by lazy {
        MalMirror(
            scope,
            // A paired phone sends the account; the TV refreshes it with the same client ID.
            access =
                MalTvAccess(
                    KeystoreMalAccountStore(this),
                    // Only while the AniList user it was sent for is still signed in.
                    aniListUser = { KeystoreAccountStore(this).readAccount()?.profile?.id },
                    renew = { MalAccountClient().refresh(BuildConfig.MAL_CLIENT_ID, it, System.currentTimeMillis() / 1_000) },
                ) { System.currentTimeMillis() / 1_000 },
            client = MyAnimeListClient(),
            health = serviceHealth,
            budget = malBudget,
            queue = MalQueueStore.at(File(filesDir, "mal_queue.preferences_pb").absolutePath, scope),
            ids = MalIdStore.at(File(filesDir, "mal_ids.preferences_pb").absolutePath, scope),
            today = ::today,
        )
    }

    /** Try again for MyAnimeList in Settings. */
    fun retryMyAnimeList() {
        scope.launch { malMirror.tryAgain() }
    }

    // Calendar rather than java.time, which older Fire TVs don't have.
    private fun today(): ListDate =
        Calendar.getInstance().run {
            ListDate(get(Calendar.YEAR), get(Calendar.MONTH) + 1, get(Calendar.DAY_OF_MONTH))
        }

    /** The notice with Undo after each change the TV makes to the AniList list (ADR 0056). */
    val notices by lazy {
        // MyAnimeList's catch-up says the same as AniList's, so one notice shows for either.
        val catchUps = malMirror.catchUps.map { ListNotice(0, 0, null, it, null) }
        ListNotices(scope, merge(sync.notices, catchUps)) { pickUpSides.undo(it) }
    }

    /**
     * The signed-in user's AniList token, for the catalogue's requests, or null signed out or once it has run out. AniList
     * may refuse anonymous requests while it's under strain (#319).
     */
    val catalogueToken: suspend () -> String? = {
        // Read once per sign-in or sign-out rather than on every request, as each read opens the Keystore.
        val change = accountChanges.value
        val known = tokenRead
        val token =
            if (known != null && known.first == change) {
                known.second
            } else {
                withContext(Dispatchers.IO) { KeystoreAccountStore(this@NeoApp).readAccount()?.token }.also { tokenRead = change to it }
            }
        token?.takeIf { it.expiresAtEpochSeconds > System.currentTimeMillis() / 1_000 }?.accessToken
    }

    // The account change the token was read at, and the token.
    @Volatile
    private var tokenRead: Pair<Int, AniListToken?>? = null

    /** AniList's last good answers for Home and Details, for when it fails while the TV is online (#319). */
    val savedResponses by lazy { FileSavedResponses(File(cacheDir, "anilist_saved")) }

    /** A copy of AniList's catalogue that's rebuilt each day, for whatever the TV never loaded while AniList is down (#670). */
    val backupCatalogue by lazy { BackupCatalogue() }

    /** The signed-in user's Watching and Rewatching progress, which Continue watching adds to the history (ADR 0049). */
    val yourList by lazy {
        AniListYourList(
            account = { withContext(Dispatchers.IO) { KeystoreAccountStore(this@NeoApp).readAccount() } },
            client = AniListAccountClient(),
        )
    }

    /** What answering Details' "where to pick up" changes on this TV and AniList (ADR 0050). */
    val pickUpSides by lazy { SyncedSides(history, sync, yourList) }

    /** This week's timetable, AniList airings and show matches for Schedule (ADR 0041). The week it fetched lasts 15 minutes. */
    val schedule by lazy {
        val client = AnimeScheduleClient(BuildConfig.ANIMESCHEDULE_TOKEN.ifBlank { null })
        AnimeScheduleSource(
            client,
            ShowMatcher(client, PrefsShowMatchStore(this)),
            AniListAccountClient(),
            AniListClient(token = catalogueToken),
        )
    }

    private companion object {
        const val TAG = "App"

        // Below AniList's 30 a minute, as its own replies can't be relied on to say when it's close.
        const val ANILIST_REQUESTS_A_MINUTE = 25
        const val MAL_REQUESTS_A_MINUTE = 12
        const val RUN_KEY = "run"
    }
}
