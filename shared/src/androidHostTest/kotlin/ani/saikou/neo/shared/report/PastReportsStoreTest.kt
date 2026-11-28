package ani.saikou.neo.shared.report

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class PastReportsStoreTest {
    private val folder = createTempDirectory("past-reports").toFile()
    private val file = File(folder, "past_reports.preferences_pb")
    private val scopes = mutableListOf<CoroutineScope>()
    private val now = 1_790_000_000_000L

    private fun store(): Pair<PastReportsStore, CoroutineScope> {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        scopes += scope
        return PastReportsStore.at(file.absolutePath, scope, clock = { now }) to scope
    }

    private fun report(code: String) = PastReport(code, now, "playback", "player")

    @AfterTest
    fun cleanUp() {
        scopes.forEach { it.cancel() }
        folder.deleteRecursively()
    }

    @Test
    fun aNewInstallHasNoReports() =
        runBlocking {
            val (store, _) = store()

            assertEquals(emptyList(), store.reports.first())
        }

    @Test
    fun aSentReportIsAdded() =
        runBlocking {
            val (store, _) = store()

            store.add(report("SN-AAAA"))

            assertEquals(listOf(report("SN-AAAA")), store.reports.first())
        }

    @Test
    fun oneReportCanBeDeleted() =
        runBlocking {
            val (store, _) = store()
            store.add(report("SN-AAAA"))
            store.add(report("SN-BBBB"))

            store.delete("SN-AAAA")

            assertEquals(listOf(report("SN-BBBB")), store.reports.first())
        }

    @Test
    fun allCanBeCleared() =
        runBlocking {
            val (store, _) = store()
            store.add(report("SN-AAAA"))
            store.add(report("SN-BBBB"))

            store.clear()

            assertEquals(emptyList(), store.reports.first())
        }

    @Test
    fun reportsAreKeptAfterARestart() =
        runBlocking {
            val (first, scope) = store()
            first.add(report("SN-AAAA"))
            scope.coroutineContext.job.cancelAndJoin()

            val (second, _) = store()

            assertEquals(listOf(report("SN-AAAA")), second.reports.first())
        }
}
