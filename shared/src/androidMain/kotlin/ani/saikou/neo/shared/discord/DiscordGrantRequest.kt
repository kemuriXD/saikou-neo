package ani.saikou.neo.shared.discord

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Where the phone keeps the Discord sign-in waiting for the browser. It holds the PKCE verifier, so seal it. */
public interface DiscordAttemptStore {
    public fun readAttempt(): DiscordSignInAttempt?

    public fun saveAttempt(attempt: DiscordSignInAttempt)

    public fun clearAttempt()
}

/** How asking Discord for a grant ended. */
public sealed interface DiscordGrantOutcome {
    /** Discord gave a grant. One for a TV goes to it and is then forgotten (ADR 0045). */
    public class Granted(
        public val grant: DiscordGrant,
    ) : DiscordGrantOutcome {
        override fun toString(): String = "Granted([redacted])"
    }

    /** The browser answered without a code, or with a link that isn't for this sign-in ([DiscordCallback.Unrelated]). */
    public data class Answered(
        val callback: DiscordCallback,
    ) : DiscordGrantOutcome

    /** Discord had a code for us, but swapping it failed. */
    public data class Failed(
        val error: DiscordAuthError,
    ) : DiscordGrantOutcome
}

/**
 * Asks Discord for a grant on the phone: for the phone itself, or a fresh one for a TV with `prompt=none`, so the
 * consent screen doesn't show again (ADR 0045). The waiting sign-in is cleared before its code is swapped, so the same
 * answer arriving twice swaps the code once. [exchange] swaps a code and its verifier for a grant.
 */
public class DiscordGrantRequest(
    private val attempts: DiscordAttemptStore,
    private val clientId: String,
    private val redirectUri: String,
    private val now: () -> Long,
    private val exchange: suspend (code: String, verifier: String) -> DiscordAuthResult<DiscordGrant>,
) {
    private val answers = Mutex()

    /** Starts a sign-in and gives the link to open in the browser. One for a TV skips the consent screen. */
    public fun start(forTv: Boolean): String {
        val attempt = DiscordSignInAttempt(DiscordSignIn.newState(), DiscordSignIn.newVerifier(), now())
        attempts.saveAttempt(attempt)
        return DiscordSignIn.authorizeUrl(clientId, redirectUri, attempt.verifier, attempt.state, skipConsent = forTv)
    }

    /** Reads the browser's answer at [uri] and, when it carries a code, swaps it for a grant. */
    public suspend fun finish(uri: String): DiscordGrantOutcome {
        val callback =
            answers.withLock {
                DiscordSignIn.parseCallback(uri, redirectUri, attempts.readAttempt(), now()).also {
                    // Any answer to this sign-in ends it, before a code is used. A link for another one changes nothing.
                    if (it != DiscordCallback.Unrelated) attempts.clearAttempt()
                }
            }
        if (callback !is DiscordCallback.Code) return DiscordGrantOutcome.Answered(callback)
        return when (val result = exchange(callback.code, callback.verifier)) {
            is DiscordAuthResult.Success -> DiscordGrantOutcome.Granted(result.value)
            is DiscordAuthResult.Failure -> DiscordGrantOutcome.Failed(result.error)
        }
    }
}
