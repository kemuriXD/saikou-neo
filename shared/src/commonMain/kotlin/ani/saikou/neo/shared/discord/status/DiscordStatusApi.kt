package ani.saikou.neo.shared.discord.status

/**
 * The TV's Discord access token, for the status (ADR 0045). Discord sign-in implements it. Both calls may run at the
 * same time from a status update and a clear, so one refresh should serve both.
 */
public interface DiscordAccess {
    /** The current access token, or null when this TV isn't connected to Discord. */
    public suspend fun accessToken(): String?

    /** Swaps the refresh token for a new access token. Null when that can't work, and the TV is no longer connected. */
    public suspend fun refresh(): String?
}

/** What Discord said to a headless session call. */
public sealed interface HeadlessResult {
    /** Shown, or cleared. [session] is the session's token after a show. */
    public data class Done(
        val session: String? = null,
    ) : HeadlessResult

    /** The access token was refused. */
    public data object Unauthorized : HeadlessResult

    /** Accepted for later: try again after [retryAfterMillis]. */
    public data class Later(
        val retryAfterMillis: Long,
    ) : HeadlessResult

    /** Anything else, such as no network or an error page. */
    public data object Failed : HeadlessResult
}

/** Discord's headless sessions endpoint, which shows an activity on a user's profile without the Discord app. */
public interface DiscordStatusApi {
    /** Posts [activity], keeping [session] alive when there is one, or starting a session when there isn't. */
    public suspend fun show(
        accessToken: String,
        activity: DiscordActivity,
        session: String?,
    ): HeadlessResult

    /** Ends [session], taking the activity off the profile. */
    public suspend fun delete(
        accessToken: String,
        session: String,
    ): HeadlessResult
}

/** Keeps the last session's token, so one left behind by a crash can be cleared on the next start. */
public interface DiscordSessionStore {
    public fun read(): String?

    /** Keeps [session], or forgets the one kept when null. */
    public fun write(session: String?)
}
