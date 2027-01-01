package ani.saikou.neo.shared.pairing

import ani.saikou.neo.shared.account.AccountStore
import ani.saikou.neo.shared.account.AniListProfile
import ani.saikou.neo.shared.account.AniListToken
import ani.saikou.neo.shared.account.SignInAttempt
import ani.saikou.neo.shared.account.SignInCheck
import ani.saikou.neo.shared.account.SignInStanding
import ani.saikou.neo.shared.account.SignedInAccount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class TvAccountViewModelTest {
    private val main = StandardTestDispatcher()

    @BeforeTest
    fun useTestMain() = Dispatchers.setMain(main)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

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

    @Test
    fun showsTheSavedAccountAndPicksUpANewOneOnRefresh() =
        runTest(main) {
            val store = OneAccount()
            val model = TvAccountViewModel(store, io = main)
            advanceUntilIdle()
            assertNull(model.profile.value)

            val hikari = AniListProfile(7, "Hikari", null)
            store.saveAccount(SignedInAccount(hikari, AniListToken("t", 9_000)))
            model.refresh()
            advanceUntilIdle()
            assertEquals(hikari, model.profile.value)
        }

    @Test
    fun signOutForgetsTheAccountOnThisTv() =
        runTest(main) {
            val store = OneAccount()
            store.saveAccount(SignedInAccount(AniListProfile(7, "Hikari", null), AniListToken("t", 9_000)))
            val model = TvAccountViewModel(store, io = main)
            advanceUntilIdle()

            model.signOut()
            advanceUntilIdle()

            assertNull(store.account)
            assertNull(model.profile.value)
        }

    @Test
    fun theSignInIsOnlyCheckedOnceSettingsAsksAndAgainAfterSigningIn() =
        runTest(main) {
            var checks = 0
            var found = SignInCheck(SignInStanding.ENDED, waiting = 3)
            val model =
                TvAccountViewModel(OneAccount(), io = main, checkAniList = {
                    checks++
                    found
                })
            advanceUntilIdle()
            assertEquals(0, checks)

            model.check()
            advanceUntilIdle()
            assertEquals(found, model.signIn.value)

            found = SignInCheck(SignInStanding.WORKS)
            model.refresh()
            advanceUntilIdle()
            assertEquals(found, model.signIn.value)

            model.signOut()
            advanceUntilIdle()
            assertNull(model.signIn.value)
        }

    @Test
    fun showsWhoMyAnimeListIsConnectedAs() =
        runTest(main) {
            var mal: String? = null
            val model = TvAccountViewModel(OneAccount(), io = main, readMalUser = { mal })
            advanceUntilIdle()
            assertNull(model.malUser.value)

            mal = "kemuri_ml"
            model.refresh()
            advanceUntilIdle()
            assertEquals("kemuri_ml", model.malUser.value)
        }

    @Test
    fun removeMyAnimeListForgetsItAndKeepsAniList() =
        runTest(main) {
            val store = OneAccount()
            val hikari = AniListProfile(7, "Hikari", null)
            store.saveAccount(SignedInAccount(hikari, AniListToken("t", 9_000)))
            var mal: String? = "kemuri_ml"
            val model = TvAccountViewModel(store, io = main, readMalUser = { mal }, removeMal = { mal = null })
            advanceUntilIdle()

            model.removeMal()
            advanceUntilIdle()

            assertNull(mal)
            assertNull(model.malUser.value)
            assertEquals(hikari, model.profile.value)
        }

    @Test
    fun signOutRemovesMyAnimeListToo() =
        runTest(main) {
            val store = OneAccount()
            store.saveAccount(SignedInAccount(AniListProfile(7, "Hikari", null), AniListToken("t", 9_000)))
            var mal: String? = "kemuri_ml"
            val model = TvAccountViewModel(store, io = main, readMalUser = { mal }, removeMal = { mal = null })
            advanceUntilIdle()

            model.signOut()
            advanceUntilIdle()

            assertNull(store.account)
            assertNull(mal)
            assertNull(model.malUser.value)
        }

    @Test
    fun aMyAnimeListConnectionFromThePhoneShowsWhileTheScreenIsOpen() =
        runTest(main) {
            val store = OneAccount()
            store.saveAccount(SignedInAccount(AniListProfile(7, "Hikari", null), AniListToken("t", 9_000)))
            var mal: String? = null
            val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
            val model = TvAccountViewModel(store, io = main, readMalUser = { mal }, malChanges = changes)
            advanceUntilIdle()
            assertNull(model.malUser.value)

            // A phone connects MyAnimeList while Settings > Connections is open, with no refresh from the screen.
            mal = "kemuri_ml"
            changes.tryEmit(Unit)
            advanceUntilIdle()
            assertEquals("kemuri_ml", model.malUser.value)

            // And when the TV drops it, such as when MyAnimeList refuses the token, the screen follows.
            mal = null
            changes.tryEmit(Unit)
            advanceUntilIdle()
            assertNull(model.malUser.value)
        }

    @Test
    fun aConnectionArrivingAfterSignOutDoesNotShowMyAnimeList() =
        runTest(main) {
            val store = OneAccount()
            store.saveAccount(SignedInAccount(AniListProfile(7, "Hikari", null), AniListToken("t", 9_000)))
            var mal: String? = "kemuri_ml"
            val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
            val model = TvAccountViewModel(store, io = main, readMalUser = { mal }, removeMal = { mal = null }, malChanges = changes)
            advanceUntilIdle()

            model.signOut()
            changes.tryEmit(Unit)
            advanceUntilIdle()

            assertNull(model.profile.value)
            assertNull(model.malUser.value)
        }

    // Until then, nobody signed in and not read yet look the same.
    @Test
    fun saysWhenTheAccountHasBeenRead() =
        runTest(main) {
            val model = TvAccountViewModel(OneAccount(), io = main)
            assertEquals(false, model.read.value)

            advanceUntilIdle()

            assertEquals(true, model.read.value)
            assertNull(model.profile.value)
        }
}
