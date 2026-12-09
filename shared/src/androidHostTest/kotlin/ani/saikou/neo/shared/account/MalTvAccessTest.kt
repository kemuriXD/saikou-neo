package ani.saikou.neo.shared.account

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MalTvAccessTest {
    private val now = 1_000_000L
    private val user = MalProfile(3_000_000_000, "kemuri")

    private class MemoryStore(
        var account: MalAccount?,
    ) : MalAccountStore {
        override fun readMalAccount(): MalAccount? = account

        override fun saveMalAccount(account: MalAccount): Boolean {
            this.account = account
            return true
        }

        override fun clearMalAccount() {
            account = null
        }
    }

    private fun account(expiresIn: Long) = MalAccount(user, MalToken("access", "refresh", now + expiresIn), aniListUserId = 1)

    private fun access(
        store: MalAccountStore,
        aniListUser: Int? = 1,
        refresh: suspend (MalToken) -> MalResult<MalToken>,
    ) = MalTvAccess(store, { aniListUser }, refresh) { now }

    private val refreshed = MalToken("new-access", "new-refresh", now + 2_592_000)

    @Test
    fun theConnectedUserIsOnlyTheOneKeptForWhoIsSignedIn() {
        val store = MemoryStore(account(expiresIn = 10 * 86_400))

        assertEquals(user, store.connectedUser(aniListUser = 1))
        assertNull(store.connectedUser(aniListUser = 2))
        assertNull(store.connectedUser(aniListUser = null))
        assertNull(MemoryStore(null).connectedUser(aniListUser = 1))
    }

    @Test
    fun removingForgetsTheAccount() =
        runBlocking {
            val store = MemoryStore(account(expiresIn = 10 * 86_400))

            val told = async(start = CoroutineStart.UNDISPATCHED) { malAccountChanges.first() }

            store.removeMalAccount()

            assertNull(store.account)
            told.await()
        }

    @Test
    fun noAccountMeansNotSignedIn() =
        runBlocking {
            assertNull(access(MemoryStore(null)) { error("No refresh") }.signedIn(refresh = false))
        }

    @Test
    fun aTokenWithTimeLeftIsUsedAsItIs() =
        runBlocking {
            val signedIn = access(MemoryStore(account(expiresIn = 10 * 86_400))) { error("No refresh") }.signedIn(refresh = false)

            assertEquals(3_000_000_000, signedIn?.userId)
            assertEquals("access", signedIn?.accessToken)
        }

    @Test
    fun aTokenAboutToRunOutIsRefreshedAndTheNewOneKept() =
        runBlocking {
            val store = MemoryStore(account(expiresIn = 3_600))
            var sent: MalToken? = null

            val signedIn =
                access(store) {
                    sent = it
                    MalResult.Success(refreshed)
                }.signedIn(refresh = false)

            assertEquals("refresh", sent?.refreshToken)
            assertEquals("new-access", signedIn?.accessToken)
            assertEquals("new-refresh", store.account?.token?.refreshToken)
            assertEquals(user, store.account?.profile)
        }

    @Test
    fun aRefusedTokenIsRefreshedEvenWithTimeLeft() =
        runBlocking {
            val store = MemoryStore(account(expiresIn = 10 * 86_400))

            val signedIn = access(store) { MalResult.Success(refreshed) }.signedIn(refresh = true)

            assertEquals("new-access", signedIn?.accessToken)
        }

    @Test
    fun aRefusedRefreshForgetsTheAccount() =
        runBlocking {
            val store = MemoryStore(account(expiresIn = 10 * 86_400))

            val signedIn = access(store) { MalResult.Failure(MalError.InvalidGrant) }.signedIn(refresh = true)

            assertNull(signedIn)
            assertNull(store.account)
        }

    @Test
    fun anEarlyRefreshThatCantReachMyAnimeListKeepsUsingTheToken() =
        runBlocking {
            val store = MemoryStore(account(expiresIn = 3_600))

            val signedIn = access(store) { MalResult.Failure(MalError.Network("offline")) }.signedIn(refresh = false)

            assertEquals("access", signedIn?.accessToken)
            assertEquals("refresh", store.account?.token?.refreshToken)
        }

    @Test
    fun aFailedRefreshWaitsFiveMinutesBeforeTheNextTry() =
        runBlocking {
            // Every AniList read asks for the account, so without a wait a failing refresh would go out each time.
            val store = MemoryStore(account(expiresIn = 3_600))
            var clock = now
            var calls = 0
            val access =
                MalTvAccess(store, { 1 }, {
                    calls++
                    MalResult.Failure(MalError.Network("offline"))
                }) { clock }

            access.signedIn(refresh = false)
            clock += 299
            assertEquals("access", access.signedIn(refresh = false)?.accessToken)
            assertNull(access.signedIn(refresh = true))
            assertEquals(1, calls)

            clock += 1
            access.signedIn(refresh = false)
            assertEquals(2, calls)
        }

    @Test
    fun aRefreshThatFailsAfterTheTokenWasRefusedGivesNothingAndKeepsTheAccount() =
        runBlocking {
            val store = MemoryStore(account(expiresIn = 10 * 86_400))

            val signedIn = access(store) { MalResult.Failure(MalError.Network("offline")) }.signedIn(refresh = true)

            assertNull(signedIn)
            assertEquals("refresh", store.account?.token?.refreshToken)
        }

    @Test
    fun anExpiredTokenThatCantBeRefreshedGivesNothing() =
        runBlocking {
            val store = MemoryStore(account(expiresIn = -10))

            assertNull(access(store) { MalResult.Failure(MalError.Http(500)) }.signedIn(refresh = false))
        }

    @Test
    fun twoCallersAtOnceSpendTheRefreshTokenOnce() =
        runBlocking {
            // A refresh revokes the old refresh token, so a second refresh with it would forget the account.
            val store = MemoryStore(account(expiresIn = 3_600))
            val gate = CompletableDeferred<Unit>()
            var calls = 0
            val access =
                access(store) {
                    calls++
                    gate.await()
                    if (it.refreshToken == "refresh") MalResult.Success(refreshed) else MalResult.Failure(MalError.InvalidGrant)
                }

            val both = List(2) { async { access.signedIn(refresh = false) } }
            gate.complete(Unit)

            assertEquals(listOf("new-access", "new-access"), both.awaitAll().map { it?.accessToken })
            assertEquals(1, calls)
        }

    @Test
    fun aNewSignInFromAPhoneDuringARefreshIsKept() =
        runBlocking {
            val store = MemoryStore(account(expiresIn = 3_600))
            val fromPhone =
                MalAccount(MalProfile(5, "other"), MalToken("phone-access", "phone-refresh", now + 2_592_000), aniListUserId = 1)

            val signedIn =
                access(store) {
                    store.account = fromPhone
                    MalResult.Failure(MalError.InvalidGrant)
                }.signedIn(refresh = true)

            assertNull(signedIn)
            assertEquals("phone-refresh", store.account?.token?.refreshToken)
        }

    @Test
    fun anAccountSentForAnotherAniListUserIsForgotten() =
        runBlocking {
            // Someone else signed in to AniList on this TV: their changes mustn't reach the first person's MyAnimeList.
            val store = MemoryStore(account(expiresIn = 10 * 86_400))

            assertNull(access(store, aniListUser = 2) { error("No refresh") }.signedIn(refresh = false))
            assertNull(store.account)
        }

    @Test
    fun anAccountIsForgottenOnceTheTvIsSignedOutOfAniList() =
        runBlocking {
            val store = MemoryStore(account(expiresIn = 10 * 86_400))

            assertNull(access(store, aniListUser = null) { error("No refresh") }.signedIn(refresh = false))
            assertNull(store.account)
        }

    @Test
    fun theAccountNeverShowsItsTokens() {
        assertEquals("MalAccount(kemuri, [redacted])", account(expiresIn = 1).toString())
    }
}
