package ani.saikou.neo.phone

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.net.toUri
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ani.saikou.neo.phone.theme.PhoneTheme
import ani.saikou.neo.shared.account.AniListAccountClient
import ani.saikou.neo.shared.account.KeystoreAccountStore
import ani.saikou.neo.shared.account.KeystoreMalConnectStore
import ani.saikou.neo.shared.account.MalAccountClient
import ani.saikou.neo.shared.account.MalConnectViewModel
import ani.saikou.neo.shared.account.PhoneAccountViewModel
import ani.saikou.neo.shared.discord.DiscordAuthClient
import ani.saikou.neo.shared.discord.DiscordGrantRequest
import ani.saikou.neo.shared.discord.DiscordPhoneViewModel
import ani.saikou.neo.shared.discord.DiscordSignIn
import ani.saikou.neo.shared.discord.DiscordTvsViewModel
import ani.saikou.neo.shared.discord.KeystoreDiscordPhoneStore
import ani.saikou.neo.shared.discord.KeystoreDiscordTvStore
import ani.saikou.neo.shared.discord.status.DiscordStatusText
import ani.saikou.neo.shared.discord.status.DiscordStatusViewModel
import ani.saikou.neo.shared.discord.status.DiscordWatching
import ani.saikou.neo.shared.pairing.CollectedFromTvs
import ani.saikou.neo.shared.pairing.PairTvViewModel
import ani.saikou.neo.shared.pairing.PrefsPairedTvStore
import ani.saikou.neo.shared.pairing.PrefsReportsFromTvsStore
import ani.saikou.neo.shared.pairing.ReportFromTv
import ani.saikou.neo.shared.pairing.ReportsFromTvsViewModel
import ani.saikou.neo.shared.pairing.askTvForSources
import ani.saikou.neo.shared.pairing.collectReportsFromTvs
import ani.saikou.neo.shared.pairing.connectForPairing
import ani.saikou.neo.shared.pairing.connectPhoneForSources
import ani.saikou.neo.shared.pairing.connectPhoneToTv
import ani.saikou.neo.shared.pairing.disconnectDiscordOnTv
import ani.saikou.neo.shared.pairing.lookupTvByCode
import ani.saikou.neo.shared.pairing.offerSourcesToTv
import ani.saikou.neo.shared.pairing.phoneDiscordSettingsSync
import ani.saikou.neo.shared.pairing.sendDiscordGrantToTv
import ani.saikou.neo.shared.pairing.sendMalGrantToTv
import ani.saikou.neo.shared.pairing.thisPhone
import ani.saikou.neo.shared.pairing.yourTvNames
import ani.saikou.neo.shared.report.BugReportLimits
import ani.saikou.neo.shared.report.ClosedUnexpectedlyViewModel
import ani.saikou.neo.shared.report.PhoneReportViewModel
import ani.saikou.neo.shared.report.ReportsOwner
import ani.saikou.neo.shared.report.SendResult
import ani.saikou.neo.shared.report.captureWindow
import ani.saikou.neo.shared.report.closedRunReportLog
import ani.saikou.neo.shared.report.readPicture
import ani.saikou.neo.shared.report.reportJpeg
import ani.saikou.neo.shared.settings.SettingsStoreOwner
import ani.saikou.neo.shared.settings.SettingsViewModel
import ani.saikou.neo.shared.settings.appVersion
import ani.saikou.neo.shared.sources.PairedTvSources
import ani.saikou.neo.shared.sources.SendSourcesViewModel
import ani.saikou.neo.shared.sources.ShortCodes
import ani.saikou.neo.shared.sources.SourceDownloads
import ani.saikou.neo.shared.sources.readLinkForTv
import ani.saikou.neo.shared.update.AppUpdateViewModel
import ani.saikou.neo.shared.update.AppUpdatesOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

class MainActivity : ComponentActivity() {
    private val accounts: PhoneAccountViewModel by viewModels {
        viewModelFactory {
            initializer {
                val client = AniListAccountClient()
                PhoneAccountViewModel(
                    clientId = BuildConfig.ANILIST_CLIENT_ID,
                    redirectUri = aniListRedirect(applicationContext),
                    store = KeystoreAccountStore(applicationContext),
                    viewer = client::viewer,
                )
            }
        }
    }

