package ani.saikou.neo.shared.discord

import java.net.URLDecoder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DiscordSignInTest {
    private val redirect = "ani.saikou.neo.preview://oauth/discord"
    private val verifier = "v".repeat(64)
    private val attempt = DiscordSignInAttempt(state = "abc123", verifier = verifier, startedAtEpochSeconds = 1_000)

    private fun parse(
        uri: String,
        attempt: DiscordSignInAttempt? = this.attempt,
        now: Long = 1_060,
    ) = DiscordSignIn.parseCallback(uri, redirect, attempt, now)

    private fun query(url: String): Map<String, String> =
        url.substringAfter('?').split('&').associate {
            URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8")
        }

    @Test
    fun aVerifierIsLongEnoughAndUsesOnlyAllowedCharacters() {
        val seen = (1..20).map { DiscordSignIn.newVerifier() }
        seen.forEach { v ->
            assertTrue(v.length in 43..128)
            assertTrue(v.all { it.isLetterOrDigit() || it in "-._~" })
        }
        assertEquals(seen.size, seen.toSet().size)
    }

    @Test
    fun aStateIsFreshEachTime() {
        val seen = (1..20).map { DiscordSignIn.newState() }
        assertEquals(seen.size, seen.toSet().size)
        seen.forEach { assertTrue(it.length >= 32) }
    }

    @Test
    fun theChallengeIsTheS256HashFromThePkceSpec() {
        // RFC 7636, appendix B.
        assertEquals(
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            DiscordSignIn.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"),
        )
    }

    @Test
    fun authorizeUrlAsksForTheScopesWithS256AndTheRedirect() {
        val url = DiscordSignIn.authorizeUrl(clientId = "cid", redirectUri = redirect, verifier = verifier, state = "abc123")

        assertTrue(url.startsWith("https://discord.com/oauth2/authorize?"))
        assertEquals(
            mapOf(
                "response_type" to "code",
                "client_id" to "cid",
                "scope" to "identify openid sdk.social_layer_presence",
                "redirect_uri" to redirect,
                "code_challenge" to DiscordSignIn.challenge(verifier),
                "code_challenge_method" to "S256",
                "state" to "abc123",
                "prompt" to "consent",
            ),
            query(url),
        )
        assertFalse(url.contains(verifier))
    }

    @Test
    fun authorizeUrlCanSkipTheConsentScreen() {
        val url = DiscordSignIn.authorizeUrl("cid", redirect, verifier, "abc123", skipConsent = true)

        assertEquals("none", query(url)["prompt"])
    }

    @Test
    fun theRedirectIsBuiltFromTheApplicationId() {
        assertEquals("ani.saikou.neo://oauth/discord", DiscordSignIn.redirectUri("ani.saikou.neo"))
        assertEquals(redirect, DiscordSignIn.redirectUri("ani.saikou.neo.preview"))
    }

    @Test
    fun aMatchingCallbackGivesTheCodeAndTheVerifier() {
        val code = assertIs<DiscordCallback.Code>(parse("$redirect?code=the-code&state=abc123"))

        assertEquals("the-code", code.code)
        assertEquals(verifier, code.verifier)
    }

    @Test
    fun aCallbackForAnotherAttemptOrAddressIsIgnored() {
        assertEquals(DiscordCallback.Unrelated, parse("$redirect?code=c&state=other"))
        assertEquals(DiscordCallback.Unrelated, parse("$redirect?code=c"))
        assertEquals(DiscordCallback.Unrelated, parse("$redirect?code=c&state=abc123", attempt = null))
        assertEquals(DiscordCallback.Unrelated, parse("evil://oauth/discord?code=c&state=abc123"))
        assertEquals(DiscordCallback.Unrelated, parse("$redirect/more?code=c&state=abc123"))
        assertEquals(DiscordCallback.Unrelated, parse("ani.saikou.neo.preview://oauth/mal?code=c&state=abc123"))
    }

    @Test
    fun aStateSentTwiceIsIgnored() {
        assertEquals(DiscordCallback.Unrelated, parse("$redirect?code=c&state=abc123&state=abc123"))
        assertEquals(DiscordCallback.Unrelated, parse("$redirect?code=c&state=abc123&state=other"))
    }

    @Test
    fun aRepeatedCodeIsInvalid() {
        assertEquals(DiscordCallback.Invalid, parse("$redirect?code=a&code=b&state=abc123"))
    }

    @Test
    fun aCodeOnlyInTheFragmentIsInvalid() {
        assertEquals(DiscordCallback.Invalid, parse("$redirect?state=abc123#code=c"))
    }

    @Test
    fun anOldAttemptHasExpired() {
        assertEquals(DiscordCallback.Expired, parse("$redirect?code=c&state=abc123", now = 1_000 + 600))
        assertEquals(DiscordCallback.Expired, parse("$redirect?code=c&state=abc123", now = 999))
    }

    @Test
    fun declinedAndErrorAnswersAreTold() {
        assertEquals(DiscordCallback.Declined, parse("$redirect?error=access_denied&state=abc123"))
        // What prompt=none answers when Discord would have to ask again.
        assertEquals(DiscordCallback.ConsentNeeded, parse("$redirect?error=consent_required&state=abc123"))
        assertEquals(DiscordCallback.ConsentNeeded, parse("$redirect?error=login_required&state=abc123"))
        assertEquals(DiscordCallback.Invalid, parse("$redirect?error=invalid_scope&state=abc123"))
    }

    @Test
    fun anEmptyOrOddCodeIsInvalid() {
        assertEquals(DiscordCallback.Invalid, parse("$redirect?code=&state=abc123"))
        assertEquals(DiscordCallback.Invalid, parse("$redirect?state=abc123"))
        assertEquals(DiscordCallback.Invalid, parse("$redirect?code=a%20b&state=abc123"))
        assertEquals(DiscordCallback.Invalid, parse("$redirect?code=a%0Ab&state=abc123"))
    }

    @Test
    fun aVeryLongCodeIsInvalid() {
        assertEquals(DiscordCallback.Invalid, parse("$redirect?code=${"c".repeat(513)}&state=abc123"))
        assertIs<DiscordCallback.Code>(parse("$redirect?code=${"c".repeat(512)}&state=abc123"))
    }

    @Test
    fun formsCarryNoSecret() {
        assertEquals(
            listOf(
                "client_id" to "cid",
                "grant_type" to "authorization_code",
                "code" to "c",
                "code_verifier" to verifier,
                "redirect_uri" to redirect,
            ),
            DiscordSignIn.exchangeForm("cid", "c", verifier, redirect),
        )
        assertEquals(
            listOf("client_id" to "cid", "grant_type" to "refresh_token", "refresh_token" to "r"),
            DiscordSignIn.refreshForm("cid", "r"),
        )
        assertEquals(
            listOf("client_id" to "cid", "token" to "r", "token_type_hint" to "refresh_token"),
            DiscordSignIn.revokeForm("cid", "r"),
        )
    }

    @Test
    fun secretsNeverShowInText() {
        assertFalse(attempt.toString().contains(verifier))
        assertFalse(attempt.toString().contains("abc123"))
        val code = parse("$redirect?code=the-code&state=abc123")
        assertFalse(code.toString().contains("the-code"))
        val grant = DiscordGrant("acc", "ref", 10, setOf("identify"))
        assertFalse(grant.toString().contains("acc"))
        assertFalse(grant.toString().contains("ref"))
    }
}
