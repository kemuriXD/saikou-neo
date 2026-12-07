package ani.saikou.neo.shared.pairing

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
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PairedPhonesViewModelTest {
    private val main = StandardTestDispatcher()

    private class MemoryPhones(
        var phones: List<PairedPhone> = emptyList(),
    ) : PairedPhoneStore {
        var broken = false

        override fun readPhones(): List<PairedPhone> {
            if (broken) error("Can't read")
            return phones
        }

        override fun savePhones(phones: List<PairedPhone>) {
            this.phones = phones
        }

        override fun updatePhones(change: (List<PairedPhone>) -> List<PairedPhone>) {
            if (broken) error("Can't write")
            phones = change(phones)
        }
    }

    private fun key(n: Int) = IdentityKey(ByteArray(65) { n.toByte() })

    private val pixel = PairedPhone("phone-1", "Pixel 9", key(1), 1_761_868_800)
    private val galaxy = PairedPhone("phone-2", "Galaxy S25", key(2), 1_762_041_600)
    private val pixelRow = PairedPhoneRow("phone-1", "Pixel 9", 1_761_868_800)
    private val galaxyRow = PairedPhoneRow("phone-2", "Galaxy S25", 1_762_041_600)

    @BeforeTest
    fun useTestMain() = Dispatchers.setMain(main)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private fun TestScope.viewModel(store: PairedPhoneStore) = PairedPhonesViewModel(store, io = main).also { advanceUntilIdle() }

    @Test
    fun theListIsUnknownUntilItsRead() {
        val model = PairedPhonesViewModel(MemoryPhones(listOf(pixel)), io = main)

        assertNull(model.state.value.phones)
    }

    @Test
    fun itListsThePhonesNewestFirst() =
        runTest(main) {
            val model = viewModel(MemoryPhones(listOf(pixel, galaxy)))

            assertEquals(listOf(galaxyRow, pixelRow), model.state.value.phones)
        }

    @Test
    fun aListThatCantBeReadShowsNoPhones() =
        runTest(main) {
            val model = viewModel(MemoryPhones(listOf(pixel)).apply { broken = true })

            assertEquals(emptyList(), model.state.value.phones)
        }

    @Test
    fun refreshShowsAPhoneThatPairedSince() =
        runTest(main) {
            val store = MemoryPhones(listOf(pixel))
            val model = viewModel(store)
            store.phones = listOf(pixel, galaxy)

            model.refresh()
            advanceUntilIdle()

            assertEquals(listOf(galaxyRow, pixelRow), model.state.value.phones)
        }

    @Test
    fun removeAsksFirst() =
        runTest(main) {
            val store = MemoryPhones(listOf(pixel, galaxy))
            val model = viewModel(store)

            model.askToRemove("phone-1")
            advanceUntilIdle()

            assertEquals(pixelRow, model.state.value.asking)
            assertEquals(listOf(pixel, galaxy), store.phones)
        }

    @Test
    fun askingAboutAPhoneThatIsntListedDoesNothing() =
        runTest(main) {
            val model = viewModel(MemoryPhones(listOf(pixel)))

            model.askToRemove("phone-9")

            assertNull(model.state.value.asking)
        }

    @Test
    fun removingOnceAskedForgetsThePhone() =
        runTest(main) {
            val store = MemoryPhones(listOf(pixel, galaxy))
            val model = viewModel(store)

            model.askToRemove("phone-1")
            model.remove()
            advanceUntilIdle()

            assertEquals(listOf(galaxy), store.phones)
            assertEquals(listOf(galaxyRow), model.state.value.phones)
            assertNull(model.state.value.asking)
        }

    @Test
    fun removeWithoutAskingDoesNothing() =
        runTest(main) {
            val store = MemoryPhones(listOf(pixel))
            val model = viewModel(store)

            model.remove()
            advanceUntilIdle()

            assertEquals(listOf(pixel), store.phones)
        }

    @Test
    fun keepPutsTheQuestionAway() =
        runTest(main) {
            val store = MemoryPhones(listOf(pixel))
            val model = viewModel(store)

            model.askToRemove("phone-1")
            model.keep()
            advanceUntilIdle()

            assertNull(model.state.value.asking)
            assertEquals(listOf(pixel), store.phones)
        }

    @Test
    fun removingOnlyTakesThatPhoneEvenIfAnotherPairedMeanwhile() =
        runTest(main) {
            val store = MemoryPhones(listOf(pixel))
            val model = viewModel(store)
            model.askToRemove("phone-1")
            store.phones = listOf(pixel, galaxy)

            model.remove()
            advanceUntilIdle()

            assertEquals(listOf(galaxy), store.phones)
            assertEquals(listOf(galaxyRow), model.state.value.phones)
        }

    @Test
    fun aRemoveThatCantBeSavedLeavesTheListAsItWas() =
        runTest(main) {
            val store = MemoryPhones(listOf(pixel))
            val model = viewModel(store)
            model.askToRemove("phone-1")
            store.broken = true

            model.remove()
            advanceUntilIdle()

            assertNull(model.state.value.asking)
            assertTrue(
                model.state.value.phones
                    .orEmpty()
                    .isNotEmpty(),
            )
        }
}
