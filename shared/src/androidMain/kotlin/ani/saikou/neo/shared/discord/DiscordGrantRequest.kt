package ani.saikou.neo.shared.discord

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A sign-in waiting for the browser, and the TV it's for, or null when it's for the phone itself. */
public class DiscordPendingSignIn(
    public val attempt: DiscordSignInAttempt,
    public val tvId: String?,
) {
    override fun toString(): String = "DiscordPendingSignIn(tv=$tvId, [redacted])"
}

/** Where the phone keeps the Discord sign-in waiting for the browser. It holds the PKCE verifier, so seal it. */
public interface DiscordAttemptStore {
    public fun readAttempt(): DiscordPendingSignIn?

    public fun saveAttempt(pending: DiscordPendingSignIn)

    public fun clearAttempt()
}

/** How asking Discord for a grant ended. */
public sealed interface DiscordGrantOutcome {
    /** Discord gave a grant, for the TV with [tvId] or for the phone when null. One for a TV goes to it and is then forgotten (ADR 0045). */
    public class Granted(
        public val grant: DiscordGrant,
        public val tvId: String?,
    ) : DiscordGrantOutcome {
        override fun toString(): String = "Granted(tv=$tvId, [redacted])"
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
 * answer arriving twice swaps the code once, however many requests read it. [exchange] swaps a code and its verifier for a grant.
 */
public class DiscordGrantRequest(
    private val attempts: DiscordAttemptStore,
    private val clientId: String,
    private val redirectUri: String,
    private val now: () -> Long,
    private val exchange: suspend (code: String, verifier: String) -> DiscordAuthResult<DiscordGrant>,
) {
    /**
     * Starts a sign-in, for the TV with [tvId] or for the phone when null, and gives the link to open in the browser. One
     * for a TV skips the consent screen unless [skipConsent] says otherwise, such as when Discord asked to show it.
     */
    public fun start(
        tvId: String?,
        skipConsent: Boolean = tvId != null,
    ): String {
        val attempt = DiscordSignInAttempt(DiscordSignIn.newState(), DiscordSignIn.newVerifier(), now())
        attempts.saveAttempt(DiscordPendingSignIn(attempt, tvId))
        return DiscordSignIn.authorizeUrl(clientId, redirectUri, attempt.verifier, attempt.state, skipConsent)
    }

    /** Reads the browser's answer at [uri] and, when it carries a code, swaps it for a grant. */
    public suspend fun finish(uri: String): DiscordGrantOutcome {
        var tvId: String? = null
        val callback =
            discordAnswers.withLock {
                val pending = attempts.readAttempt()
                tvId = pending?.tvId
                DiscordSignIn.parseCallback(uri, redirectUri, pending?.attempt, now()).also {
                    // Any answer to this sign-in ends it, before a code is used. A link for another one changes nothing.
                    if (it != DiscordCallback.Unrelated) attempts.clearAttempt()
                }
            }
        if (callback !is DiscordCallback.Code) return DiscordGrantOutcome.Answered(callback)
        return when (val result = exchange(callback.code, callback.verifier)) {
            is DiscordAuthResult.Success -> DiscordGrantOutcome.Granted(result.value, tvId)
            is DiscordAuthResult.Failure -> DiscordGrantOutcome.Failed(result.error)
        }
    }
}

/** Held while a browser answer is read and its sign-in cleared. One for the whole process, as screens make their own requests. */
private val discordAnswers = Mutex()
