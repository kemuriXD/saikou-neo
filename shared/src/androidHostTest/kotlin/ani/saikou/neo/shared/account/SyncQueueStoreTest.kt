package ani.saikou.neo.shared.account

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toPath
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class SyncQueueStoreTest {
    private val folder = createTempDirectory("queue").toFile()
    private val file = File(folder, "anilist_queue.preferences_pb")
    private val scopes = mutableListOf<CoroutineScope>()

    private fun store(): Pair<SyncQueueStore, CoroutineScope> {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        scopes += scope
        return SyncQueueStore.at(file.absolutePath, scope) to scope
    }

    @AfterTest
    fun cleanUp() {
        scopes.forEach { it.cancel() }
        folder.deleteRecursively()
    }

    private suspend fun SyncQueueStore.restart(scope: CoroutineScope): SyncQueueStore {
        scope.coroutineContext.job.let {
            scope.cancel()
            it.join()
        }
        return store().first
    }

    @Test
    fun waitingChangesAreKeptAfterARestartOnePerShow() =
        runBlocking {
            val (first, scope) = store()
            first.put(AniListPending(101, 1, listOf(MalChange.Watched(4)), madeAt = 50))
            first.put(AniListPending(101, 1, listOf(MalChange.Watched(5), MalChange.Status(ListStatus.PAUSED)), madeAt = 50))
            first.put(AniListPending(102, 1, listOf(MalChange.Watched(2))))
            first.remove(102)

            val second = first.restart(scope)

            assertEquals(
                listOf(AniListPending(101, 1, listOf(MalChange.Watched(5), MalChange.Status(ListStatus.PAUSED)), madeAt = 50)),
                second.all(),
            )
        }

    @Test
    fun everyKindOfChangeSurvivesARestart() =
        runBlocking {
            val before =
                ListEntry(
                    ListStatus.COMPLETED,
                    12,
                    hasStartDate = true,
                    repeat = 1,
                    hasFinishDate = true,
                    id = 77,
                    startedAt = EntryDate(2026, 1, null),
                    completedAt = EntryDate(2026, 3, 9),
                    score = 85,
                    notes = "a;b|c,d é \n",
                    private = true,
                    hidden = true,
                )
            val changes =
                listOf(
                    MalChange.Restored(before, AppliedEntry(ListStatus.WATCHING, 3, 0, score = 70)),
                    MalChange.Watched(4),
                    MalChange.Status(ListStatus.DROPPED),
                    MalChange.MarkedWatched(6),
                    MalChange.MarkedUnwatched(2),
                    MalChange.MovedBack(1),
                    MalChange.Scored(90),
                    MalChange.Started(ListDate(2026, 1, 16)),
                    MalChange.Finished(null),
                    MalChange.Rewatched(2),
                    MalChange.Private(true),
                    MalChange.Private(false),
                    MalChange.Restored(before, AppliedEntry(ListStatus.WATCHING, 3, 0, private = true)),
                    MalChange.Removed,
                )
            val (first, scope) = store()
            first.put(AniListPending(101, 1, changes, madeAt = 99))
            first.put(AniListPending(102, 1, listOf(MalChange.Restored(null, null))))

            val second = first.restart(scope)

            assertEquals(changes, second.all().first { it.animeId == 101 }.changes)
            assertEquals(listOf(MalChange.Restored(null, null)), second.all().first { it.animeId == 102 }.changes)
        }

    // An Undo kept before entries could be made private from the TV.
    @Test
    fun anUndoWithoutPrivateStillLoads() {
        val applied = decodeChanges(listOf("restored", "-,WATCHING|3|0|70"))?.second

        assertEquals(listOf<MalChange>(MalChange.Restored(null, AppliedEntry(ListStatus.WATCHING, 3, 0, score = 70))), applied)
    }

    @Test
    fun aDetailSetAgainReplacesTheEarlierOne() {
        val changes =
            listOf(MalChange.Started(null), MalChange.Private(true), MalChange.Started(ListDate(2026, 1, 16)), MalChange.Private(false))

        assertEquals(changes.drop(2), changes.fold(emptyList<MalChange>()) { list, change -> list.then(change) })
    }

    // The file an earlier version wrote holds one episode per show.
    @Test
    fun anEntryFromBeforeMergingReadsAsAnEpisodeWatched() =
        runBlocking {
            val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
            val raw = PreferenceDataStoreFactory.createWithPath(scope = scope) { file.absolutePath.toPath() }
            raw.edit { it[stringPreferencesKey("pending_101")] = "7;5" }
            scope.coroutineContext.job.let {
                scope.cancel()
                it.join()
            }

            val (store, _) = store()

            assertEquals(listOf(AniListPending(101, 7, listOf(MalChange.Watched(5)))), store.all())
        }
}
