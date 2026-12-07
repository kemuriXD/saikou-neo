package ani.saikou.neo.shared.discord

import ani.saikou.neo.shared.account.decode
import ani.saikou.neo.shared.account.encode
import okio.ByteString.Companion.encodeUtf8
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** A Discord grant. The tokens never show in text, so they can't end up in a log or a crash report. */
public class DiscordGrant(
    public val accessToken: String,
    /** Discord replaces it on every refresh, so two devices must never share one grant. */
    public val refreshToken: String,
    public val expiresAtEpochSeconds: Long,
    /** The scopes Discord granted. */
    public val scopes: Set<String>,
) {
    override fun toString(): String = "DiscordGrant([redacted])"
}

/** A sign-in started in the browser. Only a callback carrying the same [state] is accepted. */
public class DiscordSignInAttempt(
    public val state: String,
    /** The PKCE verifier. It stays on the device until the code is swapped. */
    public val verifier: String,
    public val startedAtEpochSeconds: Long,
) {
    override fun toString(): String = "DiscordSignInAttempt([redacted])"
}

/** What came back from the browser. */
public sealed interface DiscordCallback {
    /** Not an answer to the sign-in we started, such as a stale link. Nothing changes. */
    public data object Unrelated : DiscordCallback

    /** The answer to a sign-in started too long ago. */
    public data object Expired : DiscordCallback

    /** The person chose not to let the app in. */
    public data object Declined : DiscordCallback

    /** A sign-in that skipped the consent screen, but Discord needs to show it, so ask again with it. */
    public data object ConsentNeeded : DiscordCallback

    /** Discord answered with an error or a code we can't use. */
    public data object Invalid : DiscordCallback

    /** A code to swap for tokens, with the verifier it was asked for. A code works once. */
    public class Code(
        public val code: String,
        public val verifier: String,
    ) : DiscordCallback {
        override fun toString(): String = "DiscordCallback.Code([redacted])"
    }
}

/**
 * Discord's authorization code grant with PKCE (S256) as a public client, so there's no client secret. Adapted from
 * Dartotsu's Discord sign-in, with its owners' permission.
 */
public object DiscordSignIn {
    /** Saikou Neo's Discord application. It's public: a public client has no secret. */
    public const val APPLICATION_ID: String = "1572921668064510022"

    /** `sdk.social_layer_presence` lets the app set the status; `identify` reads the profile. */
    public const val SCOPES: String = "identify openid sdk.social_layer_presence"

    private const val AUTHORIZE_URL = "https://discord.com/oauth2/authorize"

    /** How long a sign-in started in the browser stays open. */
    private const val ATTEMPT_SECONDS = 600

    /** Discord's codes are around 30 characters. Anything far longer isn't one. */
    private const val MAX_CODE_LENGTH = 512

    /** Where Discord sends the browser back to, for the app with [applicationId]. */
    public fun redirectUri(applicationId: String): String = "$applicationId://oauth/discord"

    /** A fresh random verifier: 64 characters, within PKCE's 43 to 128. */
    @OptIn(ExperimentalUuidApi::class)
    public fun newVerifier(): String = Uuid.random().toHexString() + Uuid.random().toHexString()

    /** A fresh random state for one sign-in. */
    @OptIn(ExperimentalUuidApi::class)
    public fun newState(): String = Uuid.random().toHexString() + Uuid.random().toHexString()

    /** The S256 challenge for [verifier]: its SHA-256 in unpadded base64url. */
    public fun challenge(verifier: String): String =
        verifier
            .encodeUtf8()
            .sha256()
            .base64Url()
            .trimEnd('=')

    /**
     * The link that opens Discord's sign-in. With [skipConsent], Discord doesn't show the consent screen again to
     * someone who already approved these scopes (`prompt=none`), and answers [DiscordCallback.ConsentNeeded] otherwise.
     */
    public fun authorizeUrl(
        clientId: String,
        redirectUri: String,
        verifier: String,
        state: String,
        skipConsent: Boolean = false,
    ): String =
        "$AUTHORIZE_URL?response_type=code&client_id=${encode(clientId)}" +
            "&scope=${encode(SCOPES)}&redirect_uri=${encode(redirectUri)}" +
            "&code_challenge=${challenge(verifier)}&code_challenge_method=S256" +
            "&state=${encode(state)}&prompt=${if (skipConsent) "none" else "consent"}"

    /**
     * Reads the browser's answer at [uri]. Only an answer to [redirectUri] for the current [attempt] counts. The code is
     * taken from the query only.
     */
    public fun parseCallback(
        uri: String,
        redirectUri: String,
        attempt: DiscordSignInAttempt?,
        nowEpochSeconds: Long,
    ): DiscordCallback {
        val beforeFragment = uri.substringBefore('#')
        if (beforeFragment.substringBefore('?') != redirectUri) return DiscordCallback.Unrelated
        val pairs = pairs(beforeFragment.substringAfter('?', missingDelimiterValue = ""))
        // The state is checked first, so a link that doesn't carry it exactly once can't end the sign-in.
        val states = pairs.filter { it.first == "state" }.map { it.second }
        if (attempt == null || states != listOf(attempt.state)) return DiscordCallback.Unrelated
        val query = pairs.toMap()
        // A name that repeats could smuggle a second value in.
        if (query.size != pairs.size) return DiscordCallback.Invalid
        val age = nowEpochSeconds - attempt.startedAtEpochSeconds
        if (age !in 0 until ATTEMPT_SECONDS) return DiscordCallback.Expired
        val error = query["error"]
        if (error != null) {
            return when (error) {
                "access_denied" -> DiscordCallback.Declined
                "consent_required", "login_required", "interaction_required" -> DiscordCallback.ConsentNeeded
                else -> DiscordCallback.Invalid
            }
        }

        val code = query["code"]
        return if (code.isNullOrEmpty() || code.length > MAX_CODE_LENGTH || code.any { it.isWhitespace() || it.code < 32 }) {
            DiscordCallback.Invalid
        } else {
            DiscordCallback.Code(code, attempt.verifier)
        }
    }

    /** The form that swaps a code for tokens. There's no client secret. */
    public fun exchangeForm(
        clientId: String,
        code: String,
        verifier: String,
        redirectUri: String,
    ): List<Pair<String, String>> =
        listOf(
            "client_id" to clientId,
            "grant_type" to "authorization_code",
            "code" to code,
            "code_verifier" to verifier,
            "redirect_uri" to redirectUri,
        )

    /** The form that trades a refresh token for new tokens. */
    public fun refreshForm(
        clientId: String,
        refreshToken: String,
    ): List<Pair<String, String>> =
        listOf(
            "client_id" to clientId,
            "grant_type" to "refresh_token",
            "refresh_token" to refreshToken,
        )

    /** The form that revokes a grant. Revoking the refresh token ends its access token too. */
    public fun revokeForm(
        clientId: String,
        refreshToken: String,
    ): List<Pair<String, String>> =
        listOf(
            "client_id" to clientId,
            "token" to refreshToken,
            "token_type_hint" to "refresh_token",
        )

    /** The decoded name=value pairs in [text], in order. */
    private fun pairs(text: String): List<Pair<String, String>> =
        text.split('&').filter { it.isNotEmpty() }.map { decode(it.substringBefore('=')) to decode(it.substringAfter('=', "")) }
}