    private val pairing: PairTvViewModel by viewModels {
        viewModelFactory {
            initializer {
                val accountStore = KeystoreAccountStore(applicationContext)
                PairTvViewModel(
                    connect = { request ->
                        connectForPairing(request, lookup = { code ->
                            lookupTvByCode(applicationContext, code)
                        }) { host, port, key, session ->
                            connectPhoneToTv(host, port, key, session)
                        }
                    },
                    account = { withContext(Dispatchers.IO) { accountStore.readAccount()?.token } },
                    identity = { thisPhone(applicationContext) },
                    store = PrefsPairedTvStore(applicationContext),
                )
            }
        }
    }

    private val sources: SendSourcesViewModel by viewModels {
        viewModelFactory {
            initializer {
                val codes = ShortCodes()
                val downloads = SourceDownloads()
                SendSourcesViewModel(
                    connect = { request ->
                        connectForPairing(request, lookup = { code ->
                            lookupTvByCode(applicationContext, code)
                        }, connect = ::connectPhoneForSources)
                    },
                    read = { text, tv -> readLinkForTv(text, tv, codes, downloads) },
                    pairedTvs =
                        PairedTvSources(
                            ask = { tv -> askTvForSources(applicationContext, tv) },
                            offer = { tv, picked -> offerSourcesToTv(applicationContext, tv, picked) },
                        ),
                )
            }
        }
    }

    // The store belongs to the app, which the TV shares, so the phone asks the app for it.
    private val settings: SettingsViewModel by viewModels {
        viewModelFactory { initializer { SettingsViewModel((applicationContext as SettingsStoreOwner).settingsStore) } }
    }

    // Offers a report when the last run crashed or froze (#546). The app found that at start, and it sends the report.
    private val closed: ClosedUnexpectedlyViewModel by viewModels {
        viewModelFactory {
            initializer {
                val reports = applicationContext as ReportsOwner
                ClosedUnexpectedlyViewModel(reports.unexpectedCloses, reports.bugReports.canSend) { category, description ->
                    reports.bugReports.send(category, description, screenshot = null) { closedRunReportLog(applicationContext) }
                }
            }
        }
    }

    // Reports sent from a TV wait there until this phone collects them (ADR 0063), then show on Home (#255). Each TV
    // reached also says whether it's signed in, for Your TVs (#602).
    private val waiting: ReportsFromTvsViewModel by viewModels {
        viewModelFactory {
            initializer {
                ReportsFromTvsViewModel(
                    PrefsReportsFromTvsStore(applicationContext),
                    { collectReportsFromTvs(applicationContext).also(::showOnYourTvs) },
                    Dispatchers.IO,
                )
            }
        }
    }

    // Settings > MyAnimeList (ADR 0082), in builds with a MyAnimeList client ID. The tokens go to the TV and no further.
    private val mal: MalConnectViewModel? by lazy {
        if (BuildConfig.MAL_CLIENT_ID.isBlank()) return@lazy null
        ViewModelProvider(
            this,
            viewModelFactory {
                initializer {
                    val client = MalAccountClient()
                    val redirect = malRedirect(applicationContext)
                    MalConnectViewModel(
                        clientId = BuildConfig.MAL_CLIENT_ID,
                        redirectUri = redirect,
                        store = KeystoreMalConnectStore(applicationContext),
                        tvStore = PrefsPairedTvStore(applicationContext),
                        findTvs = {
                            // Reaching each TV also collects its reports and says whether it's signed in, for Your TVs,
                            // and whether it still has MyAnimeList.
                            collectReportsFromTvs(applicationContext).also(::showOnYourTvs)
                        },
                        exchange = { code, verifier ->
                            client.exchange(BuildConfig.MAL_CLIENT_ID, code, verifier, redirect, System.currentTimeMillis() / 1_000)
                        },
                        profile = client::profile,
                        send = { tv, profile, token -> sendMalGrantToTv(applicationContext, tv, profile, token) },
                    )
                }
            },
        )[MalConnectViewModel::class.java]
    }

    // Settings > Discord (ADR 0045), in builds with a Discord application ID. This is the phone's own sign-in; it never
    // goes to a TV.
    private val discord: DiscordPhoneViewModel? by lazy {
        if (BuildConfig.DISCORD_CLIENT_ID.isBlank()) return@lazy null
        ViewModelProvider(
            this,
            viewModelFactory {
                initializer {
                    val client = DiscordAuthClient()
                    val clientId = BuildConfig.DISCORD_CLIENT_ID
                    val redirect = discordRedirect(applicationContext)
                    DiscordPhoneViewModel(
                        clientId = clientId,
                        redirectUri = redirect,
                        store = KeystoreDiscordPhoneStore(applicationContext),
                        exchange = { code, verifier ->
                            client.exchange(clientId, code, verifier, redirect, System.currentTimeMillis() / 1_000)
                        },
                        profile = client::profile,
                        // Best effort: the grant is already forgotten on the phone.
                        revoke = { grant -> client.revoke(clientId, grant) },
                    )
                }
            },
        )[DiscordPhoneViewModel::class.java]
    }

