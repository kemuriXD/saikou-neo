package ani.saikou.neo.shared.details

import ani.saikou.neo.shared.catalogue.AnimeDetails
import ani.saikou.neo.shared.catalogue.EpisodeKind
import ani.saikou.neo.shared.catalogue.MalClient
import ani.saikou.neo.shared.catalogue.OmdbClient
import ani.saikou.neo.shared.catalogue.OmdbRatings

/** A show's ratings, each out of 100 and shown out of 10. A site without a rating for it is null. */
public data class Ratings(
    val aniList: Int?,
    val mal: Int? = null,
    val imdb: Int? = null,
    /** Only for films. */
    val rottenTomatoes: Int? = null,
) {
    /**
     * The one rating Details leads with: the middle one of AniList's, MyAnimeList's and IMDb's, or halfway between when
     * there are two, rounded up. Rotten Tomatoes counts good reviews rather than scoring the show, so it has no say.
     */
    val headline: Int?
        get() {
            val all = listOfNotNull(aniList, mal, imdb).sorted()
            if (all.isEmpty()) return null
            return (all[(all.size - 1) / 2] + all[all.size / 2] + 1) / 2
        }
}

/**
 * The sites Details asks for ratings beyond AniList's: MyAnimeList, and OMDb for IMDb and Rotten Tomatoes. MyAnimeList
 * also says which episodes are filler or recaps.
 */
public class Raters(
    private val mal: MalClient,
    private val omdb: OmdbClient,
) {
    internal suspend fun mal(details: AnimeDetails): Int? = details.malId?.let { mal.score(it) }

    internal suspend fun episodeKinds(details: AnimeDetails): Map<Int, EpisodeKind>? = details.malId?.let { mal.episodeKinds(it) }

    /**
     * IMDb's rating, and Rotten Tomatoes' for a film, for the show with IMDb id [imdbId]. AniZip sometimes gives a film its
     * series' id or a series a film's, so an entry OMDb lists as the other kind is left out.
     */
    internal suspend fun omdb(
        details: AnimeDetails,
        imdbId: String,
    ): OmdbRatings? {
        val film = details.card.format == "MOVIE"
        return omdb.ratings(imdbId)?.takeIf { it.film == film }?.let { if (film) it else it.copy(rottenTomatoes = null) }
    }
}
