package ani.saikou.neo.shared.report

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.annotation.RequiresApi

/** Keeps [RunStore] in the app's own preferences, which aren't backed up. */
public class PrefsRunStore(
    context: Context,
) : RunStore {
    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override var lastExitAt: Long
        get() = prefs.getLong(LAST_EXIT_AT, 0)
        set(value) = prefs.edit().putLong(LAST_EXIT_AT, value).apply()

    override var inForeground: Boolean
        get() = prefs.getBoolean(IN_FOREGROUND, false)
        set(value) = prefs.edit().putBoolean(IN_FOREGROUND, value).apply()

    override var runId: String?
        get() = prefs.getString(RUN_ID, null)
        set(value) = prefs.edit().putString(RUN_ID, value).apply()

    private companion object {
        const val FILE = "runs"
        const val LAST_EXIT_AT = "last_exit_at"
        const val IN_FOREGROUND = "in_foreground"
        const val RUN_ID = "run_id"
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
        .map { PastExit(it.timestamp, exitReason(it.reason)) }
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
 * Starts tracking runs for [app]: tells whether the last run closed unexpectedly and gives this one an ID. Call it in
 * the Application's onCreate, before any screen starts. Where there are no exit records, it follows whether a screen is
 * on show, so a run that dies on screen is found next time.
 */
public fun startRunTracking(app: Application): RunStart {
    val exits = exitRecords(app)
    val tracker = RunTracker(PrefsRunStore(app), exits)
    val start = tracker.start()
    if (exits == null) app.registerActivityLifecycleCallbacks(OnScreen(tracker::foreground))
    return start
}

/** Tells [onChange] when the first screen starts and the last one stops. */
internal class OnScreen(
    private val onChange: (Boolean) -> Unit,
) : Application.ActivityLifecycleCallbacks {
    private var started = 0

    override fun onActivityStarted(activity: Activity) {
        if (started++ == 0) onChange(true)
    }

    override fun onActivityStopped(activity: Activity) {
        started = (started - 1).coerceAtLeast(0)
        if (started == 0) onChange(false)
    }

    override fun onActivityCreated(
        activity: Activity,
        savedInstanceState: Bundle?,
    ): Unit = Unit

    override fun onActivityResumed(activity: Activity): Unit = Unit

    override fun onActivityPaused(activity: Activity): Unit = Unit

    override fun onActivitySaveInstanceState(
        activity: Activity,
        outState: Bundle,
    ): Unit = Unit

    override fun onActivityDestroyed(activity: Activity): Unit = Unit
}
