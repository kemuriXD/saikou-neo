package ani.saikou.neo.shared.library

import ani.saikou.neo.shared.account.AniListProfile
import ani.saikou.neo.shared.account.AniListToken
import ani.saikou.neo.shared.account.ListChange
import ani.saikou.neo.shared.account.ListStatus
import ani.saikou.neo.shared.account.SignedInAccount
import ani.saikou.neo.shared.catalogue.AniListError
import ani.saikou.neo.shared.catalogue.AniListResult
import ani.saikou.neo.shared.catalogue.AnimeTitle
import ani.saikou.neo.shared.catalogue.LoadProblem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelTest {
    private val main: TestDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun useTestMain() = Dispatchers.setMain(main)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private val now = 1_800_000_000L
    private val account = SignedInAccount(AniListProfile(7, "Kemuri", null), AniListToken("t", now + 3600))
    private val profile = LibraryProfile(7, "Kemuri", null, "banner.jpg", ScoreFormat.POINT_10, 100, 2400)

    private fun show(
        id: Int,
        title: String,
        status: ListStatus = ListStatus.WATCHING,
        updatedAt: Long? = null,
    ) = LibraryShow(id, AnimeTitle(null, title, null), null, status, 0, 0.0, 12, false, null, null, updatedAt)

    private val library =
        Library(
            profile,
            listOf(
                show(1, "Beta", updatedAt = 100),
                show(2, "Alpha", updatedAt = 200),
                show(3, "Gamma", status = ListStatus.PLANNING),
            ),
        )

    private class FakeClient(
        var answer: AniListResult<Library>,
    ) : LibraryClient {
        val users = mutableListOf<Int>()

        override suspend fun library(
            token: AniListToken,
            userId: Int,
        ): AniListResult<Library> {
            users += userId
            return answer
        }
    }

    private class FakeChoices(
        var saved: LibraryChoice? = null,
    ) : LibraryChoices {
        override suspend fun libraryChoice(): LibraryChoice? = saved

        override suspend fun saveLibraryChoice(choice: LibraryChoice) {
            saved = choice
        }
    }

    private fun viewModel(
        client: LibraryClient,
        choices: FakeChoices = FakeChoices(),
        signedIn: SignedInAccount? = account,
        changes: MutableSharedFlow<ListChange> = MutableSharedFlow(),
    ) = LibraryViewModel({ signedIn }, client, choices, changes) { now }

    @Test
    fun readsTheListsWithTheirCountsAndTheProfile() =
        runTest(main) {
            val client = FakeClient(AniListResult.Success(library))

            val vm = viewModel(client)
            advanceUntilIdle()

            assertEquals(listOf(7), client.users)
            val ready = assertIs<LibraryContent.Ready>(vm.state.value.content)
            assertEquals(profile, ready.profile)
            assertEquals(2, ready.counts.getValue(LibraryList.WATCHING))
            assertEquals(1, ready.counts.getValue(LibraryList.PLANNING))
            assertEquals(listOf(2, 1), ready.shows.map { it.id })
            assertEquals(now, ready.syncedAt)
        }

    @Test
    fun startsWithTheSavedChoice() =
        runTest(main) {
            val saved = LibraryChoice(LibraryList.PLANNING, LibraryFilter.ALL, LibrarySort.TITLE)

            val vm = viewModel(FakeClient(AniListResult.Success(library)), FakeChoices(saved))
            advanceUntilIdle()

            assertEquals(saved, vm.state.value.choice)
            assertEquals(listOf(3), assertIs<LibraryContent.Ready>(vm.state.value.content).shows.map { it.id })
        }

    @Test
    fun pickingAListFilterOrSortShowsItAndSavesIt() =
        runTest(main) {
            val choices = FakeChoices()
            val vm = viewModel(FakeClient(AniListResult.Success(library)), choices)
            advanceUntilIdle()

            vm.sort(LibrarySort.TITLE)
            vm.filter(LibraryFilter.AIRING)
            vm.pick(LibraryList.COMPLETED)
            advanceUntilIdle()

            val expected = LibraryChoice(LibraryList.COMPLETED, LibraryFilter.AIRING, LibrarySort.TITLE)
            assertEquals(expected, vm.state.value.choice)
            assertEquals(expected, choices.saved)
            assertEquals(emptyList(), assertIs<LibraryContent.Ready>(vm.state.value.content).shows)
        }

    @Test
    fun anEmptyListIsReadyWithNoShows() =
        runTest(main) {
            val vm = viewModel(FakeClient(AniListResult.Success(Library(profile, emptyList()))))
            advanceUntilIdle()

            val ready = assertIs<LibraryContent.Ready>(vm.state.value.content)
            assertEquals(emptyList(), ready.shows)
            assertEquals(0, ready.counts.getValue(LibraryList.WATCHING))
        }

    @Test
    fun aFailedReadSaysWhyAndTryAgainReadsAgain() =
        runTest(main) {
            val client = FakeClient(AniListResult.Failure(AniListError.Http(500)))
            val vm = viewModel(client)
            advanceUntilIdle()

            assertEquals(LibraryContent.Failed(LoadProblem.OTHER), vm.state.value.content)

            client.answer = AniListResult.Success(library)
            vm.retry()
            advanceUntilIdle()

            assertIs<LibraryContent.Ready>(vm.state.value.content)
            assertEquals(2, client.users.size)
        }

    @Test
    fun noNetworkIsItsOwnProblem() =
        runTest(main) {
            val vm = viewModel(FakeClient(AniListResult.Failure(AniListError.Network("down"))))
            advanceUntilIdle()

            assertEquals(LibraryContent.Failed(LoadProblem.NO_NETWORK), vm.state.value.content)
        }

    @Test
    fun signedOutOrAnExpiredTokenAsksNothing() =
        runTest(main) {
            val expired = SignedInAccount(account.profile, AniListToken("t", now - 1))
            for (signedIn in listOf(null, expired)) {
                val client = FakeClient(AniListResult.Success(library))
                val vm = viewModel(client, signedIn = signedIn)
                advanceUntilIdle()

                assertEquals(LibraryContent.SignedOut, vm.state.value.content)
                assertEquals(emptyList(), client.users)
            }
        }

    @Test
    fun aTokenAniListRefusesIsSignedOut() =
        runTest(main) {
            val vm = viewModel(FakeClient(AniListResult.Failure(AniListError.SignedOut)))
            advanceUntilIdle()

            assertEquals(LibraryContent.SignedOut, vm.state.value.content)
        }

    @Test
    fun aChangeFromThisTvReadsTheListsAgainWithoutLosingThem() =
        runTest(main) {
            val changes = MutableSharedFlow<ListChange>()
            val client = FakeClient(AniListResult.Success(library))
            val vm = viewModel(client, changes = changes)
            advanceUntilIdle()

            client.answer = AniListResult.Failure(AniListError.Network("down"))
            changes.emit(ListChange(1, ListStatus.COMPLETED, 7))
            advanceUntilIdle()

            assertEquals(2, client.users.size)
            assertEquals(listOf(2, 1), assertIs<LibraryContent.Ready>(vm.state.value.content).shows.map { it.id })

            client.answer = AniListResult.Success(Library(profile, listOf(show(1, "Beta", ListStatus.COMPLETED))))
            changes.emit(ListChange(1, ListStatus.COMPLETED, 7))
            advanceUntilIdle()

            val ready = assertIs<LibraryContent.Ready>(vm.state.value.content)
            assertEquals(emptyList(), ready.shows)
            assertEquals(1, ready.counts.getValue(LibraryList.COMPLETED))
        }
}
