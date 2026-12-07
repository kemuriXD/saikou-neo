package ani.saikou.neo.shared.report

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.Process
import androidx.annotation.RequiresApi
import ani.saikou.neo.shared.log.AppLog
import ani.saikou.neo.shared.log.LogSession
import java.io.File

/**
 * Keeps [RunStore] in the app's own preferences, which aren't backed up. Setting [crashed] or [pending] waits for the
 * disk, as the app is about to die or could die straight after; everything else is written in the background.
 */
public class PrefsRunStore(
    context: Context,
) : RunStore {
    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override var lastPid: Int
        get() = prefs.getInt(LAST_PID, 0)
        set(value) = prefs.edit().putInt(LAST_PID, value).apply()

    override var crashed: Boolean
        get() = prefs.getBoolean(CRASHED, false)
        set(value) {
            prefs.edit().putBoolean(CRASHED, value).commit()
        }

    override var runId: String?
        get() = prefs.getString(RUN_ID, null)
        set(value) = prefs.edit().putString(RUN_ID, value).apply()

    override var pending: UnexpectedClose?
        get() {
            val kind = prefs.getString(PENDING_KIND, null) ?: return null
            val close = CloseKind.entries.firstOrNull { it.name == kind } ?: return null
            return UnexpectedClose(close, prefs.getString(PENDING_RUN, null))
        }
        set(value) {
            prefs
                .edit()
                .putString(PENDING_KIND, value?.kind?.name)
                .putString(PENDING_RUN, value?.run)
                .commit()
        }

    private companion object {
        const val FILE = "runs"
        const val LAST_PID = "last_pid"
        const val CRASHED = "crashed"
        const val RUN_ID = "run_id"
        const val PENDING_KIND = "pending_kind"
        const val PENDING_RUN = "pending_run"
    }
}

/** What an exit record's reason means here. */
internal fun exitReason(reason: Int): ExitReason =
    when (reason) {
        ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE -> ExitReason.Crash
        ApplicationExitInfo.REASON_ANR -> ExitReason.Freeze
        else -> ExitReason.Other
    }

/** The system's exit records for the app's main process. Other processes, such as a WebView's, don't count. */
@RequiresApi(Build.VERSION_CODES.R)
internal fun pastExits(context: Context): List<PastExit> {
    val manager = context.getSystemService(ActivityManager::class.java) ?: return emptyList()
    return manager
        .getHistoricalProcessExitReasons(context.packageName, 0, MAX_EXITS)
        .filter { it.processName == context.packageName }
        .map { PastExit(it.pid, it.timestamp, exitReason(it.reason)) }
}

/** Reads the exit records on Android 11 and later. Null before, where there are none. */
internal fun exitRecords(context: Context): (() -> List<PastExit>)? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        { pastExits(context) }
    } else {
        null
    }

private const val MAX_EXITS = 5

/**
 * Starts tracking runs for [app]: tells of a close not asked about yet and gives this run an ID. Call it in
 * the Application's onCreate. Where there are no exit records, it marks an uncaught crash before passing it on, so the
 * next run finds it.
 */
public fun startRunTracking(app: Application): RunStart {
    val exits = exitRecords(app)
    val tracker = RunTracker(PrefsRunStore(app), exits, Process.myPid())
    val start = tracker.start()
    if (exits == null) {
        Thread.setDefaultUncaughtExceptionHandler(MarkCrashes(tracker::crashed, Thread.getDefaultUncaughtExceptionHandler()))
    }
    return start
}

/** Calls [mark] for a crash, then hands it to [next], such as the crash reporter's, which ends the app. */
internal class MarkCrashes(
    private val mark: () -> Unit,
    private val next: Thread.UncaughtExceptionHandler?,
) : Thread.UncaughtExceptionHandler {
    override fun uncaughtException(
        thread: Thread,
        error: Throwable,
    ) {
        // The crash goes on even if it can't be marked.
        val _ = runCatching(mark)
        next?.uncaughtException(thread, error)
    }
}

/**
 * The log of the run that closed unexpectedly, kept until it's asked about. Each start moves the last run's log along,
 * so a start in the background, as Firebase makes straight after a crash, would otherwise leave its own log in its
 * place.
 */
public class ClosedRunLog(
    context: Context,
) {
    private val file = File(context.noBackupFilesDir, "logs/closed.log")

    /** Null when there's none. */
    public fun read(): String? =
        try {
            if (file.exists()) file.readText() else null
        } catch (_: Exception) {
            null
        }

    public fun keep(log: String) {
        try {
            file.parentFile?.mkdirs()
            file.writeText(log)
        } catch (_: Exception) {
            // The report goes with the logs there are.
        }
    }

    internal fun clear() {
        file.delete()
    }
}

/** The logs for a report about the run that closed: its own, kept, and this run's. Null when its log wasn't kept. */
public suspend fun closedRunReportLog(context: Context): String? =
    ClosedRunLog(context).read()?.let {
        it + "\n" +
            AppLog.read(LogSession.Current)
    }

/** The close was asked about and answered: it isn't asked about again, and its log goes. */
public fun forgetUnexpectedClose(context: Context) {
    PrefsRunStore(context).pending = null
    ClosedRunLog(context).clear()
}
