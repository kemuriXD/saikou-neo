package ani.saikou.neo.shared.report

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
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
        store.crashed = true
        store.runId = "R2D2X7KM"

        val again = PrefsRunStore(app)
        assertEquals(42, again.lastPid)
        assertTrue(again.crashed)
        assertEquals("R2D2X7KM", again.runId)
    }

    @Test
    fun aNewStoreIsEmpty() {
        val store = PrefsRunStore(app)

        assertEquals(0, store.lastPid)
        assertFalse(store.crashed)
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
    @Config(sdk = [28])
    fun aRunThatCrashedIsFoundNextTime() {
        val store = PrefsRunStore(app)
        store.crashed = true
        store.runId = "OLD"

        val first = startRunTracking(app)
        assertEquals(UnexpectedClose(CloseKind.Crash, "OLD"), first.closed)
        assertTrue(first.isNew)
        assertFalse(startRunTracking(app).isNew)
    }

    @Test
    @Config(sdk = [28])
    fun aCloseNotAnsweredIsAskedAboutLaterAndAnAnsweredOneIsNot() {
        val store = PrefsRunStore(app)
        store.crashed = true
        store.runId = "OLD"
        startRunTracking(app)

        assertEquals(UnexpectedClose(CloseKind.Crash, "OLD"), startRunTracking(app).closed)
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
    fun aRunThatWasStoppedDoesNotAsk() {
        PrefsRunStore(app).runId = "OLD"

        assertNull(startRunTracking(app).closed)
    }

    @Test
    fun aCrashIsMarkedBeforeTheNextHandlerHearsOfIt() {
        val store = PrefsRunStore(app)
        val heard = mutableListOf<Boolean>()
        val next = Thread.UncaughtExceptionHandler { _, _ -> heard += PrefsRunStore(app).crashed }

        MarkCrashes({ store.crashed = true }, next).uncaughtException(Thread.currentThread(), IllegalStateException())

        assertEquals(listOf(true), heard)
    }

    @Test
    fun aMarkThatFailsStillPassesTheCrashOn() {
        var heard = false

        MarkCrashes({ error("Disk full") }, { _, _ -> heard = true }).uncaughtException(Thread.currentThread(), Exception())

        assertTrue(heard)
    }

    @Test
    @Config(sdk = [28])
    fun olderSystemsMarkCrashesAndPassThemOn() {
        val before = Thread.getDefaultUncaughtExceptionHandler()
        var heard = false
        Thread.setDefaultUncaughtExceptionHandler { _, _ -> heard = true }
        try {
            startRunTracking(app)
            Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), Exception())

            assertTrue(PrefsRunStore(app).crashed)
            assertTrue(heard)
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before)
        }
    }

    @Test
    @Config(sdk = [30])
    fun newerSystemsLeaveCrashesAlone() {
        val before = Thread.getDefaultUncaughtExceptionHandler()
        val handler = Thread.UncaughtExceptionHandler { _, _ -> }
        Thread.setDefaultUncaughtExceptionHandler(handler)
        try {
            startRunTracking(app)

            assertEquals(handler, Thread.getDefaultUncaughtExceptionHandler())
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before)
        }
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
