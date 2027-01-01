package ani.saikou.neo.shared.schedule

import ani.saikou.neo.shared.catalogue.AirDate
import ani.saikou.neo.shared.catalogue.AirType
import ani.saikou.neo.shared.catalogue.AiringStatus
import ani.saikou.neo.shared.catalogue.AnimeScheduleError
import ani.saikou.neo.shared.catalogue.AnimeScheduleResult
import ani.saikou.neo.shared.catalogue.IsoWeek
import ani.saikou.neo.shared.catalogue.ShowFormat
import ani.saikou.neo.shared.catalogue.TimetableEpisode
import ani.saikou.neo.shared.settings.WeekStart
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

internal fun episode(
    route: String,
    number: Int?,
    type: AirType,
    at: String,
    status: AiringStatus = AiringStatus.UNAIRED,
    format: ShowFormat? = ShowFormat.TV,
    lengthMinutes: Int? = 24,
    donghua: Boolean = false,
    title: String? = route.replaceFirstChar { it.uppercase() },
    romaji: String? = null,
    english: String? = null,
): TimetableEpisode =
    TimetableEpisode(
        route = route,
        title = title,
        romaji = romaji,
        english = english,
        episodeNumber = number,
        airType = type,
        episodeDate = Instant.parse(at),
        delayedFrom = null,
        delayedUntil = null,
        airingStatus = status,
        donghua = donghua,
        format = format,
        lengthMinutes = lengthMinutes,
        imageUrl = null,
    )

/** A zone [offsetHours] ahead of UTC, or [laterOffsetHours] from [changesAt] on, like a clock change. */
internal class TestZone(
    private val offsetHours: Int,
    private val laterOffsetHours: Int = offsetHours,
    private val changesAt: Instant = Instant.DISTANT_FUTURE,
) : ScheduleZone {
    override val id: String = "Test/Zone"

    override fun offsetSecondsAt(instant: Instant): Int = (if (instant < changesAt) offsetHours else laterOffsetHours) * 3_600
}

class ScheduleWeekTest {
    @Test
    fun aRowPrefersTheEnglishTitleThenRomajiLikeTheRestOfTheApp() {
        val rows =
            scheduleRows(
                listOf(
                    episode(
                        "frieren",
                        5,
                        AirType.SUB,
                        "2026-11-18T15:00:00Z",
                        title = "SOUSOU NO FRIEREN",
                        romaji = "Sousou no Frieren",
                        english = "Frieren: Beyond Journey's End",
                    ),
                    episode("psyren", 2, AirType.SUB, "2026-11-18T16:00:00Z", title = "PSYREN", romaji = "Psyren"),
                    episode("kaiju", 3, AirType.SUB, "2026-11-18T17:00:00Z", title = "Kaiju No. 8"),
                ),
            )

        assertEquals(listOf("Frieren: Beyond Journey's End", "Psyren", "Kaiju No. 8"), rows.map { it.title })
    }

    @Test
    fun aRowUsesTheSubTimeAndShowsTheSameEpisodesDub() {
        val rows =
            scheduleRows(
                listOf(
                    episode("frieren", 5, AirType.RAW, "2026-11-18T14:00:00Z"),
                    episode("frieren", 5, AirType.SUB, "2026-11-18T15:30:00Z"),
                    episode("frieren", 5, AirType.DUB, "2026-11-21T18:00:00Z"),
                ),
            )

        assertEquals(1, rows.size)
        val row = rows.single()
        assertEquals(AirType.SUB, row.release)
        assertEquals(Instant.parse("2026-11-18T15:30:00Z"), row.airsAt)
        assertEquals(Instant.parse("2026-11-21T18:00:00Z"), row.dubAt)
        assertEquals(5, row.episodeNumber)
    }

    @Test
    fun aRowWithoutASubUsesTheRawTime() {
        val row = scheduleRows(listOf(episode("psyren", 2, AirType.RAW, "2026-11-17T10:00:00Z"))).single()

        assertEquals(AirType.RAW, row.release)
        assertEquals(Instant.parse("2026-11-17T10:00:00Z"), row.airsAt)
        assertEquals(null, row.dubAt)
    }

