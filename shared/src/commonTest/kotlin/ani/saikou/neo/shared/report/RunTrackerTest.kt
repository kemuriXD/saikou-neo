package ani.saikou.neo.shared.report

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RunTrackerTest {
    private class MemoryRunStore(
        override var lastPid: Int = 0,
        override var inForeground: Boolean = false,
        override var bootCount: Int = 0,
        override var runId: String? = null,
    ) : RunStore

    private var ids = 0

    private fun tracker(
        store: RunStore,
        pid: Int = 500,
        bootCount: Int = 7,
        exits: (() -> List<PastExit>)? = null,
    ) = RunTracker(store, exits, pid, bootCount) { "RUN${++ids}" }

    @Test
    fun aFirstRunHasNothingToReport() {
        val start = tracker(MemoryRunStore()).start()

        assertNull(start.closed)
        assertEquals("RUN1", start.run)
    }

    @Test
    fun eachRunGetsANewIdThatTheNextRunKnows() {
        val store = MemoryRunStore()

        tracker(store).start()

        assertEquals("RUN1", store.runId)
    }

    @Test
    fun withoutExitRecordsARunLeftOnScreenClosedUnexpectedly() {
        val store = MemoryRunStore(inForeground = true, bootCount = 7, runId = "OLD")

        val start = tracker(store, bootCount = 7).start()

        assertEquals(UnexpectedClose(CloseKind.Unknown, "OLD"), start.closed)
    }

    @Test
    fun withoutExitRecordsARunThatWentToTheBackgroundClosedNormally() {
        val start = tracker(MemoryRunStore(inForeground = false, bootCount = 7, runId = "OLD"), bootCount = 7).start()

        assertNull(start.closed)
    }

    @Test
    fun withoutExitRecordsARunLeftOnScreenBeforeARestartDoesNotCount() {
        // The TV lost power, or restarted, with the app open.
        val store = MemoryRunStore(inForeground = true, bootCount = 7, runId = "OLD")

        val start = tracker(store, bootCount = 8).start()

        assertNull(start.closed)
        assertEquals(8, store.bootCount)
    }

    @Test
    fun withoutExitRecordsTheFlagIsClearedSoACloseIsReportedOnce() {
        val store = MemoryRunStore(inForeground = true, bootCount = 7, runId = "OLD")

        tracker(store).start()
        val again = tracker(store).start()

        assertFalse(store.inForeground)
        assertNull(again.closed)
    }

    @Test
    fun comingToTheFrontAndLeavingSetsTheFlag() {
        val store = MemoryRunStore()
        val tracker = tracker(store)

        tracker.foreground(true)
        assertTrue(store.inForeground)
        tracker.foreground(false)
        assertFalse(store.inForeground)
    }

    @Test
    fun theLastRunsCrashInTheExitRecordsClosedUnexpectedly() {
        val store = MemoryRunStore(lastPid = 41, runId = "OLD")

        val start =
            tracker(store, pid = 42) {
                listOf(PastExit(41, 100, ExitReason.Crash), PastExit(30, 50, ExitReason.Other))
            }.start()

        assertEquals(UnexpectedClose(CloseKind.Crash, "OLD"), start.closed)
        assertEquals(42, store.lastPid)
    }

    @Test
    fun aFreezeInTheExitRecordsClosedUnexpectedly() {
        val start = tracker(MemoryRunStore(lastPid = 41, runId = "OLD")) { listOf(PastExit(41, 100, ExitReason.Freeze)) }.start()

        assertEquals(UnexpectedClose(CloseKind.Freeze, "OLD"), start.closed)
    }

    @Test
    fun onlyTheLastRunsExitCountsWhateverTheClockSaid() {
        // A TV whose clock was wrong can record an older run's exit as newer.
        val start =
            tracker(MemoryRunStore(lastPid = 41)) {
                listOf(PastExit(41, 100, ExitReason.Other), PastExit(30, 900, ExitReason.Crash))
            }.start()

        assertNull(start.closed)
    }

    @Test
    fun aRunWithNoExitRecordReportsNothing() {
        val start = tracker(MemoryRunStore(lastPid = 41)) { listOf(PastExit(30, 900, ExitReason.Crash)) }.start()

        assertNull(start.closed)
    }

    @Test
    fun anExitIsReportedOnce() {
        val store = MemoryRunStore(lastPid = 41)
        val exits = { listOf(PastExit(41, 100, ExitReason.Crash)) }

        tracker(store, pid = 42, exits = exits).start()
        val again = tracker(store, pid = 43, exits = exits).start()

        assertNull(again.closed)
    }

    @Test
    fun withExitRecordsTheFlagIsIgnored() {
        val start = tracker(MemoryRunStore(inForeground = true, bootCount = 7)) { emptyList() }.start()

        assertNull(start.closed)
    }

    @Test
    fun exitRecordsThatCannotBeReadReportNothing() {
        val start = tracker(MemoryRunStore(lastPid = 41)) { error("No access") }.start()

        assertNull(start.closed)
    }
}