    // What the Discord status shows, kept on the phone and sent to each connected TV (#434). One for the app.
    private val discordSettings by lazy { phoneDiscordSettingsSync(applicationContext) }

    // Your TVs on Settings > Discord (ADR 0045): a fresh grant for each TV, which goes to it and is forgotten here.
    private val discordTvs: DiscordTvsViewModel? by lazy {
        if (BuildConfig.DISCORD_CLIENT_ID.isBlank()) return@lazy null
        ViewModelProvider(
            this,
            viewModelFactory {
                initializer {
                    val client = DiscordAuthClient()
                    val clientId = BuildConfig.DISCORD_CLIENT_ID
                    val redirect = discordRedirect(applicationContext)
                    val store = KeystoreDiscordTvStore(applicationContext)
                    DiscordTvsViewModel(
                        clientId = clientId,
                        request =
                            DiscordGrantRequest(store, clientId, redirect, { System.currentTimeMillis() / 1_000 }) { code, verifier ->
                                client.exchange(clientId, code, verifier, redirect, System.currentTimeMillis() / 1_000)
                            },
                        store = store,
                        tvStore = PrefsPairedTvStore(applicationContext),
                        findTvs = { collectReportsFromTvs(applicationContext).also(::showOnYourTvs) },
                        send = { tv, grant -> sendDiscordGrantToTv(applicationContext, tv, clientId, grant) },
                        disconnect = { tv -> disconnectDiscordOnTv(applicationContext, tv) },
                        // Best effort, for a grant no TV kept.
                        revoke = { grant -> client.revoke(clientId, grant) },
                        // A TV that just connected gets the status settings straight away, without holding up the list.
                        onConnected = { tvId ->
                            discordSettings.addTv(tvId)
                            lifecycleScope.launch { discordSettings.catchUp() }
                        },
                        onDisconnected = { tvId -> discordSettings.removeTv(tvId) },
                    )
                }
            },
        )[DiscordTvsViewModel::class.java]
    }