    @Test
    fun aDubOfAnotherEpisodeGetsItsOwnRow() {
        val rows =
            scheduleRows(
                listOf(
                    episode("frieren", 5, AirType.SUB, "2026-11-18T15:30:00Z"),
                    episode("frieren", 2, AirType.DUB, "2026-11-19T18:00:00Z"),
                ),
            )

        assertEquals(listOf(AirType.SUB to 5, AirType.DUB to 2), rows.map { it.release to it.episodeNumber })
        assertEquals(null, rows[0].dubAt)
    }

    @Test
    fun rowsAreInAirTimeOrder() {
        val rows =
            scheduleRows(
                listOf(
                    episode("late", 1, AirType.SUB, "2026-11-18T20:00:00Z"),
                    episode("early", 1, AirType.SUB, "2026-11-18T08:00:00Z"),
                    episode("noon", 1, AirType.RAW, "2026-11-18T12:00:00Z"),
                ),
            )

        assertEquals(listOf("early", "noon", "late"), rows.map { it.route })
    }

    @Test
    fun aDelayedEpisodeSaysSo() {
        val row = scheduleRows(listOf(episode("x", 1, AirType.SUB, "2026-11-18T08:00:00Z", AiringStatus.DELAYED))).single()

        assertEquals(true, row.delayed)
    }

    @Test
    fun theWeekRunsMondayToSundayInTheZoneAndStartsOnToday() {
        // Wednesday 18 November, 15:30 UTC is already Thursday the 19th in UTC+9.
        val now = Instant.parse("2026-11-18T15:30:00Z")
        val zone = TestZone(9)
        val rows =
            scheduleRows(
                listOf(
                    episode("monday", 1, AirType.SUB, "2026-11-16T01:00:00Z"),
                    // Sunday 15th 20:00 UTC is Monday 16th 05:00 in UTC+9.
                    episode("sunday-utc", 1, AirType.SUB, "2026-11-15T20:00:00Z"),
                    episode("sunday", 1, AirType.SUB, "2026-11-22T12:00:00Z"),
                ),
            )

        val week = scheduleWeek(rows, zone, now)

        assertEquals((16..22).map { AirDate(2026, 11, it) }, week.days.map { it.date })
        assertEquals(3, week.today)
        assertEquals(listOf("sunday-utc", "monday"), week.days[0].rows.map { it.route })
        assertEquals(listOf("sunday"), week.days[6].rows.map { it.route })
    }

    @Test
    fun aWeekCanRunSundayToSaturday() {
        val rows =
            scheduleRows(
                listOf(
                    episode("sunday", 1, AirType.SUB, "2026-11-15T12:00:00Z"),
                    episode("next-sunday", 1, AirType.SUB, "2026-11-22T12:00:00Z"),
                ),
            )

        val week = scheduleWeek(rows, TestZone(0), Instant.parse("2026-11-18T12:00:00Z"), WeekStart.SUNDAY)
        val onSunday = scheduleWeek(rows, TestZone(0), Instant.parse("2026-11-22T12:00:00Z"), WeekStart.SUNDAY)

        assertEquals((15..21).map { AirDate(2026, 11, it) }, week.days.map { it.date })
        assertEquals(3, week.today)
        assertEquals(listOf("sunday"), week.days.flatMap { day -> day.rows.map { it.route } })
        assertEquals(0, onSunday.today)
        assertEquals(listOf("next-sunday"), onSunday.days[0].rows.map { it.route })
    }

    @Test
    fun eachTimeUsesTheZonesOffsetAtThatTime() {
        // The clock goes back an hour on Wednesday, so a 23:30 show on Thursday is still Thursday.
        val zone = TestZone(1, laterOffsetHours = 0, changesAt = Instant.parse("2026-11-18T00:00:00Z"))
        val rows = scheduleRows(listOf(episode("late", 1, AirType.SUB, "2026-11-19T23:30:00Z")))

        val week = scheduleWeek(rows, zone, Instant.parse("2026-11-17T12:00:00Z"))

        assertEquals(listOf("late"), week.days[3].rows.map { it.route })
    }

    @Test
    fun aRowIsOutOnceItsTimeHasPassed() {
        val at = Instant.parse("2026-11-18T15:30:00Z")

        assertEquals(Countdown.In(2.hours + 30.minutes), countdown(at, now = Instant.parse("2026-11-18T13:00:00Z")))
        assertEquals(Countdown.Out, countdown(at, now = at))
        assertEquals(Countdown.Out, countdown(at, now = at + 1.hours))
    }

