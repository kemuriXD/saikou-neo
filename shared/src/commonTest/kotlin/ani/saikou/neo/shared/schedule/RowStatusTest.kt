package ani.saikou.neo.shared.schedule

import ani.saikou.neo.shared.catalogue.AirType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class RowStatusTest {
    // Tuesday 8 December 2026, 14:41 in a zone an hour ahead of UTC.
    private val now = Instant.parse("2026-12-08T13:41:00Z")
    private val zone = TestZone(1)

    private fun row(
        at: String,
        dubAt: String? = null,
        delayed: Boolean = false,
        release: AirType = AirType.SUB,
    ) = ScheduleRow("show", "Show", null, 10, release, Instant.parse(at), dubAt?.let(Instant::parse), delayed)

    @Test
    fun aSubLaterTodayWithItsDubTodayIsBothToday() {
        val status = row("2026-12-08T14:30:00Z", dubAt = "2026-12-08T20:00:00Z").status(now, zone)

        assertEquals(AirsWhen.Today, status.release)
        assertEquals(AirsWhen.Today, status.dub)
        assertTrue(status.sameDay)
        assertEquals(49.minutes, status.left)
        assertFalse(status.outNow)
    }

    @Test
    fun aDubAfterMidnightInTheZoneIsTomorrow() {
        // 23:30 UTC is 00:30 on Wednesday in the zone.
        val status = row("2026-12-08T14:30:00Z", dubAt = "2026-12-08T23:30:00Z").status(now, zone)

        assertEquals(AirsWhen.Tomorrow, status.dub)
        assertFalse(status.sameDay)
    }

    @Test
    fun aLaterDayIsNamedByItsTime() {
        val friday = "2026-12-11T15:00:00Z"
        val status = row("2026-12-10T15:00:00Z", dubAt = friday).status(now, zone)

        assertEquals(AirsWhen.On(Instant.parse("2026-12-10T15:00:00Z")), status.release)
        assertEquals(AirsWhen.On(Instant.parse(friday)), status.dub)
        assertFalse(status.sameDay)
        assertNull(status.left)
    }

    @Test
    fun aSubAndDubOnTheSameLaterDayAreTheSameDay() {
        val status = row("2026-12-10T12:00:00Z", dubAt = "2026-12-10T18:00:00Z").status(now, zone)

        assertTrue(status.sameDay)
    }

    @Test
    fun anAiredSubIsOutNowAndItsDubCanBeOutToo() {
        assertEquals(AirsWhen.OutNow, row("2026-12-08T09:00:00Z").status(now, zone).release)
        val both = row("2026-12-08T09:00:00Z", dubAt = "2026-12-08T12:00:00Z").status(now, zone)
        assertEquals(AirsWhen.OutNow, both.dub)
        assertTrue(both.outNow)
    }

    @Test
    fun aDelayedEpisodePastItsOldTimeIsNeverOutNow() {
        val status = row("2026-12-08T09:00:00Z", delayed = true).status(now, zone)

        assertFalse(status.outNow)
        assertNull(status.release)
        assertNull(status.left)
        assertTrue(status.delayed)
    }

    @Test
    fun aDubAlreadyOutIsNotTheSameDayAsASubStillToCome() {
        val status = row("2026-12-08T14:30:00Z", dubAt = "2026-12-08T12:00:00Z").status(now, zone)

        assertEquals(AirsWhen.OutNow, status.dub)
        assertFalse(status.sameDay)
    }

    @Test
    fun aDubRowHasNoSeparateDub() {
        val status = row("2026-12-08T14:30:00Z", dubAt = "2026-12-08T20:00:00Z", release = AirType.DUB).status(now, zone)

        assertNull(status.dub)
    }
}
