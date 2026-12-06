package ani.saikou.neo.shared.catalogue

/**
 * The last good AniList answer to each of the catalogue's kept requests, for when AniList fails while the TV is online
 * (#319). It holds catalogue data only, never a token or anything about the signed-in user.
 */
public interface SavedResponses {
    /** The answer saved for [key], or null if there's none or it can't be read. */
    public suspend fun read(key: String): String?

    /** Saves [json] for [key], in place of what was there. A failed write is dropped quietly. */
    public suspend fun write(
        key: String,
        json: String,
    )
}
