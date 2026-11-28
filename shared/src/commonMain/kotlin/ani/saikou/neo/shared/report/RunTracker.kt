package ani.saikou.neo.shared.report

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.random.Random

/** How the last run ended, as far as the app can tell. [Unknown] is all a system without exit records can say. */
public enum class CloseKind { Crash, Freeze, Unknown }

/** The last run closed unexpectedly. [run] is its ID, which crash reports carry as the `run` key, if it had one. */
public data class UnexpectedClose(
    val kind: CloseKind,
    val run: String?,
)

/** Why a past run of the app's main process ended, from the system's exit records. */
public enum class ExitReason { Crash, Freeze, Other }

/** One of the system's exit records: the process [pid] ended at [at] milliseconds, for [reason]. */
public data class PastExit(
    val pid: Int,
    val at: Long,
    val reason: ExitReason,
)

/** What the app keeps between runs to tell how the last one ended. Writes must be kept even if the app dies next. */
public interface RunStore {
    /** The process ID of the run that's going, or the last one. 0 for none. */
    public var lastPid: Int

    /** True while the app is on screen. Without exit records, a run that died on screen leaves it set. */
    public var inForeground: Boolean

    /** Which start of the device [inForeground] was set in. */
    public var bootCount: Int

    /** The ID of the run that's going, or the last one. */
    public var runId: String?

    /** A close not asked about yet. It's kept until it's answered, as the app can start in the background first. */
    public var pending: UnexpectedClose?
}

/**
 * The start of a run: a close not asked about yet, if there is one, and this run's ID. [isNew] is true when the run
 * just before this one closed unexpectedly, rather than an earlier one.
 */
public data class RunStart(
    val closed: UnexpectedClose?,
    val run: String,
    val isNew: Boolean = false,
)

/**
 * Tells, once per run, whether the run before closed unexpectedly. On Android 11 and later [exits] reads the system's
 * exit records, and the one for the last run's process ID decides. That's kept apart from the clock, which TVs often
 * have wrong. Older systems have no records, so [exits] is null and a run that was still on screen when it ended counts
 * as closed unexpectedly: going to the background clears the flag, so a process the system stops later is a normal
 * close, and a flag from before the device restarted, as when a TV loses power, doesn't count. [pid] is this process's
 * and [bootCount] says which start of the device this is. Either way a close is found once, and kept until [forget].
 */
public class RunTracker(
    private val store: RunStore,
    private val exits: (() -> List<PastExit>)?,
    private val pid: Int,
    private val bootCount: Int,
    private val newRunId: () -> String = ::newRunId,
) {
    /** Call once, as the app starts and before it comes to the front. */
    public fun start(): RunStart {
        val last = store.runId
        val kind = if (exits == null) flaggedClose() else recordedClose(exits)
        val run = newRunId()
        store.runId = run
        if (kind == null) return RunStart(store.pending, run)
        val close = UnexpectedClose(kind, last)
        store.pending = close
        return RunStart(close, run, isNew = true)
    }

    /** The close was asked about and answered, so it isn't asked about again. */
    public fun forget() {
        store.pending = null
    }

    /** The app came to the front, or left it. Only needed where there are no exit records. */
    public fun foreground(on: Boolean) {
        store.inForeground = on
    }

    private fun flaggedClose(): CloseKind? {
        val closed = store.inForeground && store.bootCount == bootCount
        store.inForeground = false
        store.bootCount = bootCount
        return if (closed) CloseKind.Unknown else null
    }

    private fun recordedClose(exits: () -> List<PastExit>): CloseKind? {
        val lastPid = store.lastPid
        store.lastPid = pid
        if (lastPid == 0) return null
        // Reading the records can be refused. Nothing is reported then.
        val record = runCatching(exits).getOrNull()?.filter { it.pid == lastPid }?.maxByOrNull { it.at } ?: return null
        return when (record.reason) {
            ExitReason.Crash -> CloseKind.Crash
            ExitReason.Freeze -> CloseKind.Freeze
            ExitReason.Other -> null
        }
    }
}

// Same letters as report codes, so a run ID reads clearly too.
private const val RUN_LETTERS = "23456789ABCDEFGHJKMNPQRSTVWXYZ"

/** A new run ID, eight letters and digits such as `R2D2X7KM`. */
public fun newRunId(random: Random = Random.Default): String =
    (1..8).map { RUN_LETTERS[random.nextInt(RUN_LETTERS.length)] }.joinToString("")

/** The unexpected close the app found at start and hasn't asked about yet. It lasts as long as the app. */
public class UnexpectedCloses(
    found: UnexpectedClose? = null,
    private val onClear: () -> Unit = {},
) {
    private val waiting = MutableStateFlow(found)

    public val pending: StateFlow<UnexpectedClose?> = waiting.asStateFlow()

    public fun found(close: UnexpectedClose) {
        waiting.value = close
    }

    /** Asked about, so it isn't offered again. */
    public fun clear() {
        if (waiting.value == null) return
        waiting.value = null
        onClear()
    }
}
