package ani.saikou.neo.shared.schedule

import ani.saikou.neo.shared.account.AniListAccountClient
import ani.saikou.neo.shared.account.SignedInAccount
import ani.saikou.neo.shared.account.WatchListShow
import ani.saikou.neo.shared.catalogue.AiringEpisode
import ani.saikou.neo.shared.catalogue.AniListClient
import ani.saikou.neo.shared.catalogue.AniListResult
import ani.saikou.neo.shared.catalogue.AnimeScheduleClient
import ani.saikou.neo.shared.catalogue.AnimeScheduleResult
import ani.saikou.neo.shared.catalogue.ShowLookup
import ani.saikou.neo.shared.catalogue.ShowMatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** Where Schedule gets its week, your list and show matches. */
public interface ScheduleSource {
    /** This week's timetable in [zone]. */
    public suspend fun week(zone: ScheduleZone): AnimeScheduleResult

    public suspend fun watchList(account: SignedInAccount): AniListResult<List<WatchListShow>>

    /** AnimeSchedule.net's route for an AniList show. Only for list shows AniList says are airing. */
    public suspend fun routeFor(aniListId: Int): ShowLookup<String>

    public suspend fun aniListIdFor(route: String): ShowLookup<Int>

    /** What AniList says airs this week in [zone], with each show's titles, so rows can use them. */
    public suspend fun airing(zone: ScheduleZone): AniListResult<List<AiringEpisode>>

    /** The AniList id saved for [route] by an earlier lookup, without asking AnimeSchedule. Blocks. */
    public fun savedAniListId(route: String): Int?
}

/** The real [ScheduleSource] (ADR 0041). The app keeps one, so the week it fetched lasts while Schedule is closed. */
public class AnimeScheduleSource(
    client: AnimeScheduleClient,
    private val matcher: ShowMatcher,
    private val account: AniListAccountClient,
    aniList: AniListClient,
) : ScheduleSource {
    private val weeks =
        WeekCache(fetch = { zone, _ -> client.week(zone.id) }, keep = { it is AnimeScheduleResult.Success }, now = { Clock.System.now() })

    private val airings =
        WeekCache(
            fetch = { zone, monday -> airingWindow(monday, zone).let { (from, to) -> aniList.airing(from, to) } },
            keep = { it is AniListResult.Success },
            now = { Clock.System.now() },
        )

    override suspend fun week(zone: ScheduleZone): AnimeScheduleResult = weeks.week(zone)

    override suspend fun airing(zone: ScheduleZone): AniListResult<List<AiringEpisode>> = airings.week(zone)

    override fun savedAniListId(route: String): Int? = matcher.savedAniListId(route)

    override suspend fun watchList(account: SignedInAccount): AniListResult<List<WatchListShow>> =
        this.account.watchList(account.token, account.profile.id)

    override suspend fun routeFor(aniListId: Int): ShowLookup<String> = matcher.routeFor(aniListId)

    override suspend fun aniListIdFor(route: String): ShowLookup<Int> = matcher.aniListIdFor(route)
}

/**
 * Keeps a fetched week for 15 minutes, as long as it's still the same week. Only answers [keep] accepts are kept, so
 * failures aren't. [fetch] is told the Monday of the week, in days since 1 January 1970 in the zone.
 */
internal class WeekCache<T : Any>(
    private val fetch: suspend (zone: ScheduleZone, monday: Long) -> T,
    private val keep: (T) -> Boolean,
    private val now: () -> Instant,
) {
    private class Kept<T>(
        val zone: String,
        val week: Long,
        val fetchedAt: Instant,
        val result: T,
    )

    private val lock = Mutex()
    private var kept: Kept<T>? = null

    suspend fun week(zone: ScheduleZone): T =
        lock.withLock {
            val at = now()
            val week = weekOf(at, zone)
            kept
                ?.takeIf { it.zone == zone.id && it.week == week && at - it.fetchedAt < KEEP_FOR }
                ?.let { return@withLock it.result }
            fetch(zone, week).also { if (keep(it)) kept = Kept(zone.id, week, at, it) }
        }

    private companion object {
        val KEEP_FOR = 15.minutes
    }
}
