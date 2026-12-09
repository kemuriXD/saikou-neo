package ani.saikou.neo.shared.account

import ani.saikou.neo.shared.catalogue.AniListError
import ani.saikou.neo.shared.catalogue.AniListResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

// Changes waiting for MyAnimeList through an outage (ADR 0090, #784 to #786).
@OptIn(ExperimentalCoroutinesApi::class)
class MalOutageTest {
    private val today = ListDate(2026, 12, 6)
    private val me = MalSignedIn(7, "mal-token")

    private class Client : MalListClient {
        var failWith: AniListError? = null
        var failFor = mapOf<Int, AniListError>()
        var gate: CompletableDeferred<Unit>? = null
        val saved = mutableListOf<Pair<Int, ProgressUpdate>>()
        var requests = 0
        var budget: RequestBudget? = null

        private fun count(): AniListResult.Failure? {
            requests++
            budget?.record()
            return failWith?.let { AniListResult.Failure(it) }
        }

        override suspend fun show(
            token: String,
            malId: Int,
        ): AniListResult<ShowEntry> {
            gate?.await()
            count()?.let { return it }
            failFor[malId]?.let { return AniListResult.Failure(it) }
            return AniListResult.Success(ShowEntry(12, ListEntry(ListStatus.WATCHING, 3, hasStartDate = true)))
        }

        override suspend fun save(
            token: String,
            malId: Int,
            update: ProgressUpdate,
        ): AniListResult<Unit> {
            count()?.let { return it }
            saved += malId to update
            return AniListResult.Success(Unit)
        }

        override suspend fun restore(
            token: String,
            malId: Int,
            entry: ListEntry,
        ): AniListResult<Unit> = count() ?: AniListResult.Success(Unit)

        override suspend fun remove(
            token: String,
            malId: Int,
        ): AniListResult<Unit> = count() ?: AniListResult.Success(Unit)
    }

    private class Queue : MalQueue {
        val items = linkedMapOf<Int, MalPending>()

        override suspend fun all() = items.values.toList()

        override suspend fun put(pending: MalPending) {
            items[pending.animeId] = pending
        }

        override suspend fun remove(animeId: Int) {
            items.remove(animeId)
        }
    }

    private class Ids : MalIds {
        override suspend fun malId(animeId: Int): Int? = animeId + 1000

        override suspend fun remember(
            animeId: Int,
            malId: Int,
        ) = Unit
    }

    private fun TestScope.mirror(
        client: Client,
        queue: Queue,
        budget: RequestBudget? = null,
    ) = MalMirror(
        backgroundScope,
        { me },
        client,
        queue,
        Ids(),
        today = { today },
        health = ServiceHealth { testScheduler.currentTime },
        budget = budget,
        now = { 1_800_000_000 + testScheduler.currentTime / 1000 },
        nowMillis = { testScheduler.currentTime },
        random = { 0.5 },
    )

    @Test
    fun changesWaitThroughAnOutageAndGoOldestFirstOnTheirOwn() =
        runTest {
            val client = Client()
            val queue = Queue()
            val mirror = mirror(client, queue)
            client.failWith = AniListError.Network("offline")

            mirror.changed(103, MalChange.Watched(4))
            advanceTimeBy(5.seconds)
            mirror.changed(101, MalChange.Watched(4))
            runCurrent()
            assertEquals(2, queue.items.size)

            client.failWith = null
            advanceTimeBy(3.minutes)
            runCurrent()

            assertEquals(listOf(1103, 1101), client.saved.map { it.first })
            assertTrue(queue.items.isEmpty())
        }

    @Test
    fun whileDownItAsksOneCheapQuestionNotTheWholeQueue() =
        runTest {
            val client = Client()
            val mirror = mirror(client, Queue())
            client.failWith = AniListError.Http(503)
            for (id in 101..110) mirror.changed(id, MalChange.Watched(4))
            runCurrent()

            advanceTimeBy(20.minutes)
            runCurrent()

            // A read to find out, then one read about every backoff, never one for each show.
            assertTrue(client.requests < 15, "requests ${client.requests}")
        }

    @Test
    fun oneNoticeNamesMyAnimeListAndTheCountWhenItIsBack() =
        runTest {
            val client = Client()
            val mirror = mirror(client, Queue())
            val notices = mutableListOf<NoticeChange.CatchingUp>()
            backgroundScope.launch { mirror.catchUps.collect { notices += it } }
            runCurrent()
            client.failWith = AniListError.Http(403)
            mirror.changed(101, MalChange.Watched(4))
            mirror.changed(102, MalChange.Watched(4))
            runCurrent()

            client.failWith = null
            advanceTimeBy(3.minutes)
            runCurrent()

            assertEquals(listOf(NoticeChange.CatchingUp(Service.MYANIMELIST, 2)), notices)
            assertEquals(2, client.saved.size)
        }

    @Test
    fun sendingKeepsToTheBudgetAndBacksOffOnATooManyRequestsAnswer() =
        runTest {
            val client = Client()
            val queue = Queue()
            val budget = RequestBudget(limit = 4, now = { testScheduler.currentTime })
            client.budget = budget
            val mirror = mirror(client, queue, budget)
            for (id in 101..106) mirror.changed(id, MalChange.Watched(4))
            runCurrent()
            assertTrue(client.saved.size <= 3, "saved ${client.saved.size}")

            advanceTimeBy(10.minutes)
            runCurrent()
            assertEquals(6, client.saved.size)

            client.failWith = AniListError.RateLimited(90.seconds)
            mirror.changed(107, MalChange.Watched(4))
            runCurrent()
            val asked = client.requests
            advanceTimeBy(60.seconds)
            runCurrent()
            assertEquals(asked, client.requests)
        }

    @Test
    fun aChangeMadeWhileAnotherIsBeingSentIsKeptAtOnce() =
        runTest {
            val client = Client()
            val queue = Queue()
            val mirror = mirror(client, queue)
            val gate = CompletableDeferred<Unit>()
            client.gate = gate
            mirror.changed(101, MalChange.Watched(4))
            runCurrent()

            // The first send hangs, as one would through a slow outage. The next change is on disk anyway.
            mirror.changed(102, MalChange.Watched(2))
            runCurrent()
            assertTrue(queue.items.containsKey(102))

            gate.complete(Unit)
            advanceTimeBy(3.minutes)
            runCurrent()
            assertTrue(queue.items.isEmpty())
        }

    @Test
    fun aShowMyAnimeListWontReadDoesNotKeepTheRestWaiting() =
        runTest {
            val client = Client()
            val queue = Queue()
            val mirror = mirror(client, queue)
            client.failWith = AniListError.Network("offline")
            mirror.changed(101, MalChange.Watched(4))
            advanceTimeBy(5.seconds)
            mirror.changed(102, MalChange.Watched(5))
            advanceTimeBy(1.minutes)
            runCurrent()

            // Back, but it no longer knows the oldest show, the one its cheap question asks about.
            client.failWith = null
            client.failFor = mapOf(1101 to AniListError.Http(404))
            advanceTimeBy(3.minutes)
            runCurrent()

            assertEquals(listOf(1102), client.saved.map { it.first })
        }
}