    // Discord status (10.8, 10.9): what the status shows, with a preview of a sample episode.
    private val discordStatus: DiscordStatusViewModel? by lazy {
        if (discord == null) return@lazy null
        ViewModelProvider(
            this,
            viewModelFactory {
                initializer {
                    DiscordStatusViewModel(
                        sync = phoneDiscordSettingsSync(applicationContext),
                        sample =
                            DiscordWatching(
                                title = getString(R.string.discord_status_sample_title),
                                episode = SAMPLE_EPISODE,
                                episodes = SAMPLE_EPISODES,
                                coverUrl = SAMPLE_COVER,
                                aniListId = SAMPLE_ANILIST_ID,
                                positionMillis = SAMPLE_POSITION_MILLIS,
                                durationMillis = SAMPLE_DURATION_MILLIS,
                                episodeTitle = getString(R.string.discord_status_sample_episode_title),
                            ),
                        text =
                            DiscordStatusText(
                                appName = getString(R.string.app_name),
                                logoImage = PREVIEW_LOGO,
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
                        tvNames = { withContext(Dispatchers.IO) { yourTvNames(applicationContext) } },
                    )
                }
            },
        )[DiscordStatusViewModel::class.java]
    }

    // In-app updates (#642), in builds that check. The app makes the model, as it knows where updates come from.
    private val appUpdates: AppUpdateViewModel? by lazy {
        val owner = applicationContext as AppUpdatesOwner
        if (owner.checksForUpdates) {
            ViewModelProvider(
                this,
                viewModelFactory {
                    initializer { owner.newAppUpdates() }
                },
            )[AppUpdateViewModel::class.java]
        } else {
            null
        }
    }

    private val updateActions: PhoneUpdates by lazy {
        val updates = appUpdates
        if (updates == null) {
            PhoneUpdates()
        } else {
            PhoneUpdates(
                onCheck = updates::checkNow,
                onInstall = updates::install,
                onCancel = updates::cancel,
                onOpenPermission = updates::openPermission,
                onFollow = updates::followChannel,
            )
        }
    }

    private val reports: PhoneReports by lazy {
        val bugReports = (applicationContext as ReportsOwner).bugReports
        PhoneReports(
            canSend = bugReports.canSend,
            capture = ::captureThisScreen,
            readPicture = ::readPictureForReport,
            newReport = { shot, context ->
                PhoneReportViewModel(null, shot, preview = bugReports::preview) { draft ->
                    val category = draft.category ?: return@PhoneReportViewModel SendResult.Failed
                    bugReports.send(category, draft.description, screenshot = null, context = context, screenshots = draft.screenshots)
                }
            },
            finish = { report: ReportFromTv ->
                PhoneReportViewModel(report, null, preview = bugReports::preview, finished = waiting::dismiss) { draft ->
                    bugReports.sendDetails(report.code, report.secret, draft.description, draft.screenshots)
                }
            },
        )
    }

    /**
     * Your TVs show what reaching them found: which are in reach and which need pairing again (#428), signed in or out
     * (#602), and which need an update (#611).
     */
    private fun showOnYourTvs(collected: CollectedFromTvs) {
        pairing.showReached(collected.reached, collected.signedIn, collected.removedPhone)
        pairing.showOutdated(collected.outdated, reached = collected.reached)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // The phone is always on ink, so the system bars keep light icons even when the phone is in light mode.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { splash -> fadeOutSplash(splash) { splash.remove() } }
        }
        takeCallback(intent)
        val version = appVersion(versionName(), BuildConfig.FLAVOR)
        setContent {
            PhoneTheme {
                PhoneApp(
                    accounts,
                    pairing,
                    sources,
                    settings,
                    closed,
                    version,
                    ::openInBrowser,
                    waiting,
                    reports,
                    appUpdates?.state?.collectAsStateWithLifecycle()?.value,
                    updateActions,
                    mal,
                    discord,
                    discordTvs,
                    discordStatus,
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Reports sent from a TV wait there until this phone collects them (ADR 0063). Looking again while the app is
        // open keeps Your TVs' reach up to date (#428).
        waiting.startLooking()
    }

    override fun onStop() {
        waiting.stopLooking()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // When the app starts, and again on coming back after 6 hours, as on the TV.
        appUpdates?.checkIfDue()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeCallback(intent)
    }

    /** Hands the browser's answer to sign-in once, so it isn't read again when the activity is recreated. */
    private fun takeCallback(intent: Intent) {
        val callback = intent.getStringExtra(EXTRA_OAUTH_CALLBACK) ?: return
        intent.removeExtra(EXTRA_OAUTH_CALLBACK)
        setIntent(intent)
        if (callback.startsWith(malRedirect(this))) {
            mal?.finish(callback)
        } else if (callback.startsWith(discordRedirect(this))) {
            // The phone's own sign-in and a TV's each match only their own answer.
            discord?.finish(callback)
            discordTvs?.finish(callback)
        } else {
            accounts.finishSignIn(callback)
        }
    }

    private fun openInBrowser(url: String) {
        val view = Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
        try {
            startActivity(view)
        } catch (_: ActivityNotFoundException) {
            val message =
                when {
                    url.startsWith("https://myanimelist.net/") -> R.string.mal_no_browser
                    url.startsWith("https://discord.com/") -> R.string.discord_no_browser
                    else -> R.string.no_browser
                }
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        }
    }

    /** What the window shows now, as a report screenshot, or null if it couldn't be taken. */
    private suspend fun captureThisScreen(): ByteArray? {
        val screen = suspendCancellableCoroutine<Bitmap?> { done -> captureWindow(this) { done.resume(it) } } ?: return null
        return withContext(Dispatchers.Default) { reportJpeg(screen, BugReportLimits.PHOTO_BYTES) }
    }

    /** A picture the user picked, shrunk to a report screenshot, or null if it can't be read. */
    private suspend fun readPictureForReport(uri: Uri): ByteArray? =
        withContext(Dispatchers.IO) {
            readPicture { contentResolver.openInputStream(uri) }?.let { reportJpeg(it, BugReportLimits.PHOTO_BYTES) }
        }

    private fun versionName(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0)).versionName
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, 0).versionName
        }.orEmpty()

    internal companion object {
        /** The browser's answer to sign-in, passed on by [OAuthCallbackActivity]. */
        const val EXTRA_OAUTH_CALLBACK = "ani.saikou.neo.phone.OAUTH_CALLBACK"
    }
}

/** Where AniList sends the browser back to. Each app ID has its own, registered with its AniList client. */
internal fun aniListRedirect(context: Context): String = "${context.packageName}://oauth/anilist"

/** Where MyAnimeList sends the browser back to, registered with each channel's MyAnimeList client. */
internal fun malRedirect(context: Context): String = "${context.packageName}://oauth/mal"

/** Where Discord sends the browser back to, registered with each channel's Discord application. */
internal fun discordRedirect(context: Context): String = DiscordSignIn.redirectUri(context.packageName)
