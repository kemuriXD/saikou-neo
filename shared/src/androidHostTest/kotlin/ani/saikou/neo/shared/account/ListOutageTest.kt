package ani.saikou.neo.shared.account

import ani.saikou.neo.shared.catalogue.AniListError
import ani.saikou.neo.shared.catalogue.AniListResult
import ani.saikou.neo.shared.catalogue.AnimeTitle
import ani.saikou.neo.shared.library.EditDraft
import ani.saikou.neo.shared.library.LibraryShow
import ani.saikou.neo.shared.library.ScoreFormat
import ani.saikou.neo.shared.settings.Settings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

// List changes made while AniList is down (ADR 0090, #782 to #786), on a fake clock.
@OptIn(ExperimentalCoroutinesApi::class)
class ListOutageTest {
    private val today = ListDate(2026, 11, 20)
    private val me = SignedInAccount(AniListProfile(1, "Kemuri", null), AniListToken("the-token", 2_000_000_000))
    private val watching3 = ListEntry(ListStatus.WATCHING, 3, hasStartDate = true, id = 555)

    private class Client(
        var entry: ShowEntry,
    ) : ProgressClient {
        var down = false
        var limitedFor: Duration? = null

        // Saves that go through before it starts failing.
        var saveBudget: Int? = null
        var failSaveWith: AniListError? = null
        var gate: CompletableDeferred<Unit>? = null
        val saved = mutableListOf<Pair<Int, ProgressUpdate>>()
        val removed = mutableListOf<Int>()
        val restored = mutableListOf<Pair<Int, ListEntry>>()
        var pings = 0
        var requests = 0
        var budget: RequestBudget? = null

        // Every request counts against the budget, as the HTTP layer does.
        private fun count() {
            requests++
            budget?.record()
        }

        private fun failure(): AniListError? =
            when {
                down -> AniListError.Network("offline")
                limitedFor != null -> AniListError.RateLimited(limitedFor!!)
                else -> null
            }

        override suspend fun ping(token: AniListToken): AniListResult<Unit> {
            count()
            pings++
            return failure()?.let { AniListResult.Failure(it) } ?: AniListResult.Success(Unit)
        }

        override suspend fun showEntry(
            token: AniListToken,
            mediaId: Int,
        ): AniListResult<ShowEntry> {
            count()
            gate?.await()
            return failure()?.let { AniListResult.Failure(it) } ?: AniListResult.Success(entry)
        }

        override suspend fun saveProgress(
            token: AniListToken,
            mediaId: Int,
            update: ProgressUpdate,
        ): AniListResult<Unit> {
            count()
            failure()?.let { return AniListResult.Failure(it) }
            failSaveWith?.let { return AniListResult.Failure(it) }
            if (saveBudget != null && saved.size >= saveBudget!!) return AniListResult.Failure(AniListError.RateLimited(1.minutes))
            saved += mediaId to update
            return AniListResult.Success(Unit)
        }

        override suspend fun removeEntry(
            token: AniListToken,
            entryId: Int,
        ): AniListResult<Unit> {
            count()
            failure()?.let { return AniListResult.Failure(it) }
            removed += entryId
            return AniListResult.Success(Unit)
        }

        override suspend fun restoreEntry(
            token: AniListToken,
            mediaId: Int,
            entry: ListEntry,
        ): AniListResult<Unit> {
            count()
            failure()?.let { return AniListResult.Failure(it) }
            restored += mediaId to entry
            return AniListResult.Success(Unit)
        }
    }

    private class Queue : SyncQueue {
        val items = linkedMapOf<Int, AniListPending>()
        var puts = 0

        override suspend fun all() = items.values.toList()

        override suspend fun put(pending: AniListPending) {
            puts++
            items[pending.animeId] = pending
        }

        override suspend fun remove(animeId: Int) {
            items.remove(animeId)
        }
    }

    private class Mirror : ListMirror {
        val changed = mutableListOf<Pair<Int, MalChange>>()

        override fun learned(
            animeId: Int,
            malId: Int?,
        ) = Unit

