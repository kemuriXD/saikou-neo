package ani.saikou.neo.shared.account

import ani.saikou.neo.shared.catalogue.AniListError
import ani.saikou.neo.shared.catalogue.AniListResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class MalMirrorTest {
    private val today = ListDate(2026, 12, 6)
    private val me = MalSignedIn(7, "mal-token")

    private class FakeMal(
        var entry: ShowEntry = ShowEntry(12, ListEntry(ListStatus.WATCHING, 3, hasStartDate = true)),
        var failWith: AniListError? = null,
    ) : MalListClient {
        val saved = mutableListOf<Pair<Int, ProgressUpdate>>()
        val removed = mutableListOf<Int>()
        val tokens = mutableListOf<String>()
        var refuse: String? = null
        var throwOnce = false

        private fun failure(token: String): AniListResult.Failure? {
            tokens += token
            if (throwOnce) {
                throwOnce = false
                throw IOException("Broken")
            }
            if (token == refuse) return AniListResult.Failure(AniListError.SignedOut)
            return failWith?.let { AniListResult.Failure(it) }
        }

        override suspend fun show(
            token: String,
            malId: Int,
        ): AniListResult<ShowEntry> = failure(token) ?: AniListResult.Success(entry)

        override suspend fun save(
            token: String,
            malId: Int,
            update: ProgressUpdate,
        ): AniListResult<Unit> {
            failure(token)?.let { return it }
            saved += malId to update
            return AniListResult.Success(Unit)
        }

        override suspend fun remove(
            token: String,
            malId: Int,
        ): AniListResult<Unit> {
            failure(token)?.let { return it }
            removed += malId
            return AniListResult.Success(Unit)
        }

        val restored = mutableListOf<Pair<Int, ListEntry>>()

        override suspend fun restore(
            token: String,
            malId: Int,
            entry: ListEntry,
        ): AniListResult<Unit> {
            failure(token)?.let { return it }
            restored += malId to entry
            this.entry = this.entry.copy(entry = entry)
            return AniListResult.Success(Unit)
        }
    }

    private class MemoryQueue : MalQueue {
        val items = linkedMapOf<Int, MalPending>()

        override suspend fun all() = items.values.toList()

        override suspend fun put(pending: MalPending) {
            items[pending.animeId] = pending
        }

        override suspend fun remove(animeId: Int) {
            items.remove(animeId)
        }
    }

    private class MemoryIds(
        vararg known: Pair<Int, Int>,
    ) : MalIds {
        val ids = mutableMapOf(*known)

        override suspend fun malId(animeId: Int) = ids[animeId]

        override suspend fun remember(
            animeId: Int,
            malId: Int,
        ) {
            ids[animeId] = malId
        }
    }

    private fun TestScope.mirror(
        client: MalListClient,
        queue: MalQueue = MemoryQueue(),
        ids: MalIds = MemoryIds(101 to 21),
        access: MalAccess = MalAccess { me },
    ) = MalMirror(backgroundScope, access, client, queue, ids) { today }

    @Test
    fun aWatchedEpisodeMovesMyAnimeListOn() =
        runTest {
            val client = FakeMal()
            val queue = MemoryQueue()

            mirror(client, queue).changed(101, MalChange.Watched(4))
            runCurrent()

            assertEquals(listOf(21 to ProgressUpdate(4, null, null)), client.saved)
            assertEquals(listOf("mal-token", "mal-token"), client.tokens)
            assertTrue(queue.items.isEmpty())
        }

    @Test
    fun anEpisodeMyAnimeListIsAlreadyPastIsNotSent() =
        runTest {
            val client = FakeMal(ShowEntry(12, ListEntry(ListStatus.WATCHING, 5, hasStartDate = true)))
            val queue = MemoryQueue()

            mirror(client, queue).changed(101, MalChange.Watched(4))
            runCurrent()

            assertTrue(client.saved.isEmpty())
            assertTrue(queue.items.isEmpty())
        }

    @Test
    fun aShowWithNoMyAnimeListIdIsSkipped() =
        runTest {
            val client = FakeMal()
            val queue = MemoryQueue()

            mirror(client, queue, MemoryIds()).changed(101, MalChange.Watched(4))
            runCurrent()

            assertTrue(client.tokens.isEmpty())
            assertTrue(queue.items.isEmpty())
        }

    @Test
    fun withNoMyAnimeListAccountNothingHappens() =
        runTest {
            val client = FakeMal()
            val queue = MemoryQueue()
            val ids = MemoryIds()
            val mirror = mirror(client, queue, ids, MalAccess { null })

            mirror.learned(101, 21)
            mirror.changed(101, MalChange.Watched(4))
            runCurrent()

            assertTrue(client.tokens.isEmpty())
            assertTrue(queue.items.isEmpty())
            assertNull(ids.ids[101])
        }

    @Test
    fun anIdLearnedFromAniListIsKept() =
        runTest {
            val ids = MemoryIds()
            val mirror = mirror(FakeMal(), ids = ids)

            mirror.learned(101, 21)
            mirror.learned(102, null)
            runCurrent()

            assertEquals(mapOf(101 to 21), ids.ids)
        }

    @Test
    fun aChangeMyAnimeListCantTakeWaitsAndGoesOnTheNextTry() =
        runTest {
            val client = FakeMal(failWith = AniListError.Network("offline"))
            val queue = MemoryQueue()
            val mirror = mirror(client, queue)

            mirror.changed(101, MalChange.Watched(4))
            runCurrent()

            assertEquals(listOf(MalPending(101, 21, 7, MalChange.Watched(4))), queue.items.values.toList())

            client.failWith = null
            mirror.flush()
            runCurrent()

            assertEquals(listOf(21 to ProgressUpdate(4, null, null)), client.saved)
            assertTrue(queue.items.isEmpty())
        }

    @Test
    fun anEarlierEpisodeDoesNotReplaceALaterOneWaiting() =
        runTest {
            val client = FakeMal(failWith = AniListError.Network("offline"))
            val queue = MemoryQueue()
            val mirror = mirror(client, queue)

            mirror.changed(101, MalChange.Watched(5))
            mirror.changed(101, MalChange.Watched(3))
            runCurrent()

            assertEquals(MalChange.Watched(5), queue.items.getValue(101).change)
        }

    @Test
    fun anyOtherChangeReplacesTheOneWaiting() =
        runTest {
            val client = FakeMal(failWith = AniListError.Network("offline"))
            val queue = MemoryQueue()
            val mirror = mirror(client, queue)

            mirror.changed(101, MalChange.Watched(5))
            mirror.changed(101, MalChange.Removed)
            runCurrent()

            assertEquals(MalChange.Removed, queue.items.getValue(101).change)
        }

    @Test
    fun aRefusedTokenIsRefreshedOnceAndTriedAgain() =
        runTest {
            val client = FakeMal().apply { refuse = "old" }
            val access = MalAccess { refresh -> if (refresh) MalSignedIn(7, "new") else MalSignedIn(7, "old") }

            mirror(client, access = access).changed(101, MalChange.Watched(4))
            runCurrent()

            assertEquals(listOf("old", "new", "new"), client.tokens)
            assertEquals(listOf(21 to ProgressUpdate(4, null, null)), client.saved)
        }

    @Test
    fun aTokenStillRefusedAfterARefreshWaits() =
        runTest {
            val client = FakeMal(failWith = AniListError.SignedOut)
            val queue = MemoryQueue()

            mirror(client, queue).changed(101, MalChange.Watched(4))
            runCurrent()

            assertEquals(2, client.tokens.size)
            assertEquals(1, queue.items.size)
        }

    @Test
    fun anotherUsersWaitingChangesAreDropped() =
        runTest {
            val client = FakeMal()
            val queue = MemoryQueue().apply { items[102] = MalPending(102, 22, userId = 99, MalChange.Watched(2)) }

            mirror(client, queue).flush()
            runCurrent()

            assertTrue(client.tokens.isEmpty())
            assertTrue(queue.items.isEmpty())
        }

    @Test
    fun aBadRequestIsDropped() =
        runTest {
            val client = FakeMal(failWith = AniListError.Http(400))
            val queue = MemoryQueue()

            mirror(client, queue).changed(101, MalChange.Watched(4))
            runCurrent()

            assertTrue(queue.items.isEmpty())
        }

    @Test
    fun anErrorDoesNotCrashAndTheChangeWaits() =
        runTest {
            val client = FakeMal().apply { throwOnce = true }
            val queue = MemoryQueue()
            val mirror = mirror(client, queue)

            mirror.changed(101, MalChange.Watched(4))
            runCurrent()
            mirror.flush()
            runCurrent()

            assertEquals(listOf(21 to ProgressUpdate(4, null, null)), client.saved)
        }

    @Test
    fun aStatusFollowsTheListButtonsRules() =
        runTest {
            val client = FakeMal()

            mirror(client).changed(101, MalChange.Status(ListStatus.COMPLETED))
            runCurrent()

            assertEquals(listOf(21 to ProgressUpdate(12, ListStatus.COMPLETED, null, completedAt = today)), client.saved)
        }

    @Test
    fun removeTakesTheShowOff() =
        runTest {
            val client = FakeMal()

            mirror(client).changed(101, MalChange.Removed)
            runCurrent()

            assertEquals(listOf(21), client.removed)
        }

    @Test
    fun marksFollowDetailsRules() =
        runTest {
            val client = FakeMal(ShowEntry(12, ListEntry(ListStatus.WATCHING, 5, hasStartDate = true)))
            val mirror = mirror(client, ids = MemoryIds(101 to 21, 102 to 22, 103 to 23))

            mirror.changed(101, MalChange.MarkedUnwatched(3))
            mirror.changed(102, MalChange.MarkedWatched(8))
            mirror.changed(103, MalChange.MarkedUnwatched(7))
            runCurrent()

            assertEquals(listOf(21 to ProgressUpdate(2, null, null), 22 to ProgressUpdate(8, null, null)), client.saved)
        }

    @Test
    fun whereToPickUpSetsTheProgress() =
        runTest {
            val client = FakeMal(ShowEntry(12, ListEntry(ListStatus.WATCHING, 9, hasStartDate = true)))

            mirror(client).changed(101, MalChange.MovedBack(4))
            runCurrent()

            assertEquals(listOf(21 to ProgressUpdate(4, null, null)), client.saved)
        }

    private val watching3 =
        ListEntry(ListStatus.WATCHING, 3, hasStartDate = true, startedAt = EntryDate(2026, 11, 1), repeat = 1)

    @Test
    fun undoPutsMyAnimeListBackAsItWasRead() =
        runTest {
            val client = FakeMal(ShowEntry(12, watching3))
            val mirror = mirror(client)

            mirror.changed(101, MalChange.Watched(4), noticed = true)
            runCurrent()
            client.entry = ShowEntry(12, watching3.copy(progress = 4))
            mirror.undo(101)
            runCurrent()

            assertEquals(listOf(21 to watching3), client.restored)
            assertTrue(client.removed.isEmpty())
        }

    @Test
    fun undoTakesAShowThatWasntOnMyAnimeListOffAgain() =
        runTest {
            val client = FakeMal(ShowEntry(12, null))
            val mirror = mirror(client)

            mirror.changed(101, MalChange.Watched(1), noticed = true)
            runCurrent()
            client.entry = ShowEntry(12, ListEntry(ListStatus.WATCHING, 1, hasStartDate = true))
            mirror.undo(101)
            runCurrent()

            assertEquals(listOf(21), client.removed)
            assertTrue(client.restored.isEmpty())
        }

    @Test
    fun undoingARemoveBringsTheEntryBack() =
        runTest {
            val client = FakeMal(ShowEntry(12, watching3))
            val mirror = mirror(client)

            mirror.changed(101, MalChange.Removed, noticed = true)
            runCurrent()
            client.entry = ShowEntry(12, null)
            mirror.undo(101)
            runCurrent()

            assertEquals(listOf(21 to watching3), client.restored)
        }

    @Test
    fun undoLeavesMyAnimeListAloneOnceItChangedSince() =
        runTest {
            val client = FakeMal(ShowEntry(12, watching3))
            val mirror = mirror(client)

            mirror.changed(101, MalChange.Watched(4), noticed = true)
            runCurrent()
            client.entry = ShowEntry(12, watching3.copy(progress = 6))
            mirror.undo(101)
            runCurrent()

            assertTrue(client.restored.isEmpty())
            assertTrue(client.removed.isEmpty())
        }

    @Test
    fun undoTakesAWaitingChangeOutAndPutsBackTheOneItReplaced() =
        runTest {
            val client = FakeMal(failWith = AniListError.Network("offline"))
            val earlier = MalPending(101, 21, 7, MalChange.Watched(3))
            val queue = MemoryQueue().apply { items[101] = earlier }
            val mirror = mirror(client, queue, MemoryIds(101 to 21, 102 to 22))

            mirror.changed(101, MalChange.Watched(4), noticed = true)
            mirror.changed(102, MalChange.Status(ListStatus.PAUSED), noticed = true)
            runCurrent()
            mirror.undo(101)
            mirror.undo(102)
            runCurrent()

            assertEquals(listOf(earlier), queue.items.values.toList())
            assertTrue(client.saved.isEmpty() && client.restored.isEmpty() && client.removed.isEmpty())
        }

    @Test
    fun aWaitingChangeSentSinceIsUndoneOnMyAnimeList() =
        runTest {
            val client = FakeMal(ShowEntry(12, watching3), failWith = AniListError.Network("offline"))
            val queue = MemoryQueue()
            val mirror = mirror(client, queue)

            mirror.changed(101, MalChange.Watched(4), noticed = true)
            runCurrent()
            client.failWith = null
            mirror.flush()
            runCurrent()
            client.entry = ShowEntry(12, watching3.copy(progress = 4))
            mirror.undo(101)
            runCurrent()

            assertEquals(listOf(21 to watching3), client.restored)
        }

    // AniList's Undo puts back the episode the sent one replaced, so MyAnimeList goes back to it too, not past it.
    @Test
    fun undoingASentChangeBringsBackTheOneItReplaced() =
        runTest {
            val client = FakeMal(ShowEntry(12, watching3), failWith = AniListError.Network("offline"))
            val queue = MemoryQueue()
            val mirror = mirror(client, queue)

            mirror.changed(101, MalChange.Watched(5), noticed = true)
            mirror.changed(101, MalChange.Watched(6), noticed = true)
            runCurrent()
            client.failWith = null
            mirror.flush()
            runCurrent()
            client.entry = ShowEntry(12, watching3.copy(progress = 6))
            mirror.undo(101)
            runCurrent()

            assertEquals(listOf(21 to watching3), client.restored)
            assertEquals(listOf(21 to ProgressUpdate(6, null, null)), client.saved.take(1))
            assertEquals(21 to ProgressUpdate(5, null, null), client.saved.last())
            assertTrue(queue.items.isEmpty())
        }

    @Test
    fun aChangeWithNoNoticeCantBeUndone() =
        runTest {
            val client = FakeMal(ShowEntry(12, watching3))
            val mirror = mirror(client)

            mirror.changed(101, MalChange.Watched(4), noticed = true)
            mirror.changed(101, MalChange.MovedBack(2))
            runCurrent()
            client.entry = ShowEntry(12, watching3.copy(progress = 2))
            mirror.undo(101)
            runCurrent()

            assertTrue(client.restored.isEmpty())
        }

    @Test
    fun undoIsOnlyForTheMyAnimeListUserWhoseChangeItWas() =
        runTest {
            val client = FakeMal(ShowEntry(12, watching3))
            var user = me
            val mirror = mirror(client, access = MalAccess { user })

            mirror.changed(101, MalChange.Watched(4), noticed = true)
            runCurrent()
            client.entry = ShowEntry(12, watching3.copy(progress = 4))
            user = MalSignedIn(8, "other-token")
            mirror.undo(101)
            runCurrent()

            assertTrue(client.restored.isEmpty())
        }

    @Test
    fun undoThatCantReachMyAnimeListIsDroppedQuietly() =
        runTest {
            val client = FakeMal(ShowEntry(12, watching3))
            val queue = MemoryQueue()
            val mirror = mirror(client, queue)

            mirror.changed(101, MalChange.Watched(4), noticed = true)
            runCurrent()
            client.failWith = AniListError.Network("offline")
            mirror.undo(101)
            runCurrent()
            client.failWith = null
            client.entry = ShowEntry(12, watching3.copy(progress = 4))
            mirror.undo(101)
            runCurrent()

            assertTrue(client.restored.isEmpty())
            assertTrue(queue.items.isEmpty())
        }

    @Test
    fun theTokenNeverShowsInText() {
        assertEquals("MalSignedIn(7, [redacted])", me.toString())
    }
}
