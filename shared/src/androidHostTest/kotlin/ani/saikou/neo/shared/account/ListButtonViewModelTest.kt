package ani.saikou.neo.shared.account

import ani.saikou.neo.shared.library.EntryDetails
import ani.saikou.neo.shared.library.ScoreFormat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class ListButtonViewModelTest {
    @BeforeTest
    fun useTestMain() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun resetTestMain() = Dispatchers.resetMain()

    private class FakeEntries(
        var read: OnYourList? = OnYourList(7, ShowEntry(12, ListEntry(ListStatus.WATCHING, 3, true))),
    ) : YourListEntries {
        var answer = CompletableDeferred<Boolean>(true)
        override val changes = MutableSharedFlow<ListChange>(extraBufferCapacity = 4)
        val edits = mutableListOf<MalChange>()
        val sent = mutableListOf<Triple<String, ListStatus?, Int>>()

        override suspend fun entry(animeId: Int) = read

        override suspend fun changeProgress(
            animeId: Int,
            to: Int,
            forUser: Int,
        ): Boolean = answer.await()

        override suspend fun changeScore(
            animeId: Int,
            score: Int,
            forUser: Int,
        ): Boolean = answer.await()

        override suspend fun changeEntry(
            animeId: Int,
            changes: List<MalChange>,
            forUser: Int,
        ): Boolean {
            edits += changes
            return answer.await()
        }

        override suspend fun changeStatus(
            animeId: Int,
            to: ListStatus,
            forUser: Int,
        ): Boolean {
            sent += Triple("status", to, forUser)
            return answer.await()
        }

        override suspend fun remove(
            animeId: Int,
            forUser: Int,
        ): Boolean {
            sent += Triple("remove", null, forUser)
            return answer.await()
        }
    }

    @Test
    fun theButtonShowsTheStatusOnTheList() =
        runTest {
            val model = ListButtonViewModel(101, FakeEntries())

            assertEquals(ListButtonState.Shown(ListStatus.WATCHING, episodes = 12), model.shown())
        }

    @Test
    fun aShowNotOnTheListOffersToAddIt() =
        runTest {
            val model = ListButtonViewModel(101, FakeEntries(OnYourList(7, ShowEntry(null, null))))

            assertEquals(ListButtonState.Shown(null, episodes = null), model.shown())
        }

    // Signed out, or AniList couldn't say.
    @Test
    fun withNoEntryThereIsNoButton() =
        runTest {
            assertEquals(ListButtonState.Hidden, ListButtonViewModel(101, FakeEntries(read = null)).state.value)
        }

    @Test
    fun aPickedStatusShowsStraightAwayAndIsSentForTheUserWhoseListWasRead() =
        runTest {
            val entries = FakeEntries().apply { answer = CompletableDeferred<Boolean>() }
            val model = ListButtonViewModel(101, entries)

            model.pick(ListStatus.COMPLETED)

            assertEquals(ListButtonState.Shown(ListStatus.COMPLETED, 12), model.shown())
            assertEquals(listOf<Triple<String, ListStatus?, Int>>(Triple("status", ListStatus.COMPLETED, 7)), entries.sent)
        }

    @Test
    fun aStatusAniListDoesntTakeGoesBack() =
        runTest {
            val entries = FakeEntries().apply { answer = CompletableDeferred<Boolean>(false) }
            val model = ListButtonViewModel(101, entries)

            model.pick(ListStatus.PAUSED)

            assertEquals(ListButtonState.Shown(ListStatus.WATCHING, 12), model.shown())
        }

    @Test
    fun removingOffersToAddItAgain() =
        runTest {
            val entries = FakeEntries()
            val model = ListButtonViewModel(101, entries)

            model.remove()

            assertEquals(ListButtonState.Shown(null, 12), model.shown())
            assertEquals(listOf<Triple<String, ListStatus?, Int>>(Triple("remove", null, 7)), entries.sent)
        }

    @Test
    fun theSameStatusAgainSendsNothing() =
        runTest {
            val entries = FakeEntries()

            ListButtonViewModel(101, entries).pick(ListStatus.WATCHING)

            assertEquals(emptyList<Triple<String, ListStatus?, Int>>(), entries.sent)
        }

    // Home's button stays behind Details, so a change there shows when Details closes.
    @Test
    fun aChangeFromAnotherButtonForTheShowShows() =
        runTest {
            val entries = FakeEntries()
            val model = ListButtonViewModel(101, entries)

            entries.changes.emit(ListChange(202, ListStatus.DROPPED, userId = 7))
            entries.changes.emit(ListChange(101, ListStatus.PAUSED, userId = 8))
            assertEquals(ListButtonState.Shown(ListStatus.WATCHING, 12), model.shown())

            entries.changes.emit(ListChange(101, null, userId = 7))
            assertEquals(ListButtonState.Shown(null, 12), model.shown())
        }

    /** The state without the entry, which the edit panel's own tests are about. */
    private fun ListButtonViewModel.shown() = (state.value as ListButtonState.Shown).copy(entry = null)

    private val scored =
        OnYourList(7, ShowEntry(12, ListEntry(ListStatus.WATCHING, 3, true, score = 80), scoreFormat = ScoreFormat.POINT_10))

    private fun ListButtonViewModel.entry() = (state.value as ListButtonState.Shown).entry

    @Test
    fun theEntryHasItsProgressAndItsScoreInTheUsersFormat() =
        runTest {
            val entry = ListButtonViewModel(101, FakeEntries(scored)).entry()

            assertEquals(3, entry?.progress)
            assertEquals(8.0, entry?.score)
            assertEquals(ScoreFormat.POINT_10, entry?.scoreFormat)
        }

    @Test
    fun whatTheEditPanelChangesShowsStraightAwayAndGoesBackIfItIsntTaken() =
        runTest {
            val entries = FakeEntries(scored).apply { answer = CompletableDeferred<Boolean>() }
            val model = ListButtonViewModel(101, entries)

            model.save(model.entry()!!.copy(score = 9.0))

            assertEquals(listOf<MalChange>(MalChange.Scored(90)), entries.edits)
            assertEquals(9.0, model.entry()?.score)
            entries.answer.complete(false)
            assertEquals(8.0, model.entry()?.score)
        }

    @Test
    fun theEntryHasItsDatesAndFollowsAChangeToThem() =
        runTest {
            val read = ListEntry(ListStatus.WATCHING, 3, true, repeat = 1, startedAt = EntryDate(2026, 1, 16), private = true)
            val entries = FakeEntries(OnYourList(7, ShowEntry(12, read)))
            val model = ListButtonViewModel(101, entries)
            val was = EntryDetails(EntryDate(2026, 1, 16), null, rewatches = 1, private = true)
            assertEquals(was, model.entry()?.details)

            val now = was.copy(finished = EntryDate(2027, 1, 1))
            entries.changes.emit(ListChange(101, ListStatus.COMPLETED, userId = 7, progress = 12, details = now))

            assertEquals(now, model.entry()?.details)
        }
}
