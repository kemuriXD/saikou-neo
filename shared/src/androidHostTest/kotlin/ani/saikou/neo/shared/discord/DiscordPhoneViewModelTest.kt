package ani.saikou.neo.shared.discord

import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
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
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DiscordPhoneViewModelTest {
    private val main = StandardTestDispatcher()
    private val redirect = "app://oauth/discord"
    private val profile = DiscordProfile("80351110224678912", "kemuri", "Kemuri", "https://cdn.discordapp.com/avatars/1/a.png")
    private val grant = DiscordGrant("the-access", "the-refresh", 9_000, setOf("identify", "sdk.social_layer_presence"))

    private class Saved(
        var attempt: DiscordSignInAttempt? = null,
        var account: DiscordPhoneAccount? = null,
        val canSeal: Boolean = true,
    ) : DiscordPhoneStore {
        override fun readAttempt() = attempt

        override fun saveAttempt(attempt: DiscordSignInAttempt) {
            this.attempt = attempt
        }

        override fun clearAttempt() {
            attempt = null
        }

        override fun readAccount() = account

        override fun saveAccount(account: DiscordPhoneAccount): Boolean {
            if (canSeal) this.account = account
            return canSeal
        }

        override fun clearAccount() {
            account = null
        }
    }

    /** What the fakes saw. */
    private class Calls {
        var exchanges = 0
        var exchanged: Pair<String, String>? = null
        var attemptWhenExchanging: DiscordSignInAttempt? = null
        val revoked = mutableListOf<DiscordGrant>()
        val revokesDone = mutableListOf<DiscordGrant>()

        /** Holds each revoke until it completes, when set. */
        var revokeWaits: CompletableDeferred<Unit>? = null
        var accountWhenRevoking: DiscordPhoneAccount? = null
    }

    private fun TestScope.model(
        saved: Saved = Saved(),
        calls: Calls = Calls(),
        exchange: DiscordAuthResult<DiscordGrant> = DiscordAuthResult.Success(grant),
        read: DiscordAuthResult<DiscordProfile> = DiscordAuthResult.Success(profile),
        clientId: String = "1579493834943897622",
        now: Long = 1_000,
    ) = DiscordPhoneViewModel(
        clientId = clientId,
        redirectUri = redirect,
        store = saved,
        exchange = { code, verifier ->
            calls.exchanges++
            calls.exchanged = code to verifier
            calls.attemptWhenExchanging = saved.attempt
            exchange
        },
        profile = { read },
        revoke = {
            calls.revoked += it
            calls.accountWhenRevoking = saved.account
            calls.revokeWaits?.await()
            calls.revokesDone += it
        },
        io = Dispatchers.Unconfined,
        now = { now },
        newVerifier = { "the-verifier" },
        newState = { "the-state" },
    ).also { advanceUntilIdle() }

    private fun answer(query: String) = "$redirect?$query"

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(main)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun aSavedAccountShowsAtStart() =
        runTest(main) {
            val model = model(Saved(account = DiscordPhoneAccount(profile, grant)))

            assertFalse(model.state.value.loading)
            assertEquals(profile, model.state.value.profile)
        }

    @Test
    fun withNoAccountItShowsSignedOut() =
        runTest(main) {
            val model = model()

            assertFalse(model.state.value.loading)
            assertNull(model.state.value.profile)
        }

    @Test
    fun connectOpensDiscordAskingForConsentAndKeepsTheSignIn() =
        runTest(main) {
            val saved = Saved()
            val model = model(saved)

            model.connect()
            advanceUntilIdle()

            val url = model.browser.first()
            assertTrue(url.startsWith("https://discord.com/oauth2/authorize?"))
            assertTrue("client_id=1579493834943897622" in url)
            assertTrue("state=the-state" in url)
            assertTrue("prompt=consent" in url)
            assertFalse("the-verifier" in url)
            assertEquals("the-verifier", saved.attempt?.verifier)
        }

    @Test
    fun aBuildWithoutAClientIdSaysItDidntWork() =
        runTest(main) {
            val saved = Saved()
            val model = model(saved, clientId = "")

            model.connect()
            advanceUntilIdle()

            assertEquals(DiscordProblem.Failed, model.state.value.problem)
            assertNull(saved.attempt)
        }

    @Test
    fun approvingSignsInAndKeepsTheAccount() =
        runTest(main) {
            val saved = Saved()
            val calls = Calls()
            val model = model(saved, calls)
            model.connect()
            advanceUntilIdle()

            model.finish(answer("code=the-code&state=the-state"))
            advanceUntilIdle()

            assertEquals("the-code" to "the-verifier", calls.exchanged)
            assertEquals(profile, model.state.value.profile)
            assertNull(model.state.value.problem)
            assertFalse(model.state.value.finishing)
            assertEquals(profile, saved.account?.profile)
            assertSame(grant, saved.account?.grant)
        }

    @Test
    fun theSignInIsForgottenBeforeTheCodeIsSwapped() =
        runTest(main) {
            val saved = Saved()
            val calls = Calls()
            val model = model(saved, calls)
            model.connect()
            advanceUntilIdle()

            model.finish(answer("code=the-code&state=the-state"))
            advanceUntilIdle()

            assertNotNull(calls.exchanged)
            assertNull(calls.attemptWhenExchanging)
        }

    @Test
    fun theSameAnswerTwiceIsReadOnce() =
        runTest(main) {
            val calls = Calls()
            val model = model(calls = calls)
            model.connect()
            advanceUntilIdle()

            model.finish(answer("code=the-code&state=the-state"))
            model.finish(answer("code=the-code&state=the-state"))
            advanceUntilIdle()

            assertEquals(1, calls.exchanges)
            assertEquals(profile, model.state.value.profile)
        }

    @Test
    fun cancellingInTheBrowserSaysItWasCancelled() =
        runTest(main) {
            val saved = Saved()
            val calls = Calls()
            val model = model(saved, calls)
            model.connect()
            advanceUntilIdle()

            model.finish(answer("error=access_denied&state=the-state"))
            advanceUntilIdle()

            assertEquals(DiscordProblem.Cancelled, model.state.value.problem)
            assertNull(model.state.value.profile)
            assertNull(saved.account)
            assertNull(saved.attempt)
            assertEquals(0, calls.exchanges)
        }

    @Test
    fun anErrorFromDiscordSaysItDidntWork() =
        runTest(main) {
            val model = model()
            model.connect()
            advanceUntilIdle()

            model.finish(answer("error=server_error&state=the-state"))
            advanceUntilIdle()

            assertEquals(DiscordProblem.Failed, model.state.value.problem)
            assertNull(model.state.value.profile)
        }

    @Test
    fun anAnswerThatCameTooLateSaysItDidntWork() =
        runTest(main) {
            val saved = Saved(attempt = DiscordSignInAttempt("the-state", "the-verifier", 0))
            val model = model(saved, now = 10_000)

            model.finish(answer("code=the-code&state=the-state"))
            advanceUntilIdle()

            assertEquals(DiscordProblem.Failed, model.state.value.problem)
            assertNull(saved.account)
        }

    @Test
    fun aCodeDiscordWontSwapSaysItDidntWork() =
        runTest(main) {
            val saved = Saved()
            val model = model(saved, exchange = DiscordAuthResult.Failure(DiscordAuthError.Network("SocketTimeoutException")))
            model.connect()
            advanceUntilIdle()

            model.finish(answer("code=the-code&state=the-state"))
            advanceUntilIdle()

            assertEquals(DiscordProblem.Failed, model.state.value.problem)
            assertFalse(model.state.value.finishing)
            assertNull(saved.account)
        }

    @Test
    fun aProfileThatCantBeReadEndsTheNewGrant() =
        runTest(main) {
            val saved = Saved()
            val calls = Calls()
            val model = model(saved, calls, read = DiscordAuthResult.Failure(DiscordAuthError.Http(500)))
            model.connect()
            advanceUntilIdle()

            model.finish(answer("code=the-code&state=the-state"))
            advanceUntilIdle()

            assertEquals(DiscordProblem.Failed, model.state.value.problem)
            assertNull(saved.account)
            assertEquals(listOf(grant), calls.revoked)
        }

    @Test
    fun anAnswerToSomeOtherSignInChangesNothing() =
        runTest(main) {
            val saved = Saved()
            val calls = Calls()
            val model = model(saved, calls)
            model.connect()
            advanceUntilIdle()

            model.finish(answer("code=the-code&state=someone-elses"))
            model.finish("app://oauth/anilist?code=the-code&state=the-state")
            advanceUntilIdle()

            assertNull(model.state.value.problem)
            assertEquals(0, calls.exchanges)
            assertNotNull(saved.attempt)
        }

    @Test
    fun anAnswerWithNoSignInStartedChangesNothing() =
        runTest(main) {
            val saved = Saved(account = DiscordPhoneAccount(profile, grant))
            val model = model(saved)

            model.finish(answer("error=access_denied&state=the-state"))
            advanceUntilIdle()

            assertNull(model.state.value.problem)
            assertEquals(profile, model.state.value.profile)
        }

    @Test
    fun tryAgainStartsANewSignInAndClearsTheMessage() =
        runTest(main) {
            val model = model()
            model.connect()
            advanceUntilIdle()
            model.browser.first()
            model.finish(answer("error=access_denied&state=the-state"))
            advanceUntilIdle()

            model.retry()
            advanceUntilIdle()

            assertNull(model.state.value.problem)
            assertTrue(model.browser.first().startsWith("https://discord.com/oauth2/authorize?"))
        }

    @Test
    fun dismissClearsTheMessage() =
        runTest(main) {
            val model = model(clientId = "")
            model.connect()
            advanceUntilIdle()

            model.dismiss()

            assertNull(model.state.value.problem)
        }

    @Test
    fun signingOutForgetsTheAccountBeforeEndingTheGrant() =
        runTest(main) {
            val saved = Saved(account = DiscordPhoneAccount(profile, grant))
            val calls = Calls()
            val model = model(saved, calls)

            model.signOut()
            advanceUntilIdle()

            assertNull(model.state.value.profile)
            assertNull(saved.account)
            assertEquals(listOf(grant), calls.revoked)
            assertNull(calls.accountWhenRevoking)
        }

    @Test
    fun signingOutWithNoAccountEndsNothing() =
        runTest(main) {
            val calls = Calls()
            val model = model(calls = calls)

            model.signOut()
            advanceUntilIdle()

            assertTrue(calls.revoked.isEmpty())
        }

    @Test
    fun theTokensNeverShowInTheState() =
        runTest(main) {
            val model = model(Saved(account = DiscordPhoneAccount(profile, grant)))

            val shown = model.state.value.toString()

            assertFalse("the-access" in shown || "the-refresh" in shown)
        }

    @Test
    fun anAccountThatCantBeKeptSaysItDidntWorkAndEndsTheGrant() =
        runTest(main) {
            val calls = Calls()
            val model = model(Saved(canSeal = false), calls)
            model.connect()
            advanceUntilIdle()

            model.finish(answer("code=the-code&state=the-state"))
            advanceUntilIdle()

            assertEquals(DiscordProblem.Failed, model.state.value.problem)
            assertNull(model.state.value.profile)
            assertEquals(listOf(grant), calls.revoked)
        }

    @Test
    fun signingOutEndsTheGrantEvenIfTheScreenCloses() =
        runTest(main) {
            val calls = Calls().apply { revokeWaits = CompletableDeferred() }
            val model = model(Saved(account = DiscordPhoneAccount(profile, grant)), calls)
            val owner = ViewModelStore().apply { put("discord", model) }

            model.signOut()
            advanceUntilIdle()
            owner.clear()
            calls.revokeWaits?.complete(Unit)
            advanceUntilIdle()

            assertEquals(listOf(grant), calls.revokesDone)
        }

    @Test
    fun aSignOutWaitsForAnAnswerBeingRead() =
        runTest(main) {
            val saved = Saved()
            val model = model(saved)
            model.connect()
            advanceUntilIdle()

            model.finish(answer("code=the-code&state=the-state"))
            model.signOut()
            advanceUntilIdle()

            assertNull(saved.account)
            assertNull(model.state.value.profile)
        }
}