        override fun changed(
            animeId: Int,
            change: MalChange,
            noticed: Boolean,
        ) {
            changed += animeId to change
        }

        override fun listed(
            animeId: Int,
            private: Boolean,
        ) = Unit

        override fun flush() = Unit

        override fun undo(animeId: Int) = Unit
    }

    private fun TestScope.sync(
        client: Client,
        queue: Queue,
        account: SignedInAccount? = me,
        health: ServiceHealth = ServiceHealth { testScheduler.currentTime },
        budget: RequestBudget? = null,
        mirror: ListMirror? = null,
        settings: Settings = Settings(),
        scope: CoroutineScope = backgroundScope,
        signedIn: () -> SignedInAccount? = { account },
    ) = AniListSync(
        scope,
        signedIn,
        client,
        queue,
        { today },
        now = { 1_800_000_000 + testScheduler.currentTime / 1000 },
        settings = { settings },
        mirror = mirror,
        health = health,
        budget = budget,
        nowMillis = { testScheduler.currentTime },
        random = { 0.5 },
    )

    private fun TestScope.collectNotices(sync: AniListSync): MutableList<ListNotice> {
        val notices = mutableListOf<ListNotice>()
        backgroundScope.launch { sync.notices.collect { notices += it } }
        runCurrent()
        return notices
    }

    private fun show(entry: ListEntry? = watching3) = ShowEntry(12, entry, title = null)

    @Test
    fun aStatusChangeInAnOutageWaitsAndGoesOnceAniListIsBack() =
        runTest {
            val client = Client(show())
            val queue = Queue()
            val sync = sync(client, queue)
            client.down = true

            assertTrue(sync.changeStatus(101, ListStatus.PAUSED, 1))
            runCurrent()
            assertEquals(listOf(MalChange.Status(ListStatus.PAUSED)), queue.all().single().changes)
            assertTrue(client.saved.isEmpty())

            client.down = false
            advanceTimeBy(2.minutes)
            runCurrent()

            assertEquals(listOf(101 to ProgressUpdate(3, ListStatus.PAUSED, null)), client.saved)
            assertTrue(queue.all().isEmpty())
        }

    @Test
    fun theScreenShowsAChangeAsSoonAsItIsMade() =
        runTest {
            val client = Client(show())
            val sync = sync(client, Queue())
            val changes = mutableListOf<ListChange>()
            backgroundScope.launch { sync.changes.collect { changes += it } }
            runCurrent()
            sync.entry(101)
            client.down = true
            // The first failure is how the app finds out, so the entry read before it is what the screen goes on.
            sync.remove(101, 1)
            runCurrent()
            sync.changeStatus(101, ListStatus.DROPPED, 1)
            runCurrent()

            assertEquals(ListChange(101, ListStatus.DROPPED, 1, 0), changes.last().copy(details = null))
            // And the list button reads the same from what waits.
            assertEquals(
                ListStatus.DROPPED,
                sync
                    .entry(101)
                    ?.show
                    ?.entry
                    ?.status,
            )
        }

    @Test
    fun theListButtonStillShowsTheEntryWhileAniListIsDown() =
        runTest {
            val client = Client(show())
            val sync = sync(client, Queue())
            assertEquals(watching3, sync.entry(101)?.show?.entry)
            client.down = true
            sync.changeStatus(101, ListStatus.PAUSED, 1)
            runCurrent()

            assertEquals(watching3.copy(status = ListStatus.PAUSED), sync.entry(101)?.show?.entry)
            // A show never read has nothing to show.
            assertEquals(null, sync.entry(999))
        }

