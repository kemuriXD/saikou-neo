package ani.saikou.neo.shared.setup

import androidx.lifecycle.viewModelScope
import ani.saikou.neo.shared.account.AccountStore
import ani.saikou.neo.shared.account.AniListProfile
import ani.saikou.neo.shared.account.AniListToken
import ani.saikou.neo.shared.account.SignInAttempt
import ani.saikou.neo.shared.account.SignedInAccount
import ani.saikou.neo.shared.playback.SkipChoice
import ani.saikou.neo.shared.settings.NextEpisode
import ani.saikou.neo.shared.settings.Settings
import ani.saikou.neo.shared.settings.SettingsStore
import ani.saikou.neo.shared.settings.SubOrDub
import ani.saikou.neo.shared.sources.InstalledSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SetupViewModelTest {
    private val folder = createTempDirectory("setup").toFile()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val store = SettingsStore.at(File(folder, "settings.preferences_pb").absolutePath, scope)
    private val accounts = OneAccount()
    private val sources = MutableStateFlow<List<InstalledSource>?>(emptyList())
    private val viewModels = mutableListOf<SetupViewModel>()

    private fun viewModel() = SetupViewModel(store, accounts, sources, Dispatchers.Unconfined).also { viewModels += it }

    @BeforeTest
    fun useTestMain() = Dispatchers.setMain(UnconfinedTestDispatcher())

    // The view models and the file's scope end while Main is still the test's.
    @AfterTest
    fun cleanUp() {
        runBlocking {
            viewModels.forEach {
                it.viewModelScope.coroutineContext.job
                    .cancelAndJoin()
            }
            scope.coroutineContext.job.cancelAndJoin()
        }
        Dispatchers.resetMain()
        folder.deleteRecursively()
    }

    // The file is read and written on real threads, so a test waits for them, but never for long.
    private fun withinSeconds(test: suspend () -> Unit) = runBlocking { withTimeout(5_000) { test() } }

    private suspend fun SetupViewModel.await(wanted: (SetupState) -> Boolean = { true }): SetupState = state.filterNotNull().first(wanted)

    @Test
    fun startsAtTheWelcomeWithTheCurrentSettings() =
        withinSeconds {
            store.update { it.copy(subOrDub = SubOrDub.DUB, nextEpisode = NextEpisode.AFTER_10) }

            val state = viewModel().await()

            assertFalse(state.done)
            assertEquals(SetupStep.WELCOME, state.step)
            assertEquals(SubOrDub.DUB, state.settings.subOrDub)
            assertEquals(OpeningsAndEndings.Both(SkipChoice.Ask), state.openingsAndEndings)
            assertEquals(SkipChoice.entries.map(OpeningsAndEndings::Both), state.openingsAndEndingsChoices)
        }

    @Test
    fun choicesAreSaved() =
        withinSeconds {
            val viewModel = viewModel()

            viewModel.chooseSubOrDub(SubOrDub.SUB)
            viewModel.chooseOpeningsAndEndings(OpeningsAndEndings.Both(SkipChoice.SkipOnItsOwn))
            viewModel.chooseNextEpisode(NextEpisode.OFF)

            val wanted =
                Settings(
                    subOrDub = SubOrDub.SUB,
                    skipOpenings = SkipChoice.SkipOnItsOwn,
                    skipEndings = SkipChoice.SkipOnItsOwn,
                    nextEpisode = NextEpisode.OFF,
                )
            assertEquals(wanted, viewModel.await { it.settings == wanted }.settings)
        }

    @Test
    fun openingsAndEndingsSetApartAreCustomAndStayApart() =
        withinSeconds {
            store.update { it.copy(skipOpenings = SkipChoice.SkipOnItsOwn, skipEndings = SkipChoice.Ask) }
            val viewModel = viewModel()
            val custom = OpeningsAndEndings.Custom(SkipChoice.SkipOnItsOwn, SkipChoice.Ask)

            val state = viewModel.await()
            assertEquals(custom, state.openingsAndEndings)
            assertEquals(listOf(custom) + SkipChoice.entries.map(OpeningsAndEndings::Both), state.openingsAndEndingsChoices)
            viewModel.chooseOpeningsAndEndings(custom)
            repeat(4) { viewModel.next() }
            viewModel.await { it.done }

            val wanted = Settings(skipOpenings = SkipChoice.SkipOnItsOwn, skipEndings = SkipChoice.Ask)
            assertEquals(wanted, store.settings.first())
        }

    @Test
    fun customIsStillOfferedAfterPickingAnotherAndPutsBothBack() =
        withinSeconds {
            store.update { it.copy(skipOpenings = SkipChoice.SkipOnItsOwn, skipEndings = SkipChoice.Ask) }
            val viewModel = viewModel()
            val custom = OpeningsAndEndings.Custom(SkipChoice.SkipOnItsOwn, SkipChoice.Ask)
            val never = OpeningsAndEndings.Both(SkipChoice.Never)
            viewModel.await()

            viewModel.chooseOpeningsAndEndings(never)
            val picked = viewModel.await { it.openingsAndEndings == never }
            assertEquals(custom, picked.openingsAndEndingsChoices.first())
            assertEquals(Settings(skipOpenings = SkipChoice.Never, skipEndings = SkipChoice.Never), picked.settings)
            viewModel.chooseOpeningsAndEndings(custom)

            viewModel.await { it.openingsAndEndings == custom }
        }

    @Test
    fun runningAgainForgetsAnEarlierCustom() =
        withinSeconds {
            store.update { it.copy(skipEndings = SkipChoice.Never) }
            val viewModel = viewModel()
            viewModel.await()
            viewModel.chooseOpeningsAndEndings(OpeningsAndEndings.Both(SkipChoice.Ask))
            viewModel.skip()
            viewModel.await { it.done }

            viewModel.runAgain()

            val state = viewModel.await { !it.done && it.openingsAndEndingsChoices.size == SkipChoice.entries.size }
            assertEquals(OpeningsAndEndings.Both(SkipChoice.Ask), state.openingsAndEndings)
        }

    @Test
    fun runningAgainOffersCustomWhenTheyDifferNow() =
        withinSeconds {
            val viewModel = viewModel()
            viewModel.skip()
            viewModel.await { it.done }
            store.update { it.copy(skipEndings = SkipChoice.Never) }
            val custom = OpeningsAndEndings.Custom(SkipChoice.Ask, SkipChoice.Never)
            viewModel.await { it.openingsAndEndings == custom }

            viewModel.runAgain()

            val state = viewModel.await { !it.done }
            assertEquals(custom, state.openingsAndEndings)
            assertEquals(custom, state.openingsAndEndingsChoices.first())
        }

    @Test
    fun nextGoesThroughTheStepsAndTheLastOneFinishes() =
        withinSeconds {
            val viewModel = viewModel()
            viewModel.await()

            viewModel.next()
            assertFalse(viewModel.await { it.step == SetupStep.HOW_YOU_WATCH }.done)
            viewModel.next()
            assertFalse(viewModel.await { it.step == SetupStep.ADD_A_SOURCE }.done)
            viewModel.next()
            assertFalse(viewModel.await { it.step == SetupStep.ALL_SET }.done)
            viewModel.next()

            viewModel.await { it.done }
            assertTrue(store.setupDone.first())
        }

    @Test
    fun backGoesOneStepAndSaysWhenThereIsNone() =
        withinSeconds {
            val viewModel = viewModel()
            viewModel.next()

            assertTrue(viewModel.back())
            viewModel.await { it.step == SetupStep.WELCOME }
            assertFalse(viewModel.back())
        }

    @Test
    fun signInOpensYourListAndGoesOnToHowYouWatch() =
        withinSeconds {
            val viewModel = viewModel()

            viewModel.signIn()
            viewModel.await { it.step == SetupStep.YOUR_LIST }
            assertTrue(viewModel.back())
            viewModel.await { it.step == SetupStep.WELCOME }
            viewModel.signIn()
            viewModel.next()

            viewModel.await { it.step == SetupStep.HOW_YOU_WATCH }
            viewModel.back()
            viewModel.await { it.step == SetupStep.WELCOME }
        }

    @Test
    fun skippingMarksSetupDone() =
        withinSeconds {
            val viewModel = viewModel()

            viewModel.skip()

            viewModel.await { it.done }
            assertTrue(store.setupDone.first())
        }

    @Test
    fun runningAgainStartsOverAndLeavesTheSettingsAlone() =
        withinSeconds {
            store.update { it.copy(subOrDub = SubOrDub.SUB, privateMode = true) }
            val viewModel = viewModel()
            repeat(4) { viewModel.next() }
            viewModel.await { it.done }

            viewModel.runAgain()

            val state = viewModel.await { !it.done }
            assertEquals(SetupStep.WELCOME, state.step)
            assertEquals(Settings(subOrDub = SubOrDub.SUB, privateMode = true), store.settings.first())
        }

    @Test
    fun knowsWhoIsSignedInAndSeesASignInOnRefresh() =
        withinSeconds {
            val viewModel = viewModel()
            assertNull(viewModel.await().account)
            val profile = AniListProfile(id = 1, name = "mira", siteUrl = null)
            accounts.account = SignedInAccount(profile, AniListToken("token", 0))

            viewModel.refresh()

            assertEquals(profile, viewModel.await { it.account != null }.account)
        }

    @Test
    fun followsTheInstalledSources() =
        withinSeconds {
            sources.value = null
            val viewModel = viewModel()
            assertNull(viewModel.await().sources)
            val source = InstalledSource(id = "one", name = "One", version = "1")

            sources.value = listOf(source)

            assertEquals(listOf(source), viewModel.await { it.sources != null }.sources)
        }

    private class OneAccount : AccountStore {
        var account: SignedInAccount? = null

        override fun readAccount() = account

        override fun saveAccount(account: SignedInAccount) {
            this.account = account
        }

        override fun clearAccount() {
            account = null
        }

        override fun readAttempt(): SignInAttempt? = null

        override fun saveAttempt(attempt: SignInAttempt) = Unit

        override fun clearAttempt() = Unit
    }
}
