package ani.saikou.neo.shared.report

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PhoneHandOffTest {
    private val main = StandardTestDispatcher()
    private val phones = FakePhones(listOf("Pixel 9"))

    @BeforeTest
    fun useTestMain() = Dispatchers.setMain(main)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private class FakePhones(
        var names: List<String>,
    ) : PhoneHandOffs {
        val handedOff = mutableListOf<Pair<String, String>>()
        var fails = false

        override suspend fun anyPhone() = names.isNotEmpty()

        override suspend fun handOff(
            code: String,
            secret: String,
        ): List<String> {
            if (fails) error("Storage full")
            if (names.isNotEmpty()) handedOff += code to secret
            return names
        }
    }

    private fun TestScope.sentReport(result: SendResult = SendResult.Sent(CODE, SECRET)): ReportBugViewModel =
        ReportBugViewModel(emptyMap(), preview = { ReportPreview(emptyMap(), null) }, phones = phones) { _, _ ->
            result
        }.also {
            it.pick(ReportCategory.OTHER)
            it.send()
            advanceUntilIdle()
        }

    private fun TestScope.sentPrompt(): ClosedUnexpectedlyViewModel =
        ClosedUnexpectedlyViewModel(UnexpectedCloses(UnexpectedClose(CloseKind.Crash, "R2D2X7KM")), true, phones) { _, _ ->
            SendResult.Sent(CODE, SECRET)
        }.also {
            advanceUntilIdle()
            it.send()
            advanceUntilIdle()
        }

    @Test
    fun withAPairedPhoneTheSentStepOffersIt() =
        runTest(main) {
            assertEquals(ReportStep.Sent(CODE, PhoneHandOff.Ready), sentReport().state.value.step)
        }

    @Test
    fun withNoPairedPhoneTheSentStepOffersPairing() =
        runTest(main) {
            phones.names = emptyList()

            assertEquals(ReportStep.Sent(CODE, PhoneHandOff.NoPhone), sentReport().state.value.step)
        }

    @Test
    fun addDetailsOnMyPhoneHandsTheCodeAndSecretOffAndNamesThePhones() =
        runTest(main) {
            val model = sentReport()

            model.addOnPhone()
            advanceUntilIdle()

            assertEquals(listOf(CODE to SECRET), phones.handedOff)
            assertEquals(ReportStep.Sent(CODE, PhoneHandOff.OnPhone(listOf("Pixel 9"))), model.state.value.step)
        }

    @Test
    fun aPhoneRemovedSinceSendingGetsNothingAndPairingIsOffered() =
        runTest(main) {
            val model = sentReport()
            phones.names = emptyList()

            model.addOnPhone()
            advanceUntilIdle()

            assertTrue(phones.handedOff.isEmpty())
            assertEquals(ReportStep.Sent(CODE, PhoneHandOff.NoPhone), model.state.value.step)
        }

    @Test
    fun ifTheCodeCouldNotBeKeptItIsOfferedAgain() =
        runTest(main) {
            val model = sentReport()
            phones.fails = true

            model.addOnPhone()
            advanceUntilIdle()

            assertEquals(ReportStep.Sent(CODE, PhoneHandOff.Ready), model.state.value.step)
        }

    @Test
    fun addDetailsIsHandedOffOnce() =
        runTest(main) {
            val model = sentReport()

            model.addOnPhone()
            model.addOnPhone()
            advanceUntilIdle()

            assertEquals(listOf(CODE to SECRET), phones.handedOff)
        }

    @Test
    fun aReportSentWithoutASecretCantGoToAPhone() =
        runTest(main) {
            val model = sentReport(SendResult.Sent(CODE))

            model.addOnPhone()
            advanceUntilIdle()

            assertTrue(phones.handedOff.isEmpty())
            assertEquals(ReportStep.Sent(CODE, PhoneHandOff.NoPhone), model.state.value.step)
        }

    @Test
    fun theClosedPromptFollowsTheSameRule() =
        runTest(main) {
            val model = sentPrompt()
            assertEquals(ClosedPrompt.Sent(CODE, PhoneHandOff.Ready), model.state.value)

            model.addOnPhone()
            advanceUntilIdle()

            assertEquals(listOf(CODE to SECRET), phones.handedOff)
            assertEquals(ClosedPrompt.Sent(CODE, PhoneHandOff.OnPhone(listOf("Pixel 9"))), model.state.value)
            phones.names = emptyList()
            assertEquals(ClosedPrompt.Sent(CODE, PhoneHandOff.NoPhone), sentPrompt().state.value)
        }

    private companion object {
        const val CODE = "SN-4K7QX"
        const val SECRET = "a-secret"
    }
}
