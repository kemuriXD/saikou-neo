package ani.saikou.neo.shared.schedule

import ani.saikou.neo.shared.catalogue.AirDate
import ani.saikou.neo.shared.catalogue.AirType
import ani.saikou.neo.shared.catalogue.AiringStatus
import ani.saikou.neo.shared.catalogue.IsoWeek
import ani.saikou.neo.shared.catalogue.TimetableEpisode
import ani.saikou.neo.shared.settings.ScheduleSettings
import ani.saikou.neo.shared.settings.WeekStart
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/** The device's time zone. Each time uses the offset in force then, so a clock change mid-week lands on the right day. */
public interface ScheduleZone {
    /** Its IANA id, such as `Europe/London`. */
    public val id: String

    public fun offsetSecondsAt(instant: Instant): Int
}

/** One episode on Schedule. */
public data class ScheduleRow(
    /** AnimeSchedule.net's id for the show. */
    val route: String,
    val title: String,
    val imageUrl: String?,
    val episodeNumber: Int?,
    /** [AirType.SUB] or [AirType.RAW] for an episode's row, or [AirType.DUB] for a dub with a row of its own. */
    val release: AirType,
    val airsAt: Instant,
    /** When the dub of this episode airs this week, or null when it doesn't. */
    val dubAt: Instant?,
    val delayed: Boolean,
)

/** One day of the week and its rows, in air-time order. */
public data class ScheduleDay(
    val date: AirDate,
    val rows: List<ScheduleRow>,
)

/**
 * Where this day's list starts at [now]: the next episode to air, or the last one once they've all aired. Null when the
 * day has none.
 */
public fun ScheduleDay.nowIndex(now: Instant): Int? =
    if (rows.isEmpty()) null else rows.indexOfFirst { it.airsAt > now }.takeIf { it >= 0 } ?: rows.lastIndex

/** The next episode of this week to air after [now], or null when there are no more. A delayed one has no time yet. */
public fun List<ScheduleDay>.nextEpisode(now: Instant): ScheduleRow? =
    flatMap { it.rows }.filter { it.airsAt > now && !it.delayed }.minByOrNull { it.airsAt }

/** Whether a time has come yet. */
public sealed interface Countdown {
    public data object Out : Countdown

    public data class In(
        val left: Duration,
    ) : Countdown
}

/** Whether [at] has come by [now]. Work it out again as the clock moves; nothing needs fetching. */
public fun countdown(
    at: Instant,
    now: Instant,
): Countdown = if (at <= now) Countdown.Out else Countdown.In(at - now)

/** When a release comes, as a Schedule row says it. */
public sealed interface AirsWhen {
    public data object OutNow : AirsWhen

    public data object Today : AirsWhen

    public data object Tomorrow : AirsWhen

    /** A later day, named by its weekday. */
    public data class On(
        val at: Instant,
    ) : AirsWhen
}

/**
 * What a Schedule row says at a moment: when its [release] comes, null while it's [delayed], and when its [dub] comes, if
 * it has one. [sameDay] is whether both come the same day. [left] is the time to go, under a day ahead.
 */
public data class RowStatus(
    val release: AirsWhen?,
    val dub: AirsWhen?,
    val sameDay: Boolean,
    val left: Duration?,
    val delayed: Boolean,
) {
    /** Out now. A delayed episode isn't, even past its old time. */
    val outNow: Boolean get() = release == AirsWhen.OutNow
}

/** What this row says at [now], with days in [zone]. */
public fun ScheduleRow.status(
    now: Instant,
    zone: ScheduleZone,
): RowStatus {
    val today = localDay(now, zone)

    fun whenOf(at: Instant): AirsWhen =
        when {
            at <= now -> AirsWhen.OutNow
            localDay(at, zone) == today -> AirsWhen.Today
            localDay(at, zone) == today + 1 -> AirsWhen.Tomorrow
            else -> AirsWhen.On(at)
        }
    val dub = dubAt?.takeIf { release != AirType.DUB }
    val left = (countdown(airsAt, now) as? Countdown.In)?.left?.takeIf { it < 1.days && !delayed }
    return RowStatus(
        release = if (delayed) null else whenOf(airsAt),
        dub = dub?.let(::whenOf),
        // Both still to come. A dub already out is said as out now, not as the sub's day.
        sameDay = dub != null && dub > now && !delayed && localDay(dub, zone) == localDay(airsAt, zone),
        left = left,
        delayed = delayed,
    )
}

/**
 * One row per episode, in air-time order. A row has the sub time, or the raw time when there's no sub. A dub of the same
 * episode goes in that row; a dub with no sub or raw this week gets its own row.
 */