    @Test
    fun aLibraryEditIsKeptWholeAndSentAsOneSave() =
        runTest {
            val client = Client(show())
            val queue = Queue()
            val sync = sync(client, queue)
            client.down = true
            val libraryShow =
                LibraryShow(
                    101,
                    ani.saikou.neo.shared.catalogue
                        .AnimeTitle("R", null, null),
                    null,
                    ListStatus.WATCHING,
                    3,
                    60.0,
                    12,
                    false,
                    null,
                    null,
                    null,
                )
            val draft = EditDraft(libraryShow, ScoreFormat.POINT_100, status = ListStatus.PAUSED, score = 85.0, progress = 8)

            assertTrue(draft.save(sync, userId = 1))
            runCurrent()
            // One write, so a crash part way through can't keep only some of it.
            assertEquals(1, queue.puts)
            assertEquals(
                listOf(MalChange.Status(ListStatus.PAUSED), MalChange.MovedBack(8), MalChange.Scored(85)),
                queue.all().single().changes,
            )

            client.down = false
            advanceTimeBy(2.minutes)
            runCurrent()

            assertEquals(listOf(101 to ProgressUpdate(8, ListStatus.PAUSED, null, score = 85)), client.saved)
        }

    @Test
    fun marksAndMovingBackWaitInTheOrderTheyWereMade() =
        runTest {
            val client = Client(show())
            val queue = Queue()
            val sync = sync(client, queue)
            client.down = true

            assertTrue(sync.markWatched(101, upTo = 9, forUser = 1))
            assertTrue(sync.markUnwatched(101, episode = 8, forUser = 1))
            assertTrue(sync.movedBack(101, 2, forUser = 1))
            runCurrent()
            client.down = false
            advanceTimeBy(2.minutes)
            runCurrent()

            assertEquals(listOf(2), client.saved.map { it.second.progress })
            assertTrue(queue.all().isEmpty())
        }

    @Test
    fun undoOfAChangeAlreadySentWaitsThroughAnOutage() =
        runTest {
            val client = Client(show(watching3.copy(status = ListStatus.PAUSED)))
            val queue = Queue()
            val sync = sync(client, queue)
            val notice = ListNotice(101, 1, null, NoticeChange.Updated(ListStatus.PAUSED, 3, byEpisode = false), watching3)
            client.down = true

            assertTrue(sync.undo(notice))
            runCurrent()
            assertTrue(client.restored.isEmpty())
            assertTrue(
                queue
                    .all()
                    .single()
                    .changes
                    .single() is MalChange.Restored,
            )

            client.down = false
            advanceTimeBy(2.minutes)
            runCurrent()

            assertEquals(listOf(101 to watching3), client.restored)
            assertTrue(queue.all().isEmpty())
        }

    @Test
    fun aWaitingUndoIsDroppedIfAniListWasChangedElsewhereMeanwhile() =
        runTest {
            val client = Client(show(watching3.copy(status = ListStatus.PAUSED, progress = 9)))
            val queue = Queue()
            val sync = sync(client, queue)
            val notice = ListNotice(101, 1, null, NoticeChange.Updated(ListStatus.PAUSED, 3, byEpisode = false), watching3)
            client.down = true
            sync.undo(notice)
            runCurrent()

            client.down = false
            advanceTimeBy(2.minutes)
            runCurrent()

            assertTrue(client.restored.isEmpty())
            assertTrue(queue.all().isEmpty())
        }

    @Test
    fun changesGoOldestFirstWithoutARestart() =
        runTest {
            val client = Client(show())
            val queue = Queue()
            val sync = sync(client, queue)
            client.down = true
            sync.changeStatus(103, ListStatus.PAUSED, 1)
            advanceTimeBy(5.seconds)
            sync.changeStatus(101, ListStatus.DROPPED, 1)
            advanceTimeBy(5.seconds)
            sync.changeStatus(102, ListStatus.PLANNING, 1)
            runCurrent()
            assertEquals(listOf(1_800_000_000L, 1_800_000_005L, 1_800_000_010L), queue.all().map { it.madeAt })

            client.down = false
            advanceTimeBy(2.minutes)
            runCurrent()

            assertEquals(listOf(103, 101, 102), client.saved.map { it.first })
        }

