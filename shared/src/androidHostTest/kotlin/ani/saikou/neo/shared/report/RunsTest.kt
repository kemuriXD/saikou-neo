package ani.saikou.neo.shared.report

import android.app.Activity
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
        store.lastExitAt = 42
        store.inForeground = true
        store.runId = "R2D2X7KM"

        val again = PrefsRunStore(app)
        assertEquals(42, again.lastExitAt)
        assertTrue(again.inForeground)
        assertEquals("R2D2X7KM", again.runId)
    }

    @Test
    fun aNewStoreIsEmpty() {
        val store = PrefsRunStore(app)

        assertEquals(0, store.lastExitAt)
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
        manager.addApplicationExitInfo(exit(app.packageName, 100, ApplicationExitInfo.REASON_CRASH))
        manager.addApplicationExitInfo(exit("${app.packageName}:other", 200, ApplicationExitInfo.REASON_ANR))

        assertEquals(listOf(PastExit(100, ExitReason.Crash)), pastExits(app))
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
    fun theAppIsOnScreenFromTheFirstStartToTheLastStop() {
        val changes = mutableListOf<Boolean>()
        val screens = OnScreen { changes += it }
        val entry = Activity()
        val main = Activity()

        screens.onActivityStarted(entry)
        screens.onActivityStarted(main)
        screens.onActivityStopped(entry)
        screens.onActivityStopped(main)

        assertEquals(listOf(true, false), changes)
    }

    @Test
    @Config(sdk = [28])
    fun aRunThatDiedOnScreenIsFoundNextTime() {
        val store = PrefsRunStore(app)
        store.inForeground = true
        store.runId = "OLD"

        assertEquals(UnexpectedClose(CloseKind.Unknown, "OLD"), startRunTracking(app).closed)
        assertNull(startRunTracking(app).closed)
    }

    private fun exit(
        process: String,
        at: Long,
        reason: Int,
    ): ApplicationExitInfo =
        ShadowActivityManager.ApplicationExitInfoBuilder
            .newBuilder()
            .setProcessName(process)
            .setTimestamp(at)
            .setReason(reason)
            .build()
}
