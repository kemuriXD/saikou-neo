package ani.saikou.neo.shared.report

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RunTrackerTest {
    private class MemoryRunStore(
        override var lastExitAt: Long = 0,
        override var inForeground: Boolean = false,
        override var runId: String? = null,
    ) : RunStore

    private var ids = 0

    private fun tracker(
        store: RunStore,
        exits: (() -> List<PastExit>)? = null,
    ) = RunTracker(store, exits) { "RUN${++ids}" }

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
    fun withoutExitRecordsARunLeftInFrontClosedUnexpectedly() {
        val store = MemoryRunStore(inForeground = true, runId = "OLD")

        val start = tracker(store).start()

        assertEquals(UnexpectedClose(CloseKind.Unknown, "OLD"), start.closed)
    }

    @Test
    fun withoutExitRecordsARunThatWentToTheBackgroundClosedNormally() {
        val start = tracker(MemoryRunStore(inForeground = false, runId = "OLD")).start()

        assertNull(start.closed)
    }

    @Test
    fun withoutExitRecordsTheFlagIsClearedSoACloseIsReportedOnce() {
        val store = MemoryRunStore(inForeground = true, runId = "OLD")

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
    fun aCrashInTheExitRecordsClosedUnexpectedly() {
        val store = MemoryRunStore(lastExitAt = 100, runId = "OLD")

        val start = tracker(store) { listOf(PastExit(200, ExitReason.Crash), PastExit(100, ExitReason.Other)) }.start()

        assertEquals(UnexpectedClose(CloseKind.Crash, "OLD"), start.closed)
        assertEquals(200, store.lastExitAt)
    }

    @Test
    fun aFreezeInTheExitRecordsClosedUnexpectedly() {
        val start = tracker(MemoryRunStore(runId = "OLD")) { listOf(PastExit(200, ExitReason.Freeze)) }.start()

        assertEquals(UnexpectedClose(CloseKind.Freeze, "OLD"), start.closed)
    }

    @Test
    fun onlyTheNewestExitCounts() {
        val start =
            tracker(MemoryRunStore()) { listOf(PastExit(200, ExitReason.Crash), PastExit(300, ExitReason.Other)) }.start()

        assertNull(start.closed)
    }

    @Test
    fun anExitAlreadySeenIsNotReportedAgain() {
        val store = MemoryRunStore(lastExitAt = 200)

        val start = tracker(store) { listOf(PastExit(200, ExitReason.Crash)) }.start()

        assertNull(start.closed)
    }

    @Test
    fun withExitRecordsTheFlagIsIgnored() {
        val start = tracker(MemoryRunStore(inForeground = true)) { emptyList() }.start()

        assertNull(start.closed)
    }

    @Test
    fun exitRecordsThatCannotBeReadReportNothing() {
        val start = tracker(MemoryRunStore()) { error("No access") }.start()

        assertNull(start.closed)
    }
}
