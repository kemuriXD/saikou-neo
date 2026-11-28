package ani.saikou.neo.shared.report

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import android.provider.Settings
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivityManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class RunsTest {
    private val app: Application = RuntimeEnvironment.getApplication()

    @Test
    fun theStoreKeepsWhatItIsGiven() {
        val store = PrefsRunStore(app)
        store.lastPid = 42
        store.inForeground = true
        store.bootCount = 3
        store.runId = "R2D2X7KM"

        val again = PrefsRunStore(app)
        assertEquals(42, again.lastPid)
        assertTrue(again.inForeground)
        assertEquals(3, again.bootCount)
        assertEquals("R2D2X7KM", again.runId)
    }

    @Test
    fun aNewStoreIsEmpty() {
        val store = PrefsRunStore(app)

        assertEquals(0, store.lastPid)
        assertFalse(store.inForeground)
        assertNull(store.runId)
    }

    @Test
    fun crashesAndFreezesAreTold() {
        assertEquals(ExitReason.Crash, exitReason(ApplicationExitInfo.REASON_CRASH))
        assertEquals(ExitReason.Crash, exitReason(ApplicationExitInfo.REASON_CRASH_NATIVE))
        assertEquals(ExitReason.Freeze, exitReason(ApplicationExitInfo.REASON_ANR))
        assertEquals(ExitReason.Other, exitReason(ApplicationExitInfo.REASON_LOW_MEMORY))
        assertEquals(ExitReason.Other, exitReason(ApplicationExitInfo.REASON_USER_REQUESTED))
    }

    @Test
    @Config(sdk = [30])
    fun onlyTheMainProcessExitsAreRead() {
        val manager = shadowOf(app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager) as ShadowActivityManager
        manager.addApplicationExitInfo(exit(app.packageName, 41, 100, ApplicationExitInfo.REASON_CRASH))
        manager.addApplicationExitInfo(exit("${app.packageName}:other", 52, 200, ApplicationExitInfo.REASON_ANR))

        assertEquals(listOf(PastExit(41, 100, ExitReason.Crash)), pastExits(app))
    }

    @Test
    @Config(sdk = [28])
    fun olderSystemsHaveNoExitRecords() {
        assertNull(exitRecords(app))
    }

    @Test
    @Config(sdk = [30])
    fun newerSystemsHaveExitRecords() {
        assertTrue(exitRecords(app) != null)
    }

    @Test
    fun aScreenCountsFromWhenItIsMade() {
        val changes = mutableListOf<Boolean>()

        OnScreen { changes += it }.onActivityCreated(Activity(), null)

        assertEquals(listOf(true), changes)
    }

    @Test
    fun aScreenThatClosesBeforeItStartsLeavesNothingOnScreen() {
        val changes = mutableListOf<Boolean>()
        val screens = OnScreen { changes += it }
        val entry = Activity()

        screens.onActivityCreated(entry, null)
        screens.onActivityDestroyed(entry)

        assertEquals(listOf(true, false), changes)
    }

    @Test
    fun theAppIsOnScreenFromTheFirstStartToTheLastStop() {
        val changes = mutableListOf<Boolean>()
        val screens = OnScreen { changes += it }
        val entry = Activity()
        val main = Activity()

        screens.onActivityCreated(entry, null)
        screens.onActivityStarted(entry)
        screens.onActivityCreated(main, null)
        screens.onActivityStarted(main)
        screens.onActivityStopped(entry)
        screens.onActivityStopped(main)

        assertEquals(listOf(true, false), changes)
    }

    @Test
    @Config(sdk = [28])
    fun aRunThatDiedOnScreenIsFoundNextTime() {
        Settings.Global.putInt(app.contentResolver, Settings.Global.BOOT_COUNT, 5)
        val store = PrefsRunStore(app)
        store.inForeground = true
        store.bootCount = 5
        store.runId = "OLD"

        val first = startRunTracking(app)
        assertEquals(UnexpectedClose(CloseKind.Unknown, "OLD"), first.closed)
        assertTrue(first.isNew)
        assertFalse(startRunTracking(app).isNew)
    }

    @Test
    @Config(sdk = [28])
    fun aCloseNotAnsweredIsAskedAboutLaterAndAnAnsweredOneIsNot() {
        Settings.Global.putInt(app.contentResolver, Settings.Global.BOOT_COUNT, 5)
        val store = PrefsRunStore(app)
        store.inForeground = true
        store.bootCount = 5
        store.runId = "OLD"
        startRunTracking(app)

        assertEquals(UnexpectedClose(CloseKind.Unknown, "OLD"), startRunTracking(app).closed)
        forgetUnexpectedClose(app)
        assertNull(startRunTracking(app).closed)
    }

    @Test
    fun theStoreKeepsACloseNotAnswered() {
        PrefsRunStore(app).pending = UnexpectedClose(CloseKind.Freeze, "R2D2X7KM")
        assertEquals(UnexpectedClose(CloseKind.Freeze, "R2D2X7KM"), PrefsRunStore(app).pending)

        PrefsRunStore(app).pending = UnexpectedClose(CloseKind.Crash, null)
        assertEquals(UnexpectedClose(CloseKind.Crash, null), PrefsRunStore(app).pending)

        PrefsRunStore(app).pending = null
        assertNull(PrefsRunStore(app).pending)
    }

    @Test
    fun theClosedRunsLogIsKeptUntilItIsForgotten() {
        val log = ClosedRunLog(app)
        assertNull(log.read())

        log.keep("12:00 E App: Crashed")
        assertEquals("12:00 E App: Crashed", ClosedRunLog(app).read())

        forgetUnexpectedClose(app)
        assertNull(log.read())
    }

    @Test
    @Config(sdk = [28])
    fun aRunLeftOnScreenWhenTheTvRestartedDoesNotAsk() {
        Settings.Global.putInt(app.contentResolver, Settings.Global.BOOT_COUNT, 6)
        val store = PrefsRunStore(app)
        store.inForeground = true
        store.bootCount = 5

        assertNull(startRunTracking(app).closed)
    }

    private fun exit(
        process: String,
        pid: Int,
        at: Long,
        reason: Int,
    ): ApplicationExitInfo =
        ShadowActivityManager.ApplicationExitInfoBuilder
            .newBuilder()
            .setProcessName(process)
            .setPid(pid)
            .setTimestamp(at)
            .setReason(reason)
            .build()
}
