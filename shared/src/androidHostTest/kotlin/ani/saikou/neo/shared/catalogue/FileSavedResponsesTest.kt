package ani.saikou.neo.shared.catalogue

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FileSavedResponsesTest {
    private val dir = createTempDirectory("saved").toFile()
    private var now = 1_000L

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun TestScope.store(maxBytes: Long = 1_000) =
        FileSavedResponses(dir, maxBytes, { now++ }, StandardTestDispatcher(testScheduler))

    @Test
    fun readsBackWhatWasWritten() =
        runTest {
            store().write("trending", "{\"data\":1}")

            assertEquals("{\"data\":1}", store().read("trending"))
        }

    @Test
    fun aNewAnswerReplacesTheOld() =
        runTest {
            store().write("trending", "old")
            store().write("trending", "new")

            assertEquals("new", store().read("trending"))
        }

    @Test
    fun nothingSavedReadsAsNull() =
        runTest {
            assertNull(store().read("details:1"))
        }

    @Test
    fun overTheLimitTheOldestGoFirst() =
        runTest {
            val store = store(maxBytes = 250)
            store.write("a", "x".repeat(100))
            store.write("b", "x".repeat(100))
            store.write("c", "x".repeat(100))

            assertNull(store.read("a"))
            assertEquals(100, store.read("b")?.length)
            assertEquals(100, store.read("c")?.length)
        }

    @Test
    fun aWriteLeftHalfDoneIsCleared() =
        runTest {
            File(dir, "left.json.part").writeText("x")

            store().write("a", "x")

            assertEquals(emptyList(), dir.listFiles()!!.map { it.name }.filter { it.endsWith(".part") })
            assertEquals("x", store().read("a"))
        }

    @Test
    fun keysNeverBecomePaths() =
        runTest {
            store().write("../../escape", "x")

            assertEquals(listOf(dir), dir.walk().filter { it.isDirectory }.toList())
            assertEquals(1, dir.listFiles()!!.size)
        }

    @Test
    fun anUnwritableFolderIsQuiet() =
        runTest {
            val file = File(dir, "file").apply { writeText("") }
            val store = FileSavedResponses(File(file, "inside"), 1_000, { now++ }, StandardTestDispatcher(testScheduler))

            store.write("a", "x")

            assertNull(store.read("a"))
        }
}
