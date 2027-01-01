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
import kotlin.test.assertNull

class MalStoresTest {
    private val folder = createTempDirectory("mal").toFile()
    private val scopes = mutableListOf<CoroutineScope>()

    private fun scope() = CoroutineScope(Dispatchers.IO + SupervisorJob()).also { scopes += it }

    private suspend fun CoroutineScope.end() =
        coroutineContext.job.let {
            cancel()
            it.join()
        }

    @AfterTest
    fun cleanUp() {
        scopes.forEach { it.cancel() }
        folder.deleteRecursively()
    }

    @Test
    fun aMyAnimeListUserIdPastTheIntRangeIsKept() =
        runBlocking {
            // The profile gives MyAnimeList's user ID as a Long, and the queue keeps it whole.
            val big = Int.MAX_VALUE + 10L
            val store = MalQueueStore.at(File(folder, "mal_queue.preferences_pb").absolutePath, scope())

            store.put(MalPending(100, 20, big, MalChange.Watched(4)))

            assertEquals(listOf(MalPending(100, 20, big, MalChange.Watched(4))), store.all())
        }

    @Test
    fun everyKindOfChangeIsKeptAfterARestartOnePerShow() =
        runBlocking {
            val path = File(folder, "mal_queue.preferences_pb").absolutePath
            val changes =
                listOf(
                    MalChange.Watched(4),
                    MalChange.Status(ListStatus.REWATCHING),
                    MalChange.Removed,
                    MalChange.MarkedWatched(8),
                    MalChange.MarkedUnwatched(3),
                    MalChange.MovedBack(2),
                )
            val firstScope = scope()
            val first = MalQueueStore.at(path, firstScope)
            changes.forEachIndexed { index, change -> first.put(MalPending(100 + index, 20 + index, 7, change)) }
            first.put(MalPending(100, 20, 7, MalChange.Watched(5)))
            first.put(MalPending(110, 30, 7, MalChange.Removed))
            first.remove(110)
            firstScope.end()

            val again = MalQueueStore.at(path, scope())

            val expected =
                changes.mapIndexed { index, change -> MalPending(100 + index, 20 + index, 7, change) }.toMutableList()
            expected[0] = MalPending(100, 20, 7, MalChange.Watched(5))
            assertEquals(expected.toSet(), again.all().toSet())
        }

    @Test
    fun severalChangesToAShowAndAMissingIdAreKeptAfterARestart() =
        runBlocking {
            val path = File(folder, "mal_queue.preferences_pb").absolutePath
            val firstScope = scope()
            val pending =
                listOf(
                    MalPending(100, 20, 7, listOf(MalChange.Watched(5), MalChange.Status(ListStatus.PAUSED))),
                    MalPending(101, null, 7, MalChange.Watched(2)),
                    MalPending(102, 22, 7, listOf(MalChange.Watched(3)), madeAt = 9, checked = false),
                )
            val first = MalQueueStore.at(path, firstScope)
            pending.forEach { first.put(it) }
            firstScope.end()

            assertEquals(pending.toSet(), MalQueueStore.at(path, scope()).all().toSet())
        }

    // A queue an earlier version left, one change per show, still loads.
    @Test
    fun aQueueAnEarlierVersionLeftStillLoads() =
        runBlocking {
            val path = File(folder, "mal_queue.preferences_pb").absolutePath
            val firstScope = scope()
            PreferenceDataStoreFactory.createWithPath(scope = firstScope) { path.toPath() }.edit {
                it[stringPreferencesKey("pending_100")] = "7;20;watched;4"
                it[stringPreferencesKey("pending_101")] = "7;21;status;PAUSED"
            }
            firstScope.end()

            assertEquals(
                setOf(MalPending(100, 20, 7, MalChange.Watched(4)), MalPending(101, 21, 7, MalChange.Status(ListStatus.PAUSED))),
                MalQueueStore.at(path, scope()).all().toSet(),
            )
        }

    @Test
    fun idsAreKeptAfterARestart() =
        runBlocking {
            val path = File(folder, "mal_ids.preferences_pb").absolutePath
            val firstScope = scope()
            MalIdStore.at(path, firstScope).remember(101, 21)
            firstScope.end()

            val again = MalIdStore.at(path, scope())

            assertEquals(21, again.malId(101))
            assertNull(again.malId(102))
        }
}
