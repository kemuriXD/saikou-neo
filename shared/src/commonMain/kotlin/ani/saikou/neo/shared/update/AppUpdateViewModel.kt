package ani.saikou.neo.shared.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path
import kotlin.time.Clock

/** Hands a downloaded APK to Android, which shows its own install screen. */
public interface UpdateInstaller {
    /** Whether Android lets the app install apps, which the person allows once. */
    public fun canInstall(): Boolean

    /** Opens the screen that allows installs from the app, or gives false when the device has none. */
    public fun openPermissionScreen(): Boolean

    /** The version name of the stable app when a preview build has it beside it, or null when it isn't installed. */
    public fun otherAppVersion(): String?

    /**
     * Starts installing [apk], or gives false when Android refused it before asking. A [separateApp] install is the
     * stable app next to a preview one (#638); otherwise it updates this app.
     */
    public suspend fun install(
        apk: Path,
        separateApp: Boolean,
    ): Boolean
}

/** Keeps the update channel a preview build follows (#638), so it outlasts installing a build of the other track. */
public interface UpdateChannelChoice {
    /** The saved channel, or null before one was saved. */
    public suspend fun updateChannel(): ReleaseChannel?

    public suspend fun saveUpdateChannel(channel: ReleaseChannel)
}

/** Where an install is. */
public sealed interface UpdateStep {
    /** Nothing under way. */
    public data object Idle : UpdateStep

    /** [done] of [total] bytes are in. */
    public data class Downloading(
        val done: Long,
        val total: Long,
    ) : UpdateStep

    /**
     * Installs from the app need allowing first. [screenOpened] is null until the person asks for the screen, then false
     * when the device has none, so they're told the steps instead.
     */
    public data class NeedsPermission(
        val screenOpened: Boolean?,
    ) : UpdateStep

    /** Android's install screen has the update. */
    public data object Installing : UpdateStep

    /** The download didn't match the release, so nothing was installed. */
    public data object Mismatch : UpdateStep

    /** The download, or handing it to Android, failed. */
    public data object Failed : UpdateStep
}

/**
 * The installed [version] of the [channel] build and the update channel it [followed], when the last check finished
 * ([lastChecked], seconds since 1970), whether one is [checking] or the last [checkFailed], the newer build
 * [available], the [others] a preview build lists under Other versions, and the install [step] for its [target].
 */
public data class AppUpdateState(
    val version: ReleaseVersion,
    val channel: ReleaseChannel,
    val followed: ReleaseChannel = channel,
    val lastChecked: Long? = null,
    val checking: Boolean = false,
    val checkFailed: Boolean = false,
    val available: AppRelease? = null,
    val others: List<AppRelease> = emptyList(),
    val step: UpdateStep = UpdateStep.Idle,
    val target: AppRelease? = null,
)

/**
 * Finds a newer build of the app on its channel and installs it when asked (#78). The app checks when it starts, and
 * again when it comes back to the front after [CHECK_EVERY_SECONDS]. A preview build picks its update channel and lists
 * the other versions it can install, the stable app among them (#638).
 */
