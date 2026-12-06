package ani.saikou.neo.shared.account

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class MalSignInTest {
    private val redirect = "ani.saikou.neo.preview://oauth/mal"
    private val verifier = "v".repeat(64)
    private val attempt = MalSignInAttempt(state = "abc123", verifier = verifier, startedAtEpochSeconds = 1_000)

    private fun parse(
        uri: String,
        attempt: MalSignInAttempt? = this.attempt,
        now: Long = 1_060,
    ) = MalSignIn.parseCallback(uri, redirect, attempt, now)

    @Test
    fun aVerifierIsLongEnoughAndUsesOnlyAllowedCharacters() {
        val seen = (1..20).map { MalSignIn.newVerifier() }
        seen.forEach { v ->
            assertTrue(v.length in 43..128)
            assertTrue(v.all { it.isLetterOrDigit() || it in "-._~" })
        }
        assertEquals(seen.size, seen.toSet().size)
    }

    @Test
    fun authorizeUrlUsesPlainPkceWithTheVerifierAsTheChallenge() {
        val url = MalSignIn.authorizeUrl(clientId = "cid", redirectUri = redirect, verifier = verifier, state = "abc123")

        assertEquals(
            "https://myanimelist.net/v1/oauth2/authorize?response_type=code&client_id=cid" +
                "&code_challenge=$verifier&code_challenge_method=plain&state=abc123" +
                "&redirect_uri=ani.saikou.neo.preview%3A%2F%2Foauth%2Fmal",
            url,
        )
    }

    @Test
    fun aMatchingCallbackGivesTheCodeAndTheVerifier() {
        val result = parse("$redirect?code=the-code&state=abc123")

        val code = assertIs<MalCallback.Code>(result)
        assertEquals("the-code", code.code)
        assertEquals(verifier, code.verifier)
    }

    @Test
    fun aCallbackForAnotherAttemptOrAddressIsIgnored() {
        assertEquals(MalCallback.Unrelated, parse("$redirect?code=c&state=other"))
        assertEquals(MalCallback.Unrelated, parse("$redirect?code=c"))
        assertEquals(MalCallback.Unrelated, parse("$redirect?code=c&state=abc123", attempt = null))
        assertEquals(MalCallback.Unrelated, parse("evil://oauth/mal?code=c&state=abc123"))
        assertEquals(MalCallback.Unrelated, parse("$redirect/more?code=c&state=abc123"))
    }

    @Test
    fun anAttemptThatIsTooOldOrFromTheFutureIsExpired() {
        assertEquals(MalCallback.Expired, parse("$redirect?code=c&state=abc123", now = 1_600))
        assertEquals(MalCallback.Expired, parse("$redirect?code=c&state=abc123", now = 999))
        assertIs<MalCallback.Code>(parse("$redirect?code=c&state=abc123", now = 1_599))
    }

    @Test
    fun declinedAndOtherErrorsAreTold() {
        assertEquals(MalCallback.Declined, parse("$redirect?error=access_denied&state=abc123"))
        assertEquals(MalCallback.Invalid, parse("$redirect?error=server_error&state=abc123"))
    }

    @Test
    fun aMissingEmptyOrRepeatedCodeIsInvalid() {
        assertEquals(MalCallback.Invalid, parse("$redirect?state=abc123"))
        assertEquals(MalCallback.Invalid, parse("$redirect?code=&state=abc123"))
        assertEquals(MalCallback.Invalid, parse("$redirect?code=a&code=b&state=abc123"))
        assertEquals(MalCallback.Invalid, parse("$redirect?code=a%20b&state=abc123"))
    }

    @Test
    fun aBrokenLinkWithoutTheStateCantEndTheSignIn() {
        assertEquals(MalCallback.Unrelated, parse("$redirect?a=1&a=2"))
        assertEquals(MalCallback.Unrelated, parse("$redirect?state=abc123&state=abc123&code=c"))
    }

    @Test
    fun aCodeInTheFragmentIsNotTaken() {
        assertEquals(MalCallback.Invalid, parse("$redirect?state=abc123#code=sneaky"))
    }

    @Test
    fun theExchangeFormHasNoSecret() {
        val form = MalSignIn.exchangeForm("cid", "the-code", verifier, redirect)

        assertEquals(
            listOf(
                "client_id" to "cid",
                "grant_type" to "authorization_code",
                "code" to "the-code",
                "code_verifier" to verifier,
                "redirect_uri" to redirect,
            ),
            form,
        )
        assertFalse(form.any { it.first.contains("secret") })
    }

    @Test
    fun theRefreshFormAsksForANewTokenWithTheRefreshToken() {
        assertEquals(
            listOf("client_id" to "cid", "grant_type" to "refresh_token", "refresh_token" to "r1"),
            MalSignIn.refreshForm("cid", "r1"),
        )
    }

    @Test
    fun secretsNeverShowInText() {
        val token = MalToken("access-secret", "refresh-secret", 5)
        val shown = listOf(token.toString(), attempt.toString(), MalCallback.Code("code-secret", verifier).toString())

        shown.forEach { text ->
            assertFalse("secret" in text)
            assertFalse(verifier in text)
        }
        assertNotEquals("", token.toString())
    }
}
