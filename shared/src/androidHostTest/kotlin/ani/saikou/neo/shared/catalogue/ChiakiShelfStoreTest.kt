package ani.saikou.neo.shared.catalogue

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChiakiShelfStoreTest {
    private val folder = createTempDirectory("chiaki-shelf").toFile()
    private val file = File(folder, "chiaki.preferences_pb")
    private val scopes = mutableListOf<CoroutineScope>()
    private var now = 1_790_000_000_000L

    private fun store(): Pair<ChiakiShelfStore, CoroutineScope> {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        scopes += scope
        return ChiakiShelfStore.at(file.absolutePath, scope, clock = { now }) to scope
    }

    private val series =
        listOf(
            ChiakiEntry(5081, 5081, "Bakemonogatari", "TV", 15, 25, AirDate(2009, 7, 3), ChiakiKind.Main, mapOf(11597 to "Sequel")),
            ChiakiEntry(6948, null, "Recap\twith a tab", "TV Special", null, null, null, ChiakiKind.Optional, mapOf(5081 to "Full Story")),
            ChiakiEntry(11597, 11597, "Nisemonogatari", null, 11, 25, AirDate(2012, 1, 8), ChiakiKind.Main),
        )

    @AfterTest
    fun cleanUp() {
        scopes.forEach { it.cancel() }
        folder.deleteRecursively()
    }

    @Test
    fun aKeptSeriesIsFoundByAnyShowInItAfterTheAppRestarts() =
        runBlocking {
            val (first, scope) = store()
            first.keep(series)
            scope.coroutineContext.job.cancelAndJoin()

            val (second, _) = store()

            // A tab in a title would break the line it's kept on, so it's kept as a space.
            val kept = series.map { if (it.malId == 6948) it.copy(title = "Recap with a tab") else it }
            assertEquals(kept, second.series(11597))
            assertEquals(kept, second.series(6948))
            assertNull(second.series(1))
        }

    @Test
    fun aSeriesKeptAWeekAgoIsAskedForAgain() =
        runBlocking {
            val (store, _) = store()
            store.keep(series)

            now += 7 * 24 * 60 * 60 * 1000L

            assertNull(store.series(5081))
        }

    @Test
    fun keepingASeriesAgainReplacesIt() =
        runBlocking {
            val (store, _) = store()
            store.keep(series)
            store.keep(series.take(2))

            assertEquals(2, store.series(5081)!!.size)
        }
}
