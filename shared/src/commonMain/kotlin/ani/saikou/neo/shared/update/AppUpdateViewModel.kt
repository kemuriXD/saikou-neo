package ani.saikou.neo.shared.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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

    /** Starts installing [apk], or gives false when Android refused it before asking. */
    public suspend fun install(apk: Path): Boolean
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
 * The installed [version] of the [channel] build, when the last check finished ([lastChecked], seconds since 1970),
 * whether one is [checking] or the last [checkFailed], the newer build [available], and the install [step].
 */
public data class AppUpdateState(
    val version: ReleaseVersion,
    val channel: ReleaseChannel,
    val lastChecked: Long? = null,
    val checking: Boolean = false,
    val checkFailed: Boolean = false,
    val available: AppRelease? = null,
    val step: UpdateStep = UpdateStep.Idle,
)

/**
 * Finds a newer build of the app on its channel and installs it when asked (#78). The app checks when it starts, and
 * again when it comes back to the front after [CHECK_EVERY_SECONDS].
 */
public class AppUpdateViewModel(
    private val releases: AppReleases,
    private val downloads: UpdateDownload,
    private val installer: UpdateInstaller,
    version: ReleaseVersion,
    channel: ReleaseChannel,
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

    init {
        // An update that installed leaves its APK behind, since the app stopped before it could clean up.
        fs.delete(file)
    }

    /**
     * Called each time the app comes to the front: checks when it's due, and clears an install step that ended outside
     * the app, such as Android's install screen closing or installs being allowed.
     */
    public fun checkIfDue() {
        _state.update {
            when (it.step) {
                UpdateStep.Installing -> it.copy(step = UpdateStep.Idle)
                is UpdateStep.NeedsPermission -> if (installer.canInstall()) it.copy(step = UpdateStep.Idle) else it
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
                val list = releases.list()
                _state.update {
                    it.copy(
                        checking = false,
                        checkFailed = list == null,
                        available = list?.let { all -> newestUpdate(all, it.version, it.channel) } ?: it.available,
                        lastChecked = if (list == null) it.lastChecked else now(),
                    )
                }
            }
    }

    /** Downloads the available build, checks it, and hands it to Android, asking for permission first when needed. */
    public fun install() {
        val release = _state.value.available ?: return
        if (install?.isActive == true) return
        if (!installer.canInstall()) {
            _state.update { it.copy(step = UpdateStep.NeedsPermission(screenOpened = null)) }
            return
        }
        _state.update { it.copy(step = UpdateStep.Downloading(0, release.apkSize)) }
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
                            if (withContext(io) { installer.install(file) }) {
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
        _state.update { it.copy(step = UpdateStep.Idle) }
    }

    private companion object {
        const val CHECK_EVERY_SECONDS = 6 * 60 * 60L
    }
}