internal fun scheduleRows(episodes: List<TimetableEpisode>): List<ScheduleRow> =
    episodes
        .groupBy { it.route to it.episodeNumber }
        .values
        .flatMap { releases ->
            val first = { type: AirType -> releases.filter { it.airType == type }.minByOrNull { it.episodeDate } }
            val dub = first(AirType.DUB)
            val main = first(AirType.SUB) ?: first(AirType.RAW)
            when {
                main != null -> listOf(main.toRow(dubAt = dub?.episodeDate))
                dub != null -> listOf(dub.toRow(dubAt = null))
                else -> emptyList()
            }
        }.sortedWith(compareBy({ it.airsAt }, { it.title }))

private fun TimetableEpisode.toRow(dubAt: Instant?) =
    ScheduleRow(
        route = route,
        // English first, like the rest of the app. A show on your list gets AniList's own title later.
        title = english ?: romaji ?: title ?: route,
        imageUrl = imageUrl,
        episodeNumber = episodeNumber,
        release = airType,
        airsAt = episodeDate,
        dubAt = dubAt,
        delayed = airingStatus == AiringStatus.DELAYED,
    )

/**
 * The episodes [settings] lets through, before they become rows. With raw off a raw release is dropped, so an episode
 * with only a raw goes; with dubs off every dub release is dropped, so dub rows and dub times on rows go too. Donghua
 * follow the Donghua setting rather than the formats, since AnimeSchedule lists them all as ONA.
 */
internal fun List<TimetableEpisode>.shownWith(settings: ScheduleSettings): List<TimetableEpisode> =
    filter { episode ->
        when {
            episode.airType == AirType.RAW && !settings.rawEpisodes -> false
            episode.airType == AirType.DUB && !settings.dubs -> false
            episode.donghua && !settings.chineseAnimation -> false
            !episode.donghua && episode.format != null && episode.format !in settings.formats -> false
            else -> settings.shortEpisodes || (episode.lengthMinutes ?: Int.MAX_VALUE) >= ScheduleSettings.SHORT_EPISODE_MINUTES
        }
    }

/** The seven days of the week [now] is in, and which of them is today. */
internal data class Week(
    val days: List<ScheduleDay>,
    val today: Int,
)

/** Puts [rows] on the days of this week in [zone], which starts on [start]. Rows from another week are left out. */
internal fun scheduleWeek(
    rows: List<ScheduleRow>,
    zone: ScheduleZone,
    now: Instant,
    start: WeekStart = WeekStart.MONDAY,
): Week {
    val today = localDay(now, zone)
    val first = firstDayOf(today, start)
    val byDay = rows.groupBy { localDay(it.airsAt, zone) }
    val days = (0 until DAYS_IN_WEEK).map { ScheduleDay(AirDate.at((first + it) * SECONDS_PER_DAY, 0), byDay[first + it].orEmpty()) }
    return Week(days, (today - first).toInt())
}

/** The first day of the week [now] is in, when weeks start on [start], as days since 1 January 1970 in [zone]. */
internal fun weekOf(
    now: Instant,
    zone: ScheduleZone,
    start: WeekStart = WeekStart.MONDAY,
): Long = firstDayOf(localDay(now, zone), start)

/**
 * The times, in epoch seconds, to ask AniList for the airings of the week starting [first] in [zone]. It starts a day
 * early, since an episode subbed on that day may have aired in Japan the day before.
 */
internal fun airingWindow(
    first: Long,
    zone: ScheduleZone,
): Pair<Long, Long> {
    fun startOf(day: Long): Long = (day * SECONDS_PER_DAY).let { it - zone.offsetSecondsAt(Instant.fromEpochSeconds(it)) }
    return startOf(first - 1) to startOf(first + DAYS_IN_WEEK)
}

internal fun localDay(
    instant: Instant,
    zone: ScheduleZone,
): Long = (instant.epochSeconds + zone.offsetSecondsAt(instant)).floorDiv(SECONDS_PER_DAY)

/** The number of the Monday to Sunday week [day] is in, in the year its Thursday is in. */
internal fun isoWeek(day: Long): IsoWeek {
    val year = { thursday: Long -> AirDate.at(thursday * SECONDS_PER_DAY, 0).year }
    val thursday = firstDayOf(day, WeekStart.MONDAY) + 3
    // Week 1 has the year's first Thursday, so the number is how many there have been.
    return IsoWeek(year(thursday), generateSequence(thursday) { it - DAYS_IN_WEEK }.takeWhile { year(it) == year(thursday) }.count())
}

// 1 January 1970 was a Thursday, three days after a Monday and four after a Sunday.
private fun firstDayOf(
    day: Long,
    start: WeekStart,
): Long = day - (day + if (start == WeekStart.MONDAY) 3 else 4).mod(DAYS_IN_WEEK.toLong())

private const val SECONDS_PER_DAY = 86_400L
internal const val DAYS_IN_WEEK = 7
