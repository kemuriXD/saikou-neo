package ani.saikou.neo.shared.report

import ani.saikou.neo.shared.crash.CrashContext
import ani.saikou.neo.shared.crash.CrashLogScrubber
import ani.saikou.neo.shared.crash.RecordingReporter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BugReportsTest {
    private class Recording(
        override val canSend: Boolean = true,
    ) : BugReportSender {
        var sent: BugReport? = null
        var details: ReportDetails? = null

        override suspend fun send(report: BugReport): SendResult {
            sent = report
            return SendResult.Sent("SN-2345")
        }

        override suspend fun sendDetails(details: ReportDetails): SendResult {
            this.details = details
            return SendResult.Sent(details.code)
        }
    }

    private fun reports(sender: BugReportSender) =
        BugReports(
            sender = sender,
            scrubber = CrashLogScrubber(),
            device = { mapOf("model" to "AFTMM") },
            account = { ReportAccount("7", "kemuri") },
            log = { "2026-11-24T10:00:00Z I App: Started" },
        )

    // Another test class's player can leave what it was playing behind.
    @BeforeTest
    @AfterTest
    fun reset() = CrashContext.reset()

    @Test
    fun aBuildWithoutFirebaseSaysReportsCantBeSent() =
        runTest {
            val reports = reports(NoBugReportSender)

            assertFalse(reports.canSend)
            assertEquals(SendResult.Unavailable, reports.send("playback", "", null))
        }

    @Test
    fun aBuildWithoutFirebaseCantAddDetails() =
        runTest {
            assertEquals(SendResult.Unavailable, reports(NoBugReportSender).sendDetails("SN-4K7QX", SECRET, "Froze", emptyList()))
        }

    @Test
    fun detailsGoWithTheReportCodeAndSecretAndNothingElse() =
        runTest {
            val sender = Recording()

            val result = reports(sender).sendDetails("SN-4K7QX", SECRET, "Froze after the opening", listOf(byteArrayOf(5)))

            assertEquals(SendResult.Sent("SN-4K7QX"), result)
            val details = sender.details!!
            assertEquals("SN-4K7QX", details.code)
            assertEquals(SECRET, details.secret)
            assertEquals("Froze after the opening", details.description)
            assertTrue(byteArrayOf(5).contentEquals(details.screenshots.single()))
        }

    @Test
    fun aSentReportStoresOnlyTheHashOfTheSecretItGives() =
        runTest {
            val sender = Recording()

            val result = assertIs<SendResult.Sent>(reports(sender).send("playback", "", null))

            val secret = assertNotNull(result.secret)
            assertTrue(REPORT_SECRET.matches(secret))
            val hash = MessageDigest.getInstance("SHA-256").digest(secret.encodeToByteArray())
            assertTrue(hash.contentEquals(sender.sent!!.secretHash))
        }

    @Test
    fun eachReportHasItsOwnSecret() =
        runTest {
            val reports = reports(Recording())

            val first = assertIs<SendResult.Sent>(reports.send("playback", "", null)).secret
            val second = assertIs<SendResult.Sent>(reports.send("playback", "", null)).secret

            assertNotEquals(first, second)
        }

    @Test
    fun detailsNeedASecretOfTheRightShape() =
        runTest {
            val sender = Recording()

            val result = reports(sender).sendDetails("SN-4K7QX", "short", "Froze", emptyList())

            assertEquals(SendResult.Failed, result)
            assertNull(sender.details)
        }

    @Test
    fun aPhoneReportCarriesItsScreenshots() =
        runTest {
            val sender = Recording()

            reports(sender).send("display", "Text cut off", screenshot = null, screenshots = listOf(byteArrayOf(1), byteArrayOf(2)))

            assertEquals(listOf(1.toByte(), 2.toByte()), sender.sent!!.screenshots.map { it.single() })
        }

    @Test
    fun sendsWhatTheAppKnows() =
        runTest {
            CrashContext.install(RecordingReporter(), CrashLogScrubber())
            CrashContext.screen("details")
            val sender = Recording()

            val result = reports(sender).send("sync", "Lost my progress", byteArrayOf(9))

            assertEquals("SN-2345", assertIs<SendResult.Sent>(result).code)
            val report = assertIs<BugReport>(sender.sent)
            assertEquals("sync", report.category)
            assertEquals("Lost my progress", report.description)
            assertEquals(mapOf("model" to "AFTMM"), report.device)
            assertEquals(mapOf("screen" to "details"), report.context)
            assertEquals(ReportAccount("7", "kemuri"), report.account)
            assertTrue(byteArrayOf(9).contentEquals(report.screenshot))
            val log = GZIPInputStream(report.log.inputStream()).bufferedReader().readText()
            assertEquals("2026-11-24T10:00:00Z I App: Started\n", log)
        }

    @Test
    fun signedOutReportsHaveNoAccount() =
        runTest {
            val sender = Recording()
            BugReports(sender, CrashLogScrubber(), { emptyMap() }, { null }, { "" }).send("other", "", null)

            assertNull(sender.sent?.account)
        }

    @Test
    fun aReportCanCarryAnotherLog() =
        runTest {
            val sender = Recording()

            reports(sender).send("crash", "", null, log = { "2026-11-24T09:00:00Z E App: Crashed" })

            val log = GZIPInputStream(sender.sent!!.log.inputStream()).bufferedReader().readText()
            assertEquals("2026-11-24T09:00:00Z E App: Crashed\n", log)
        }

    @Test
    fun aReportCanCarryTheContextOfAnEarlierScreen() =
        runTest {
            CrashContext.install(RecordingReporter(), CrashLogScrubber())
            CrashContext.screen("settings")
            val sender = Recording()

            reports(sender).send("display", "", null, context = mapOf("screen" to "home"))

            assertEquals(mapOf("screen" to "home"), sender.sent?.context)
        }

    private class Past : PastReports {
        val kept = MutableStateFlow(emptyList<PastReport>())
        override val reports: Flow<List<PastReport>> = kept

        override suspend fun add(report: PastReport) {
            kept.value += report
        }

        override suspend fun delete(code: String) = Unit

        override suspend fun clear() = Unit
    }

    private class Answering(
        private val result: SendResult,
    ) : BugReportSender {
        override val canSend = true

        override suspend fun send(report: BugReport) = result
    }

    private fun remembering(
        sender: BugReportSender,
        past: PastReports,
    ) = BugReports(
        sender = sender,
        scrubber = CrashLogScrubber(),
        device = { emptyMap() },
        account = { null },
        log = { "" },
        past = past,
        clock = { 1_790_000_000_000L },
    )

    @Test
    fun aSentReportIsAddedToPastReports() =
        runTest {
            val past = Past()

            remembering(Recording(), past).send("display", "", null, context = mapOf("screen" to "home", "episode" to "3"))

            assertEquals(listOf(PastReport("SN-2345", 1_790_000_000_000L, "display", "home")), past.kept.value)
        }

    @Test
    fun aReportWithoutAScreenIsAddedWithoutOne() =
        runTest {
            val past = Past()

            remembering(Recording(), past).send("crash", "", null, context = emptyMap())

            assertEquals(listOf(PastReport("SN-2345", 1_790_000_000_000L, "crash", null)), past.kept.value)
        }

    @Test
    fun aReportThatDidntSendIsntAdded() =
        runTest {
            val past = Past()

            for (result in listOf(SendResult.Failed, SendResult.Wait(ReportWait.MINUTE), SendResult.Unavailable)) {
                remembering(Answering(result), past).send("sync", "", null, context = emptyMap())
            }

            assertEquals(emptyList(), past.kept.value)
        }

    @Test
    fun thePreviewShowsTheDeviceAndAccountAReportWouldTake() =
        runTest {
            val preview = reports(Recording()).preview()

            assertEquals(mapOf("model" to "AFTMM"), preview.device)
            assertEquals(ReportAccount("7", "kemuri"), preview.account)
        }

    private companion object {
        const val SECRET = "ntQLaE2e5-Fh7yzLq2ToHhX4obE3Ih49lXuzDpOtkg8"
    }
}
