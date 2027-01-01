package ani.saikou.neo.shared.schedule

import ani.saikou.neo.shared.catalogue.AirDate
import ani.saikou.neo.shared.catalogue.AirType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

class NextEpisodeTest {
    private val now = Instant.fromEpochSeconds(1_792_972_800)

    private fun row(
        route: String,
        hours: Int,
        delayed: Boolean = false,
    ) = ScheduleRow(route, route, imageUrl = null, episodeNumber = 1, AirType.SUB, now + hours.hours, dubAt = null, delayed)

    private fun week(vararg rows: ScheduleRow) = rows.mapIndexed { day, row -> ScheduleDay(AirDate(2026, 10, 26 + day), listOf(row)) }

    @Test
    fun isTheFirstStillToAir() {
        assertEquals("soon", week(row("aired", -2), row("soon", 20), row("later", 48)).nextEpisode(now)?.route)
    }

    @Test
    fun skipsADelayedOne() {
        assertEquals("later", week(row("delayed", 20, delayed = true), row("later", 48)).nextEpisode(now)?.route)
    }

    @Test
    fun isNoneOnceTheWeekHasAired() {
        assertNull(week(row("aired", -2)).nextEpisode(now))
    }
}
