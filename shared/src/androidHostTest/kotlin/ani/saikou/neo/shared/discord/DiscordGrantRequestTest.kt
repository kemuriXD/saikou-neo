package ani.saikou.neo.shared.discord

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DiscordGrantRequestTest {
    private val redirect = "ani.saikou.neo://oauth/discord"
    private val now = 1_000_000L
    private val attempts = MemoryAttempts()
    private val grant = DiscordGrant("a", "r", now + 604_800, setOf("identify", "sdk.social_layer_presence"))
    private var exchanged = mutableListOf<Pair<String, String>>()

    private class MemoryAttempts : DiscordAttemptStore {
        var pending: DiscordPendingSignIn? = null
        val attempt get() = pending?.attempt

        override fun readAttempt(): DiscordPendingSignIn? = pending

        override fun saveAttempt(pending: DiscordPendingSignIn) {
            this.pending = pending
        }

        override fun clearAttempt() {
            pending = null
        }
    }

    private fun request(
        exchange: suspend (String, String) -> DiscordAuthResult<DiscordGrant> = { _, _ -> DiscordAuthResult.Success(grant) },
    ) = DiscordGrantRequest(attempts, "1572921668064510022", redirect, { now }) { code, verifier ->
        exchanged += code to verifier
        exchange(code, verifier)
    }

    private fun callback(code: String = "the-code") = "$redirect?code=$code&state=${attempts.attempt!!.state}"

    @Test
    fun aGrantForATvSkipsTheConsentScreen() {
        val url = request().start(tvId = "tv-1")

        assertTrue("prompt=none" in url)
        assertNotNull(attempts.attempt)
    }

    @Test
    fun signingInOnThePhoneShowsTheConsentScreen() {
        assertTrue("prompt=consent" in request().start(tvId = null))
    }

    @Test
    fun theAnswerIsSwappedForAGrantWithTheAttemptsVerifier() =
        runTest {
            val request = request()
            request.start(tvId = "tv-1")
            val verifier = attempts.attempt!!.verifier

            val outcome = request.finish(callback())

            assertIs<DiscordGrantOutcome.Granted>(outcome)
            assertEquals("tv-1", outcome.tvId)
            assertEquals(listOf("the-code" to verifier), exchanged)
        }

    @Test
    fun aGrantForThePhoneSaysSo() =
        runTest {
            val request = request()
            request.start(tvId = null)

            val outcome = request.finish(callback())

            assertNull(assertIs<DiscordGrantOutcome.Granted>(outcome).tvId)
        }

    @Test
    fun twoRequestsReadingTheSameAnswerSwapTheCodeOnce() =
        runTest {
            val first = request()
            first.start(tvId = "tv-1")
            val uri = callback()

            first.finish(uri)
            request().finish(uri)

            assertEquals(1, exchanged.size)
        }

    @Test
    fun theAttemptIsClearedBeforeTheCodeIsSwapped() =
        runTest {
            var attemptWhileSwapping: DiscordSignInAttempt? = null
            val request = request { _, _ -> DiscordAuthResult.Success(grant).also { attemptWhileSwapping = attempts.attempt } }
            request.start(tvId = "tv-1")

            request.finish(callback())

            assertNull(attemptWhileSwapping)
            assertNull(attempts.attempt)
        }

    @Test
    fun theSameAnswerTwiceSwapsTheCodeOnce() =
        runTest {
            val request = request()
            request.start(tvId = "tv-1")
            val uri = callback()

            request.finish(uri)
            val second = request.finish(uri)

            assertEquals(DiscordGrantOutcome.Answered(DiscordCallback.Unrelated), second)
            assertEquals(1, exchanged.size)
        }

    @Test
    fun aSwapThatFailsStillClearsTheAttempt() =
        runTest {
            val request = request { _, _ -> DiscordAuthResult.Failure(DiscordAuthError.InvalidGrant) }
            request.start(tvId = "tv-1")

            val outcome = request.finish(callback())

            assertEquals(DiscordGrantOutcome.Failed(DiscordAuthError.InvalidGrant), outcome)
            assertNull(attempts.attempt)
        }

    @Test
    fun anUnrelatedLinkKeepsTheAttempt() =
        runTest {
            val request = request()
            request.start(tvId = "tv-1")

            val outcome = request.finish("$redirect?code=x&state=someone-else")

            assertEquals(DiscordGrantOutcome.Answered(DiscordCallback.Unrelated), outcome)
            assertNotNull(attempts.attempt)
            assertTrue(exchanged.isEmpty())
        }

    @Test
    fun consentNeededEndsTheAttemptWithoutASwap() =
        runTest {
            val request = request()
            request.start(tvId = "tv-1")

            val outcome = request.finish("$redirect?error=consent_required&state=${attempts.attempt!!.state}")

            assertEquals(DiscordGrantOutcome.Answered(DiscordCallback.ConsentNeeded), outcome)
            assertNull(attempts.attempt)
            assertTrue(exchanged.isEmpty())
        }
}