    private fun day(vararg times: String) =
        ScheduleDay(
            AirDate(2026, 11, 18),
            times.mapIndexed { index, at ->
                ScheduleRow("show$index", "Show $index", null, 1, AirType.SUB, Instant.parse(at), dubAt = null, delayed = false)
            },
        )

    // Schedule opens at the next episode to air, so the ones just out sit right above it.
    @Test
    fun nowIsTheNextEpisodeToAir() {
        val day = day("2026-11-18T09:00:00Z", "2026-11-18T14:00:00Z", "2026-11-18T20:00:00Z")

        assertEquals(1, day.nowIndex(Instant.parse("2026-11-18T12:00:00Z")))
        assertEquals(0, day.nowIndex(Instant.parse("2026-11-18T08:00:00Z")))
    }

    // An episode airing this minute has aired.
    @Test
    fun anEpisodeAiringNowCountsAsOut() {
        val day = day("2026-11-18T09:00:00Z", "2026-11-18T14:00:00Z")

        assertEquals(1, day.nowIndex(Instant.parse("2026-11-18T09:00:00Z")))
    }

    @Test
    fun onceEverythingHasAiredNowIsTheLastEpisode() {
        val day = day("2026-11-18T09:00:00Z", "2026-11-18T14:00:00Z")

        assertEquals(1, day.nowIndex(Instant.parse("2026-11-18T23:00:00Z")))
    }

    @Test
    fun anEmptyDayHasNoNow() {
        assertEquals(null, day().nowIndex(Instant.parse("2026-11-18T12:00:00Z")))
    }
}

class AiringWindowTest {
    @Test
    fun theWindowRunsFromTheDayBeforeMondayToTheEndOfSundayInTheZone() {
        // Monday 16 November 2026, nine hours ahead of UTC.
        val (from, to) = airingWindow(first = 20_773, zone = TestZone(9))

        assertEquals(Instant.parse("2026-11-14T15:00:00Z").epochSeconds, from)
        assertEquals(Instant.parse("2026-11-22T15:00:00Z").epochSeconds, to)
    }
}

class TimetableTest {
    private val asked = mutableListOf<IsoWeek?>()

    private suspend fun timetable(
        first: Long,
        answer: (IsoWeek?) -> AnimeScheduleResult,
    ) = timetable(first, TestZone(0)) {
        asked += it
        answer(it)
    }

    private fun airing(vararg times: String) = AnimeScheduleResult.Success(times.map { episode(it, 1, AirType.SUB, it) })

    @Test
    fun aWeekFromMondayIsTheOneAnimeScheduleShowsNow() =
        runTest {
            val answer = airing("2026-11-16T12:00:00Z")

            assertEquals(answer, timetable(20_773) { answer })
            assertEquals(listOf<IsoWeek?>(null), asked)
        }

    @Test
    fun aWeekFromSundayTakesTwoAndLeavesOutTheRest() =
        runTest {
            val episodes =
                timetable(20_772) {
                    if (it == IsoWeek(2026, 46)) {
                        airing("2026-11-14T23:00:00Z", "2026-11-15T00:00:00Z")
                    } else {
                        airing("2026-11-21T23:00:00Z", "2026-11-22T00:00:00Z")
                    }
                }

            assertEquals(listOf<IsoWeek?>(IsoWeek(2026, 46), IsoWeek(2026, 47)), asked)
            assertEquals(airing("2026-11-15T00:00:00Z", "2026-11-21T23:00:00Z"), episodes)
        }

    @Test
    fun aWeekWithHalfMissingFails() =
        runTest {
            val failure = AnimeScheduleResult.Failure(AnimeScheduleError.Network(null))

            assertEquals(failure, timetable(20_772) { if (it == IsoWeek(2026, 46)) airing() else failure })
        }

    // Friday 1 January 2027 is still in the last week of 2026, and the Monday after starts week 1.
    @Test
    fun weeksAreNumberedByTheirThursday() {
        assertEquals(IsoWeek(2026, 53), isoWeek(20_819))
        assertEquals(IsoWeek(2027, 1), isoWeek(20_822))
        assertEquals(IsoWeek(2026, 1), isoWeek(20_454))
    }
}