    @Test
    fun whileDownItAsksOneCheapQuestionNotTheWholeQueue() =
        runTest {
            val client = Client(show())
            val sync = sync(client, Queue())
            client.down = true
            for (id in 101..110) sync.changeStatus(id, ListStatus.PAUSED, 1)
            runCurrent()
            val first = client.requests

            advanceTimeBy(20.minutes)
            runCurrent()

            // Only pings since the first try, backing off, never a read for each of the ten shows.
            assertEquals(first + client.pings, client.requests)
            assertTrue(client.pings in 3..12, "pings ${client.pings}")
            assertTrue(first <= 2, "the first try stops at the first failure, $first")
        }

    @Test
    fun theWaitBetweenQuestionsGrowsToAnHalfHour() =
        runTest {
            val client = Client(show())
            val sync = sync(client, Queue())
            client.down = true
            sync.changeStatus(101, ListStatus.PAUSED, 1)
            runCurrent()

            advanceTimeBy(3.minutes)
            runCurrent()
            val early = client.pings
            advanceTimeBy(5.hours)
            runCurrent()

            assertTrue(early in 2..3, "early $early")
            // After the first minutes it asks about every 30 minutes at most: about ten more in five hours.
            assertTrue(client.pings - early in 8..14, "later ${client.pings - early}")
        }

    @Test
    fun aNewChangeOrANetworkChangeAsksAtOnce() =
        runTest {
            val client = Client(show())
            val sync = sync(client, Queue())
            client.down = true
            sync.changeStatus(101, ListStatus.PAUSED, 1)
            advanceTimeBy(10.minutes)
            runCurrent()
            client.down = false

            sync.flush()
            runCurrent()

            assertEquals(1, client.saved.size)
        }

    @Test
    fun theNoticeForAStatusPickedWhileDownNamesTheShowTheButtonRead() =
        runTest {
            val named = ShowEntry(12, watching3, title = AnimeTitle("Death Note", null, null))
            val client = Client(named)
            val sync = sync(client, Queue())
            val notices = collectNotices(sync)
            // The list button read the show while AniList answered, then AniList went away.
            sync.entry(101)
            client.down = true

            sync.changeStatus(101, ListStatus.PAUSED, 1)
            advanceTimeBy(1.minutes)
            runCurrent()

            val kept = notices.single { it.change is NoticeChange.SavedForLater }
            assertEquals("Death Note", kept.title?.romaji)
        }

    @Test
    fun aChangeUndoneWhileTheCatchUpIsSendingAnotherShowIsNotSent() =
        runTest {
            val client = Client(show())
            val sync = sync(client, Queue())
            val notices = collectNotices(sync)
            client.down = true
            sync.changeStatus(101, ListStatus.PAUSED, 1)
            advanceTimeBy(5.seconds)
            sync.changeStatus(102, ListStatus.PAUSED, 1)
            advanceTimeBy(1.minutes)
            runCurrent()
            val kept = notices.filter { it.change is NoticeChange.SavedForLater }.associateBy { it.animeId }

            // AniList is back, and the first show's send is under way when both are undone.
            val gate = CompletableDeferred<Unit>()
            client.gate = gate
            client.down = false
            sync.flush()
            runCurrent()
            assertFalse(sync.undo(kept.getValue(101)), "being sent, too late to take back")
            assertTrue(sync.undo(kept.getValue(102)))
            gate.complete(Unit)
            advanceTimeBy(5.minutes)
            runCurrent()

            assertEquals(listOf(101), client.saved.map { it.first })
        }

    @Test
    fun aRemovalThatWentIsNotSentAgainWithTheChangeMadeDuringIt() =
        runTest {
            val client = Client(show())
            val queue = Queue()
            val sync = sync(client, queue)
            val gate = CompletableDeferred<Unit>()
            client.gate = gate
            sync.remove(101, 1)
            runCurrent()
            sync.changeStatus(101, ListStatus.PLANNING, 1)
            runCurrent()
            gate.complete(Unit)
            advanceTimeBy(5.minutes)
            runCurrent()

            assertEquals(1, client.removed.size)
            assertEquals(1, client.saved.size)
            assertTrue(queue.items.isEmpty())
        }

