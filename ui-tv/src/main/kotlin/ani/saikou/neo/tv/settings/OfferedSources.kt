package ani.saikou.neo.tv.settings

import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ani.saikou.neo.shared.pairing.PairedPhone
import ani.saikou.neo.shared.sources.FromPhoneState
import ani.saikou.neo.shared.sources.PickedSources
import ani.saikou.neo.shared.sources.SourcesFromPhoneViewModel
import ani.saikou.neo.tv.theme.NeoTheme
import kotlinx.coroutines.delay

/** Whether a phone is on the board, or its sources are still on screen. */
internal val FromPhoneState.hasPhone: Boolean
    get() =
        when (this) {
            FromPhoneState.Connecting, is FromPhoneState.CheckCode, is FromPhoneState.Picking -> true
            is FromPhoneState.Confirm, is FromPhoneState.Installing -> true
            FromPhoneState.Starting, is FromPhoneState.Waiting, is FromPhoneState.Expired -> false
            FromPhoneState.Stopped, FromPhoneState.NoNetwork -> false
        }

/** The [picked] sources a paired [phone] sent, waiting for Install. */
internal class OfferedSources(
    val phone: PairedPhone,
    val picked: PickedSources,
) {
    val id = System.nanoTime()
}

/**
 * The sources a paired phone sent without a code (#773), if any, and where their ViewModel lives until the panel
 * closes. One phone's at a time. Used from the main thread. [now] is a clock in milliseconds.
 */
internal class OfferedSourcesHost(
    private val now: () -> Long = SystemClock::elapsedRealtime,
) : ViewModel(),
    ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()

    var open by mutableStateOf<OfferedSources?>(null)
        private set

    /** Whether something is on screen the panel mustn't cover. True until the screens say otherwise. */
    var busy = true

    /** Whether a phone is using Add from my phone's code. A board still waiting for one can be left for the panel. */
    var boardInUse = false

    /** Whether the open panel has tried every source, so it only waits for Done. */
    var finished = false

    // How many times in a row each phone's sources were cancelled, and when they last were.
    private val declined = mutableMapOf<String, Declined>()

    private class Declined(
        val times: Int,
        val at: Long,
    ) {
        // One cancel may be a slip. After that a phone waits a minute, then twice as long each time.
        val waitMillis get() = if (times < 2) 0 else FIRST_WAIT_MILLIS shl (times - 2).coerceAtMost(MAX_DOUBLINGS)
    }

    /**
     * Opens the panel for [picked] from [phone], or gives false when it can't show now. The same phone sending the same
     * again, as when it missed the answer, changes nothing: what's on screen never changes under someone about to
     * press Install. A phone whose sources keep being cancelled has to wait longer each time.
     */
    fun offer(
        phone: PairedPhone,
        picked: PickedSources,
    ): Boolean {
        open?.let { if (!finished) return it.phone.id == phone.id && it.picked == picked }
        val waits = declined[phone.id]?.let { now() - it.at < it.waitMillis } == true
        if (busy || boardInUse || waits) return false
        close()
        open = OfferedSources(phone, picked)
        return true
    }

    /** Closes the panel after Cancel, or after nobody answered it. */
    fun decline() {
        open?.phone?.id?.let { declined[it] = Declined((declined[it]?.times ?: 0) + 1, now()) }
        close()
    }

    /** Install was pressed, so the phone starts afresh. */
    fun accept() {
        open?.phone?.id?.let(declined::remove)
    }

    fun close() {
        open = null
        finished = false
        viewModelStore.clear()
    }

    override fun onCleared() = viewModelStore.clear()

    private companion object {
        const val FIRST_WAIT_MILLIS = 60_000L
        const val MAX_DOUBLINGS = 6
    }
}

/**
 * The panel over whichever screen is showing for the sources in [host], installed by the model [newModel] makes for
 * them. While the TV is [busy], phones hear so instead, and a panel nobody has answered yet closes.
 *
 * It's a window of its own, so it has focus whatever is open underneath, and focus there stays where it was.
 */
@Composable
internal fun OfferedSourcesPanel(
    host: OfferedSourcesHost,
    busy: Boolean,
    newModel: (PickedSources) -> SourcesFromPhoneViewModel,
) {
    val offered = host.open
    val model = offered?.let { viewModel(viewModelStoreOwner = host, key = "offered-${it.id}") { newModel(it.picked) } }
    val state = model?.state?.collectAsStateWithLifecycle()?.value
    SideEffect {
        host.busy = busy
        host.finished = (state as? FromPhoneState.Installing)?.done == true
    }
    // As with Add from my phone: leaving the app drops what hasn't been installed, and sources installing carry on.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (offered != null && (state as? FromPhoneState.Installing)?.done != false) host.close()
    }
    if (state is FromPhoneState.Confirm) {
        LaunchedEffect(busy) { if (busy) host.close() }
        LaunchedEffect(offered) {
            delay(UNANSWERED_MILLIS)
            host.decline()
        }
    }
    // The window and the phone's name stay while the panel slides away.
    var shown by remember { mutableStateOf<OfferedSources?>(null) }
    if (offered != null) shown = offered
    val slide = NeoTheme.dimensions.durationPanelMillis.toLong()
    LaunchedEffect(offered) {
        if (offered == null) {
            delay(slide)
            shown = null
        }
    }
    val panel = shown ?: return
    OwnWindow {
        key(panel.id) {
            // Closed for the first frame, so it slides in.
            var entered by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { entered = true }
            Box(Modifier.fillMaxSize()) {
                FromPhonePanel(
                    FromPhone(
                        state.takeIf { entered },
                        onInstall = {
                            host.accept()
                            model?.install()
                        },
                        onClose = {
                            model?.cancel()
                            if (state is FromPhoneState.Confirm) host.decline() else host.close()
                        },
                    ),
                    pairedPhone = panel.phone.name,
                )
            }
        }
    }
}

/** [content] in a window over the whole screen, which dims and moves nothing itself. Back is left to [content]. */
@Composable
private fun OwnWindow(content: @Composable () -> Unit) {
    // A window measures text and sizes its own way unless it's told the app's.
    val density = LocalDensity.current
    Dialog(
        onDismissRequest = {},
        properties =
            DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.setDimAmount(0f)
            window?.setWindowAnimations(0)
        }
        CompositionLocalProvider(LocalDensity provides density, content = content)
    }
}

// Long enough to come back to the TV, but other phones hear it's busy until then.
private const val UNANSWERED_MILLIS = 300_000L
