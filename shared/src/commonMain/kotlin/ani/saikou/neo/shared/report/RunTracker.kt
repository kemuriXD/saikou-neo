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

/** One of the system's exit records. [at] is when the process ended, in milliseconds. */
public data class PastExit(
    val at: Long,
    val reason: ExitReason,
)

/** What the app keeps between runs to tell how the last one ended. Writes must be kept even if the app dies next. */
public interface RunStore {
    /** The time of the newest exit record already looked at. */
    public var lastExitAt: Long

    /** True while the app is on screen. Without exit records, a run that died on screen leaves it set. */
    public var inForeground: Boolean

    /** The ID of the run that's going, or the last one. */
    public var runId: String?
}

/** The start of a run: whether the last one closed unexpectedly, and this run's ID. */
public data class RunStart(
    val closed: UnexpectedClose?,
    val run: String,
)

/**
 * Tells, once per run, whether the run before closed unexpectedly. On Android 11 and later [exits] reads the system's
 * exit records and the newest one not seen before decides. Older systems have no records, so [exits] is null and a run
 * that was still on screen when it ended counts as closed unexpectedly: going to the background clears the flag, so a
 * process the system stops later counts as a normal close. Either way a close is reported once.
 */
public class RunTracker(
    private val store: RunStore,
    private val exits: (() -> List<PastExit>)?,
    private val newRunId: () -> String = ::newRunId,
) {
    /** Call once, as the app starts and before it comes to the front. */
    public fun start(): RunStart {
        val last = store.runId
        val kind = if (exits == null) flaggedClose() else recordedClose(exits)
        val run = newRunId()
        store.runId = run
        return RunStart(kind?.let { UnexpectedClose(it, last) }, run)
    }

    /** The app came to the front, or left it. Only needed where there are no exit records. */
    public fun foreground(on: Boolean) {
        store.inForeground = on
    }

    private fun flaggedClose(): CloseKind? {
        if (!store.inForeground) return null
        store.inForeground = false
        return CloseKind.Unknown
    }

    private fun recordedClose(exits: () -> List<PastExit>): CloseKind? {
        // Reading the records can be refused. Nothing is reported then.
        val newest = runCatching(exits).getOrNull()?.maxByOrNull { it.at } ?: return null
        if (newest.at <= store.lastExitAt) return null
        store.lastExitAt = newest.at
        return when (newest.reason) {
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
) {
    private val waiting = MutableStateFlow(found)

    public val pending: StateFlow<UnexpectedClose?> = waiting.asStateFlow()

    public fun found(close: UnexpectedClose) {
        waiting.value = close
    }

    /** Asked about, so it isn't offered again. */
    public fun clear() {
        waiting.value = null
    }
}