    @Test
    fun aChangeThatKeepsFailingForItsShowIsDroppedAndSaysSo() =
        runTest {
            val client = Client(show())
            val queue = Queue()
            val sync = sync(client, queue)
            val notices = collectNotices(sync)
            client.failSaveWith = AniListError.Http(404)
            sync.changeStatus(101, ListStatus.PAUSED, 1)
            advanceTimeBy(30.minutes)
            runCurrent()

            assertTrue(queue.items.isEmpty())
            assertTrue(notices.any { it.change is NoticeChange.Refused })
            val tries = client.requests
            advanceTimeBy(1.hours)
            assertEquals(tries, client.requests, "nothing left to try")
        }

    @Test
    fun signingOutPartWayThroughTheCatchUpStopsIt() =
        runTest {
            val client = Client(show())
            var account: SignedInAccount? = me
            val sync = sync(client, Queue(), signedIn = { account })
            client.down = true
            sync.changeStatus(101, ListStatus.PAUSED, 1)
            advanceTimeBy(5.seconds)
            sync.changeStatus(102, ListStatus.PAUSED, 1)
            advanceTimeBy(1.minutes)
            runCurrent()

            val gate = CompletableDeferred<Unit>()
            client.gate = gate
            client.down = false
            sync.flush()
            runCurrent()
            account = null
            gate.complete(Unit)
            advanceTimeBy(5.minutes)
            runCurrent()

            assertEquals(listOf(101), client.saved.map { it.first })
        }

    @Test
    fun theSameUserReadAgainAsANewCopyKeepsSending() =
        runTest {
            val client = Client(show())
            var reads = 0
            // As the Keystore gives it: a new copy at every read. Signed out after many, so a loop would end.
            val sync = sync(client, Queue(), signedIn = { if (++reads > 500) null else SignedInAccount(me.profile, me.token) })
            sync.changeStatus(101, ListStatus.PAUSED, 1)
            sync.changeStatus(102, ListStatus.PAUSED, 1)
            advanceTimeBy(1.minutes)
            runCurrent()

            assertEquals(listOf(101, 102), client.saved.map { it.first })
            assertTrue(reads < 50, "read the account $reads times")
        }

    @Test
    fun anOutageThatEndsWithNothingWaitingLeavesNoticesAsUsual() =
        runTest {
            val client = Client(show())
            val sync = sync(client, Queue())
            val notices = collectNotices(sync)
            client.down = true
            sync.changeStatus(101, ListStatus.PAUSED, 1)
            advanceTimeBy(1.minutes)
            runCurrent()
            assertTrue(sync.undo(notices.single { it.change is NoticeChange.SavedForLater }))
            advanceTimeBy(5.minutes)
            notices.clear()

            client.down = false
            sync.changeStatus(102, ListStatus.PAUSED, 1)
            advanceTimeBy(1.minutes)
            runCurrent()

            assertTrue(notices.none { it.change is NoticeChange.SavedForLater }, "AniList answers, so nothing waits")
            assertEquals(listOf(102), client.saved.map { it.first })
        }

    @Test
    fun oneNoticeSaysTheListIsAboutToCatchUp() =
        runTest {
            val client = Client(show())
            val sync = sync(client, Queue())
            val notices = collectNotices(sync)
            client.down = true
            sync.changeStatus(101, ListStatus.PAUSED, 1)
            sync.changeStatus(102, ListStatus.PAUSED, 1)
            sync.markWatched(103, 5, 1)
            runCurrent()
            notices.clear()

            client.down = false
            advanceTimeBy(5.minutes)
            runCurrent()

            val catchUp = notices.filter { it.change is NoticeChange.CatchingUp }
            assertEquals(listOf(NoticeChange.CatchingUp(Service.ANILIST, 3)), catchUp.map { it.change })
            assertEquals(3, client.saved.size)
            // Then they go quietly: no notice for each.
            assertEquals(1, notices.size)
        }

    @Test
    fun noNoticeWhenNothingWasWaitingOrAniListWasNeverDown() =
        runTest {
            val client = Client(show())
            val sync = sync(client, Queue())
            val notices = collectNotices(sync)

            sync.changeStatus(101, ListStatus.PAUSED, 1)
            runCurrent()

            assertTrue(notices.none { it.change is NoticeChange.CatchingUp })
        }

