package ani.saikou.neo.shared.account

import ani.saikou.neo.shared.catalogue.AniListResult

/**
 * The MyAnimeList list calls the mirror makes with a MyAnimeList [token] (ADR 0082). Entries read and written in
 * AniList's terms, so the same rules decide both. Failures use AniList's error kinds, which mean the same here.
 */
public interface MalListClient {
    /** [malId]'s episode count, whether it finished airing, and the user's entry for it. */
    public suspend fun show(
        token: String,
        malId: Int,
    ): AniListResult<ShowEntry>

    /** Saves [update] to the user's entry for [malId], adding the show to their list if it isn't there. */
    public suspend fun save(
        token: String,
        malId: Int,
        update: ProgressUpdate,
    ): AniListResult<Unit>

    /**
     * Puts the user's entry for [malId] back as [entry], as it was read, adding it if it's gone: status, episodes,
     * rewatches and dates. A missing date is cleared. Score and notes are never sent.
     */
    public suspend fun restore(
        token: String,
        malId: Int,
        entry: ListEntry,
    ): AniListResult<Unit>

    /** Takes [malId] off the user's list. Done too when it wasn't on it. */
    public suspend fun remove(
        token: String,
        malId: Int,
    ): AniListResult<Unit>
}