public class AppUpdateViewModel(
    private val releases: AppReleases,
    private val downloads: UpdateDownload,
    private val installer: UpdateInstaller,
    version: ReleaseVersion,
    channel: ReleaseChannel,
    private val choice: UpdateChannelChoice,
    // Where the APK is kept until Android has it.
    private val file: Path,
    private val fs: FileSystem,
    private val io: CoroutineDispatcher = Dispatchers.Default,
    private val now: () -> Long = { Clock.System.now().epochSeconds },
) : ViewModel() {
    private val _state = MutableStateFlow(AppUpdateState(version, channel))
    public val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    private var check: Job? = null
    private var install: Job? = null

    // The last list read, so a channel change needs no new check.
    private var releaseList: List<AppRelease>? = null
    private var stableInstalled: ReleaseVersion? = null

    // A preview build follows the saved channel, else its own, which is saved so it outlasts an install of the other
    // track: an alpha that installs a beta keeps getting alphas.
    private val followed =
        viewModelScope.async {
            if (!channel.isPreview) return@async channel
            choice.updateChannel()?.takeIf { it.isPreview } ?: channel.also { choice.saveUpdateChannel(it) }
        }

    init {
        // An update that installed leaves its APK behind, since the app stopped before it could clean up.
        fs.delete(file)
        viewModelScope.launch { followed.await().let { ch -> _state.update { it.copy(followed = ch) } } }
    }

    /**
     * Called each time the app comes to the front: checks when it's due, and clears an install step that ended outside
     * the app, such as Android's install screen closing or installs being allowed.
     */
    public fun checkIfDue() {
        _state.update {
            when (it.step) {
                UpdateStep.Installing -> it.copy(step = UpdateStep.Idle, target = null)
                is UpdateStep.NeedsPermission -> if (installer.canInstall()) it.copy(step = UpdateStep.Idle, target = null) else it
                else -> it
            }
        }
        val last = _state.value.lastChecked
        if (last == null || now() - last >= CHECK_EVERY_SECONDS) checkNow()
    }

    /** Checks for a newer build now. */
    public fun checkNow() {
        if (check?.isActive == true) return
        _state.update { it.copy(checking = true) }
        check =
            viewModelScope.launch {
                followed.await()
                val list = releases.list()
                if (list != null) {
                    releaseList = list
                    stableInstalled = withContext(io) { installer.otherAppVersion() }?.let(ReleaseVersion::parse)
                }
                _state.update {
                    it
                        .copy(checking = false, checkFailed = list == null, lastChecked = if (list == null) it.lastChecked else now())
                        .offers()
                }
            }
    }

    /** Follows [channel] from now on, on a preview build: alpha takes betas too, beta only betas. */
    public fun followChannel(channel: ReleaseChannel) {
        if (!_state.value.channel.isPreview || !channel.isPreview) return
        _state.update { it.copy(followed = channel).offers() }
        viewModelScope.launch { choice.saveUpdateChannel(channel) }
    }

    // The builds on offer for the channel followed, from the last list read.
    private fun AppUpdateState.offers(): AppUpdateState {
        val list = releaseList ?: return this
        val offered = newestUpdate(list, version, followed)
        val others = if (channel.isPreview) otherVersions(list, version, offered, stableInstalled) else emptyList()
        return copy(available = offered, others = others)
    }

    /**
     * Downloads [release], the available build unless one of the others is picked, checks it, and hands it to Android,
     * asking for permission first when needed. Stable installs as a separate app on a preview build.
     */
    public fun install(release: AppRelease? = _state.value.target ?: _state.value.available) {
        if (release == null || install?.isActive == true) return
        if (!installer.canInstall()) {
            _state.update { it.copy(step = UpdateStep.NeedsPermission(screenOpened = null), target = release) }
            return
        }
        val separateApp = _state.value.channel.isPreview && !release.channel.isPreview
        // Beta only would never offer the alpha after this one.
        if (release.channel == ReleaseChannel.ALPHA && _state.value.followed != ReleaseChannel.ALPHA) {
            followChannel(ReleaseChannel.ALPHA)
        }
        _state.update { it.copy(step = UpdateStep.Downloading(0, release.apkSize), target = release) }
        install =
            viewModelScope.launch {
                val result =
                    downloads.download(release, file, fs) { done ->
                        _state.update { it.copy(step = UpdateStep.Downloading(done, release.apkSize)) }
                    }
                val step =
                    when (result) {
                        DownloadResult.Mismatch -> {
                            UpdateStep.Mismatch
                        }

                        DownloadResult.Failed -> {
                            UpdateStep.Failed
                        }

                        DownloadResult.Done -> {
                            if (withContext(io) { installer.install(file, separateApp) }) {
                                UpdateStep.Installing
                            } else {
                                // Android refused it, so the file is no use.
                                fs.delete(file)
                                UpdateStep.Failed
                            }
                        }
                    }
                _state.update { it.copy(step = step) }
            }
    }

    /** Opens the screen that allows installs, or notes that there isn't one so the steps show instead. */
    public fun openPermission() {
        val opened = installer.openPermissionScreen()
        _state.update { it.copy(step = UpdateStep.NeedsPermission(screenOpened = opened)) }
    }

    /** Stops a download. The partial file is deleted. */
    public fun cancel() {
        install?.cancel()
        install = null
        _state.update { it.copy(step = UpdateStep.Idle, target = null) }
    }

    private companion object {
        const val CHECK_EVERY_SECONDS = 6 * 60 * 60L
    }
}