    @Test
    fun aSecondOutageGetsItsOwnNotice() =
        runTest {
            val client = Client(show())
            val sync = sync(client, Queue())
            val notices = collectNotices(sync)
            repeat(2) { id ->
                client.down = true
                sync.changeStatus(101 + id, ListStatus.PAUSED, 1)
                runCurrent()
                client.down = false
                advanceTimeBy(5.minutes)
                runCurrent()
            }

            assertEquals(2, notices.count { it.change is NoticeChange.CatchingUp })
        }

    // A change made while a send is in flight is kept, and goes next judged against what was saved.
    @Test
    fun aChangeMadeWhileASendIsInFlightIsNotLost() =
        runTest {
            val client = Client(show())
            val queue = Queue()
            val sync = sync(client, queue)
            client.gate = CompletableDeferred()
            sync.changeStatus(101, ListStatus.PAUSED, 1)
            runCurrent()

            sync.markWatched(101, upTo = 7, forUser = 1)
            runCurrent()
            client.gate!!.complete(Unit)
            runCurrent()
            advanceTimeBy(2.minutes)
            runCurrent()

            val last = client.saved.last().second
            assertEquals(7, last.progress)
            assertTrue(queue.all().isEmpty())
        }

    @Test
    fun theServiceComingBackMidQueueSendsTheRest() =
        runTest {
            val client = Client(show())
            val queue = Queue()
            val sync = sync(client, queue)
            client.saveBudget = 1
            for (id in 101..103) {
                sync.changeStatus(id, ListStatus.PAUSED, 1)
                advanceTimeBy(1.seconds)
            }
            runCurrent()
            // One went, then AniList asked for fewer requests.
            assertEquals(1, client.saved.size)
            assertEquals(2, queue.all().size)

            client.saveBudget = null
            advanceTimeBy(3.minutes)
            runCurrent()

            assertEquals(listOf(101, 102, 103), client.saved.map { it.first }.sorted())
            assertTrue(queue.all().isEmpty())
        }

    @Test
    fun aRateLimitAnswerMidQueueWaitsItsRetryAfter() =
        runTest {
            val client = Client(show())
            val queue = Queue()
            val health = ServiceHealth { testScheduler.currentTime }
            val sync = sync(client, queue, health = health)
            client.down = false
            client.limitedFor = 90.seconds
            sync.changeStatus(101, ListStatus.PAUSED, 1)
            runCurrent()
            val asked = client.requests
            assertTrue(health.state(Service.ANILIST) is ServiceState.RateLimited)

            advanceTimeBy(60.seconds)
            runCurrent()
            assertEquals(asked, client.requests)

            client.limitedFor = null
            advanceTimeBy(40.seconds)
            runCurrent()
            assertEquals(1, client.saved.size)
        }

    @Test
    fun signingOutKeepsTheChangesAndAnotherUserDropsThem() =
        runTest {
            val client = Client(show())
            val queue = Queue()
            client.down = true
            val first = Job()
            sync(client, queue, scope = CoroutineScope(backgroundScope.coroutineContext + first)).changeStatus(101, ListStatus.PAUSED, 1)
            runCurrent()
            first.cancel()
            runCurrent()

            // Signed out: nothing is sent, nothing is dropped.
            client.down = false
            sync(client, queue, account = null).flush()
            advanceTimeBy(2.minutes)
            runCurrent()
            assertEquals(1, queue.all().size)

            // Someone else: it's not theirs.
            val other = SignedInAccount(AniListProfile(2, "Other", null), me.token)
            sync(client, queue, account = other).flush()
            advanceTimeBy(2.minutes)
            runCurrent()
            assertTrue(queue.all().isEmpty())
            assertTrue(client.saved.isEmpty())
        }

