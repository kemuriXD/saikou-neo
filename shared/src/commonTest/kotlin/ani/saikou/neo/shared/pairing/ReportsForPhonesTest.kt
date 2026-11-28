package ani.saikou.neo.shared.pairing

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReportsForPhonesTest {
    private val pixel = PairedPhone("phone-1", "Pixel 9", IdentityKey(ByteArray(65) { 1 }), 100)
    private val galaxy = PairedPhone("phone-2", "Galaxy", IdentityKey(ByteArray(65) { 2 }), 200)
    private val phones = MemoryPhones(listOf(pixel, galaxy))
    private val store = MemoryWaiting()
    private var now = 1_000_000L
    private val reports = ReportsForPhones(store, phones) { now }

    @Test
    fun aCodeWaitsForEveryPairedPhone() {
        val kept = reports.keep(CODE)

        assertEquals(listOf(pixel, galaxy), kept)
        assertEquals(listOf(CODE), reports.waitingFor("phone-1").map { it.code })
        assertEquals(listOf(CODE), reports.waitingFor("phone-2").map { it.code })
    }

    @Test
    fun withNoPairedPhoneNothingIsKept() {
        phones.phones = emptyList()

        assertTrue(reports.keep(CODE).isEmpty())
        assertTrue(store.reports.isEmpty())
    }

    @Test
    fun aPhoneThatCollectedACodeDoesNotGetItAgain() {
        reports.keep(CODE)

        reports.collected("phone-1", listOf(CODE))

        assertTrue(reports.waitingFor("phone-1").isEmpty())
        assertEquals(listOf(CODE), reports.waitingFor("phone-2").map { it.code })
    }

    @Test
    fun aCodeEveryPhoneCollectedIsDropped() {
        reports.keep(CODE)

        reports.collected("phone-1", listOf(CODE))
        reports.collected("phone-2", listOf(CODE))

        assertTrue(store.reports.isEmpty())
    }

    @Test
    fun aPhoneRemovedFromPairedPhonesGetsNothing() {
        reports.keep(CODE)
        phones.phones = listOf(galaxy)

        assertTrue(reports.waitingFor("phone-1").isEmpty())
    }

    @Test
    fun aPhonePairedLaterDoesNotGetOlderCodes() {
        phones.phones = listOf(pixel)
        reports.keep(CODE)
        phones.phones = listOf(pixel, galaxy)

        assertTrue(reports.waitingFor("phone-2").isEmpty())
    }

    @Test
    fun aCodeWaitsSevenDays() {
        reports.keep(CODE)

        now += 7 * DAY - 1
        assertEquals(1, reports.waitingFor("phone-1").size)
        now += 1
        assertTrue(reports.waitingFor("phone-1").isEmpty())
    }

    @Test
    fun aClockThatWentBackKeepsTheCode() {
        reports.keep(CODE)

        now -= DAY

        assertEquals(1, reports.waitingFor("phone-1").size)
    }

    @Test
    fun atMostTenCodesWaitAndTheOldestGoesFirst() {
        val codes = (0 until 11).map { "SN-ABCD$it" }
        codes.forEach { reports.keep(it) }

        assertEquals(codes.drop(1), reports.waitingFor("phone-1").map { it.code })
    }

    @Test
    fun keepingTheSameCodeAgainDoesNotDuplicateIt() {
        reports.keep(CODE)
        reports.keep(CODE)

        assertEquals(1, reports.waitingFor("phone-1").size)
    }

    private class MemoryPhones(
        var phones: List<PairedPhone>,
    ) : PairedPhoneStore {
        override fun readPhones() = phones

        override fun savePhones(phones: List<PairedPhone>) {
            this.phones = phones
        }

        override fun updatePhones(change: (List<PairedPhone>) -> List<PairedPhone>) {
            phones = change(phones)
        }
    }

    private class MemoryWaiting : WaitingReportStore {
        var reports: List<WaitingReport> = emptyList()

        override fun update(change: (List<WaitingReport>) -> List<WaitingReport>): List<WaitingReport> {
            reports = change(reports)
            return reports
        }
    }

    private companion object {
        const val CODE = "SN-4K7QX"
        const val DAY = 24 * 60 * 60L
    }
}

class ReportsFromTvsTest {
    private fun report(code: String) = ReportFromTv(code, 5, "tv-1", "Living room")

    @Test
    fun theSameCodeIsKeptOnce() {
        val kept = listOf(report("SN-AAAAA")).withAdded(listOf(report("SN-AAAAA"), report("SN-BBBBB")))

        assertEquals(listOf("SN-AAAAA", "SN-BBBBB"), kept.map { it.code })
    }

    @Test
    fun onlyTheNewestTwentyAreKept() {
        val kept = emptyList<ReportFromTv>().withAdded((1..25).map { report("SN-$it") })

        assertEquals((6..25).map { "SN-$it" }, kept.map { it.code })
    }
}
