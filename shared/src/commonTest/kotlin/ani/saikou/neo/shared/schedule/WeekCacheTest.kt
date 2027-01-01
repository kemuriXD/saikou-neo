package ani.saikou.neo.shared.schedule

import ani.saikou.neo.shared.catalogue.AnimeScheduleError
import ani.saikou.neo.shared.catalogue.AnimeScheduleResult
import ani.saikou.neo.shared.settings.WeekStart
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class WeekCacheTest {
    private var now = Instant.parse("2026-11-18T12:00:00Z")
    private var answer: AnimeScheduleResult = AnimeScheduleResult.Success(emptyList())
    private val asked = mutableListOf<String>()
    private val firstDays = mutableListOf<Long>()
    private val cache =
        WeekCache(
            fetch = { zone, first ->
                asked += zone.id
                firstDays += first
                answer
            },
            keep = { it is AnimeScheduleResult.Success },
            now = { now },
        )

    @Test
    fun theWeekIsKeptForFifteenMinutes() =
        runTest {
            cache.week(TestZone(0))
            now += 14.minutes
            cache.week(TestZone(0))
            assertEquals(1, asked.size)

            now += 2.minutes
            cache.week(TestZone(0))
            assertEquals(2, asked.size)
        }

    @Test
    fun aNewWeekIsFetchedEvenWithinFifteenMinutes() =
        runTest {
            now = Instant.parse("2026-11-22T23:55:00Z")
            cache.week(TestZone(0))
            now = Instant.parse("2026-11-23T00:05:00Z")
            cache.week(TestZone(0))

            assertEquals(2, asked.size)
        }

    @Test
    fun aFailureIsNotKept() =
        runTest {
            answer = AnimeScheduleResult.Failure(AnimeScheduleError.Network(null))
            cache.week(TestZone(0))
            answer = AnimeScheduleResult.Success(emptyList())

            assertEquals(AnimeScheduleResult.Success(emptyList()), cache.week(TestZone(0)))
            assertEquals(2, asked.size)
        }

    @Test
    fun aFetchIsToldWhichWeekItIs() =
        runTest {
            cache.week(TestZone(0))

            // Monday 16 November 2026, in days since 1 January 1970.
            assertEquals(listOf(20_773L), firstDays)
        }

    @Test
    fun startingWeeksOnAnotherDayIsAnotherWeek() =
        runTest {
            cache.week(TestZone(0))
            cache.week(TestZone(0), WeekStart.SUNDAY)

            assertEquals(listOf(20_773L, 20_772L), firstDays)
        }

    @Test
    fun theWeekIsAskedForInTheDevicesZone() =
        runTest {
            cache.week(TestZone(9))

            assertEquals(listOf("Test/Zone"), asked)
        }
}