    @Test
    fun theAppClosingWithChangesWaitingSendsThemAtTheNextStart() =
        runTest {
            val client = Client(show())
            val queue = Queue()
            client.down = true
            val first = Job()
            sync(client, queue, scope = CoroutineScope(backgroundScope.coroutineContext + first)).changeStatus(101, ListStatus.PAUSED, 1)
            runCurrent()
            first.cancel()
            runCurrent()

            // A new sync over the same queue, as after a restart.
            client.down = false
            sync(client, queue).flush()
            runCurrent()

            assertEquals(1, client.saved.size)
            assertTrue(queue.all().isEmpty())
        }

    @Test
    fun privateModeKeepsChangesWaitingButSendsNothing() =
        runTest {
            val client = Client(show())
            val queue = Queue()
            client.down = true
            val first = Job()
            sync(client, queue, scope = CoroutineScope(backgroundScope.coroutineContext + first)).changeStatus(101, ListStatus.PAUSED, 1)
            runCurrent()
            first.cancel()
            runCurrent()
            client.down = false

            sync(client, queue, settings = Settings(privateMode = true)).flush()
            advanceTimeBy(2.minutes)
            runCurrent()

            assertEquals(1, queue.all().size)
            assertTrue(client.saved.isEmpty())
        }

    @Test
    fun myAnimeListHearsOfEachChangeWhetherOrNotAniListIsUp() =
        runTest {
            val client = Client(show())
            val mirror = Mirror()
            val sync = sync(client, Queue(), mirror = mirror)
            client.down = true

            sync.changeStatus(101, ListStatus.PAUSED, 1)
            sync.remove(102, 1)
            sync.markWatched(103, 5, 1)
            runCurrent()

            assertEquals(listOf(101, 102, 103), mirror.changed.map { it.first })
        }

    @Test
    fun aChangeNeedingNoSignedInUserIsNotKept() =
        runTest {
            val client = Client(show())
            val queue = Queue()

            assertFalse(sync(client, queue, account = null).changeStatus(101, ListStatus.PAUSED, 1))
            assertTrue(queue.all().isEmpty())
        }

    // Sending stays under the budget: a read and a save per show.
    @Test
    fun sendingStaysInsideTheBudget() =
        runTest {
            val client = Client(show())
            val queue = Queue()
            val budget = RequestBudget(limit = 4, now = { testScheduler.currentTime })
            client.budget = budget
            val sync = sync(client, queue, budget = budget)
            client.down = true
            for (id in 101..106) sync.changeStatus(id, ListStatus.PAUSED, 1)
            runCurrent()
            client.down = false

            sync.flush()
            advanceTimeBy(59.seconds)
            runCurrent()
            assertTrue(client.saved.size <= 3, "saved ${client.saved.size}")

            advanceTimeBy(10.minutes)
            runCurrent()
            assertEquals(6, client.saved.size)
            assertTrue(queue.all().isEmpty())
        }

    // The catalogue's requests count too, so sending gives way to them.
    @Test
    fun sendingGivesWayToTheRestOfTheApp() =
        runTest {
            val client = Client(show())
            val budget = RequestBudget(limit = 4, now = { testScheduler.currentTime })
            client.budget = budget
            val sync = sync(client, Queue(), budget = budget)
            repeat(4) { budget.record() }

            sync.changeStatus(101, ListStatus.PAUSED, 1)
            advanceTimeBy(30.seconds)
            runCurrent()
            assertEquals(0, client.requests)

            advanceTimeBy(40.seconds)
            runCurrent()
            assertEquals(1, client.saved.size)
        }

    @Test
    fun aLowRemainingCountFromAniListSlowsSending() =
        runTest {
            val client = Client(show())
            val budget = RequestBudget(limit = 20, now = { testScheduler.currentTime })
            val sync = sync(client, Queue(), budget = budget)
            budget.observe(remaining = 2)

            sync.changeStatus(101, ListStatus.PAUSED, 1)
            advanceTimeBy(30.seconds)
            runCurrent()
            assertEquals(0, client.requests)

            advanceTimeBy(40.seconds)
            runCurrent()
            assertEquals(1, client.saved.size)
        }
}
