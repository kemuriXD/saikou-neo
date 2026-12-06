package ani.saikou.neo.shared.account

import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** MyAnimeList's tokens. They never show in text, so they can't end up in a log or a crash report. */
public class MalToken(
    public val accessToken: String,
    /** A refresh hands back a new one, and the old one is then revoked. */
    public val refreshToken: String,
    public val expiresAtEpochSeconds: Long,
) {
    override fun toString(): String = "MalToken([redacted])"
}

/** The MyAnimeList user a token belongs to. */
public data class MalProfile(
    val id: Long,
    val name: String,
)

/** A sign-in started in the browser. Only a callback carrying the same [state] is accepted. */
public class MalSignInAttempt(
    public val state: String,
    /** The PKCE verifier. It stays on the phone until the code is swapped. */
    public val verifier: String,
    public val startedAtEpochSeconds: Long,
) {
    override fun toString(): String = "MalSignInAttempt([redacted])"
}

/** What came back from the browser. */
public sealed interface MalCallback {
    /** Not an answer to the sign-in we started, such as a stale link. Nothing changes. */
    public data object Unrelated : MalCallback

    /** The answer to a sign-in started too long ago. */
    public data object Expired : MalCallback

    /** The person chose not to let the app in. */
    public data object Declined : MalCallback

    /** MyAnimeList answered with an error or a code we can't use. */
    public data object Invalid : MalCallback

    /** A code to swap for tokens, with the verifier it was asked for. A code works once. */
    public class Code(
        public val code: String,
        public val verifier: String,
    ) : MalCallback {
        override fun toString(): String = "MalCallback.Code([redacted])"
    }
}

/**
 * MyAnimeList's authorization code grant with PKCE. It only takes the `plain` method, so the challenge is the verifier,
 * and an Android client has no secret.
 */
public object MalSignIn {
    private const val AUTHORIZE_URL = "https://myanimelist.net/v1/oauth2/authorize"

    /** How long a sign-in started in the browser stays open. */
    private const val ATTEMPT_SECONDS = 600

    /** A fresh random verifier: 64 characters, within PKCE's 43 to 128. */
    @OptIn(ExperimentalUuidApi::class)
    public fun newVerifier(): String = Uuid.random().toHexString() + Uuid.random().toHexString()

    /** A fresh random state for one sign-in. */
    @OptIn(ExperimentalUuidApi::class)
    public fun newState(): String = Uuid.random().toHexString() + Uuid.random().toHexString()

    public fun authorizeUrl(
        clientId: String,
        redirectUri: String,
        verifier: String,
        state: String,
    ): String =
        "$AUTHORIZE_URL?response_type=code&client_id=${encode(clientId)}" +
            "&code_challenge=${encode(verifier)}&code_challenge_method=plain" +
            "&state=${encode(state)}&redirect_uri=${encode(redirectUri)}"

    /**
     * Reads the browser's answer at [uri]. Only an answer to [redirectUri] for the current [attempt] counts. The code is
     * taken from the query only.
     */
    public fun parseCallback(
        uri: String,
        redirectUri: String,
        attempt: MalSignInAttempt?,
        nowEpochSeconds: Long,
    ): MalCallback {
        val beforeFragment = uri.substringBefore('#')
        if (beforeFragment.substringBefore('?') != redirectUri) return MalCallback.Unrelated
        val pairs = pairs(beforeFragment.substringAfter('?', missingDelimiterValue = ""))
        // The state is checked first, so a link that doesn't carry it exactly once can't end the sign-in.
        val states = pairs.filter { it.first == "state" }.map { it.second }
        if (attempt == null || states != listOf(attempt.state)) return MalCallback.Unrelated
        val query = pairs.toMap()
        // A name that repeats could smuggle a second value in.
        if (query.size != pairs.size) return MalCallback.Invalid
        val age = nowEpochSeconds - attempt.startedAtEpochSeconds
        if (age !in 0 until ATTEMPT_SECONDS) return MalCallback.Expired
        val error = query["error"]
        if (error != null) return if (error == "access_denied") MalCallback.Declined else MalCallback.Invalid

        val code = query["code"]
        return if (code.isNullOrEmpty() || code.any { it.isWhitespace() || it.code < 32 }) {
            MalCallback.Invalid
        } else {
            MalCallback.Code(code, attempt.verifier)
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

    /** The decoded name=value pairs in [text], in order. */
    private fun pairs(text: String): List<Pair<String, String>> =
        text.split('&').filter { it.isNotEmpty() }.map { decode(it.substringBefore('=')) to decode(it.substringAfter('=', "")) }
}
