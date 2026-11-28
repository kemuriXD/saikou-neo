package ani.saikou.neo.shared.report

import kotlin.test.Test
import kotlin.test.assertEquals

class PastReportsTest {
    private val day = 24 * 60 * 60 * 1000L
    private val sentAt = 1_790_000_000_000L

    private fun report(
        code: String = "SN-4K7Q",
        at: Long = sentAt,
    ) = PastReport(code, at, "playback", "player")

    @Test
    fun aReportIsSentForEightyNineDays() {
        assertEquals(PastReportStatus.SENT, report().status(sentAt + 89 * day - 1))
    }

    @Test
    fun aReportIsExpiredOnceFirebaseHasDeletedIt() {
        assertEquals(PastReportStatus.EXPIRED, report().status(sentAt + 89 * day))
    }

    @Test
    fun aReportFromTheFutureIsSent() {
        // The TV's clock went back after it was sent.
        assertEquals(PastReportStatus.SENT, report().status(sentAt - 30 * day))
    }

    @Test
    fun anExpiredReportDropsOffThirtyDaysLater() {
        val reports = listOf(report())

        assertEquals(reports, reports.shown(sentAt + 119 * day - 1))
        assertEquals(emptyList(), reports.shown(sentAt + 119 * day))
    }

    @Test
    fun theNewestComesFirst() {
        val older = report("SN-AAAA", sentAt)
        val newer = report("SN-BBBB", sentAt + day)

        assertEquals(listOf(newer, older), listOf(older, newer).shown(sentAt + 2 * day))
    }

    @Test
    fun aReportWithTheSameCodeReplacesTheOldOne() {
        val first = report("SN-AAAA", sentAt)
        val again = report("SN-AAAA", sentAt + day)

        assertEquals(listOf(again), listOf(first).withNewest(again, sentAt + day))
    }

    @Test
    fun addingOneLetsGoOfThoseThatHaveDroppedOff() {
        val old = report("SN-AAAA", sentAt)
        val now = sentAt + 120 * day
        val new = report("SN-BBBB", now)

        assertEquals(listOf(new), listOf(old).withNewest(new, now))
    }

    @Test
    fun entriesSurviveBeingWrittenAndReadBack() {
        val reports = listOf(report("SN-AAAA"), PastReport("SN-BBBB", sentAt, "crash", null))

        assertEquals(reports, decodePastReports(encodePastReports(reports)))
    }

    @Test
    fun aLineThatCantBeReadIsSkipped() {
        val text = "SN-AAAA\t$sentAt\tplayback\tplayer\nnot a report\nSN-BBBB\tsoon\tsync\thome"

        assertEquals(listOf(report("SN-AAAA")), decodePastReports(text))
    }
}
