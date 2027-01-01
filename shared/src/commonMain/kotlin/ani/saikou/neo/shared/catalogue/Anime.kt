package ani.saikou.neo.shared.catalogue

import ani.saikou.neo.shared.details.parseSynopsis

/** An anime's names. AniList fills in whichever it knows. */
public data class AnimeTitle(
    val romaji: String?,
    val english: String?,
    val native: String?,
)

/** The title the app shows everywhere: English, then romaji, then native. AniList's casing is kept. */
public fun AnimeTitle.preferred(): String? = english ?: romaji ?: native

/** An episode AniList says airs in a given time, with its show's titles. */
public data class AiringEpisode(
    val id: Int,
    val title: AnimeTitle,
    val synonyms: List<String>,
    val episode: Int,
)

/** What a catalogue row needs to show one anime. */
public data class AnimeCard(
    val id: Int,
    val title: AnimeTitle,
    val coverImageUrl: String?,
    /** The cover's main colour as `#rrggbb`, for placeholders. */
    val coverColor: String?,
    /** Wide key art, about 1900 × 400. Many anime have none. */
    val bannerImageUrl: String?,
    /** AniList's format name, such as `TV`, `MOVIE` or `ONA`. */
    val format: String?,
    val episodes: Int?,
    /** Average score out of 100. */
    val averageScore: Int?,
    val season: AnimeSeason?,
    val seasonYear: Int?,
    /** Where the show was made, as AniList's country code, such as `JP` or `CN`. */
    val country: String? = null,
    /** AniList's genres, the best fit first as AniList has them. */
    val genres: List<String> = emptyList(),
    /** AniList's synopsis as it sends it. See [story]. */
    val description: String? = null,
)

/** A card, with how many of its episodes are out. See [ani.saikou.neo.shared.home.airedEpisodes]. */
public data class AiredCard(
    val card: AnimeCard,
    val aired: Int?,
)

private val paragraphBreak = Regex("""\s*\n\s*""")

/**
 * The show's story as one paragraph, or null without one. Screens that browse show only a few lines of it, so paragraph
 * breaks would leave them half empty.
 */
public fun AnimeCard.story(): String? = storyParagraph(description)

/** The story in [description], AniList's synopsis, as one paragraph. */
internal fun storyParagraph(description: String?): String? = parseSynopsis(description).story?.replace(paragraphBreak, " ")

/** The banner, or the cover where there's none. */
public val AnimeCard.art: String? get() = bannerImageUrl ?: coverImageUrl

/** What Home's spotlight shows of an anime beyond its card. */
public data class SpotlightFacts(
    /** AniList's synopsis. See [ani.saikou.neo.shared.details.parseSynopsis]. */
    val description: String?,
    val nextEpisode: NextEpisode?,
    /** Its place among AniList's highest rated anime of all time. */
    val ratedRank: Int?,
)

/** One page of results, and whether another page follows. */
public data class AnimePage(
    val items: List<AnimeCard>,
    val hasNextPage: Boolean,
)

/** Everything the details screen shows beyond the card. */
public data class AnimeDetails(
    val card: AnimeCard,
    /** AniList's synopsis. It can still contain `<br>` and `<i>` tags. */
    val description: String?,
    /** AniList's status name, such as `RELEASING` or `FINISHED`. */
    val status: String?,
    val episodeMinutes: Int?,
    val genres: List<String>,
    val studios: List<String>,
    val nextEpisode: NextEpisode?,
    /** Other anime in the show's franchise, in [Relation]'s order. */
    val related: List<RelatedAnime> = emptyList(),
    /** The anime AniList's users recommend most for this one, ten at most. */
    val recommendations: List<AnimeCard> = emptyList(),
    /** AniList has more recommendations than [recommendations] holds. */
    val moreRecommendations: Boolean = false,
    /** The show's id on MyAnimeList, for its MAL score. */
    val malId: Int? = null,
    /** When the show started, or a film came out. */
    val startDate: AirDate? = null,
    /** When each of the first 25 episodes airs, in seconds since 1970, by episode number. */
    val airingAt: Map<Int, Long> = emptyMap(),
    /** What it was made from, as AniList's name for it, such as `MANGA` or `ORIGINAL`. */
    val source: String? = null,
    /** Who's in it, the main ones first, six at most. */
    val characters: List<ShowCharacter> = emptyList(),
    /** AniList's id for the first of [studios]. */
    val studioId: Int? = null,
)

/** Someone in a show. */
public data class ShowCharacter(
    val id: Int,
    val name: String,
    val imageUrl: String?,
    /** One of the leads, rather than in a supporting part. */
    val main: Boolean,
)

/** One page of an anime's recommendations, and the [show] they're for. */
public data class RecommendationsPage(
    val show: AnimeTitle,
    val page: AnimePage,
)

/** How an anime is related to the one on Details. */
public enum class Relation {
    /** The series it's part of, such as a film's TV series. */
    PARENT,
    PREQUEL,
    SEQUEL,
    SIDE_STORY,
    SPIN_OFF,
}

public data class RelatedAnime(
    val card: AnimeCard,
    val relation: Relation,
)

public data class NextEpisode(
    val number: Int,
    val airingAtEpochSeconds: Long,
)

/** AniList's seasons: winter is January to March, and so on by quarter. */
public enum class AnimeSeason {
    WINTER,
    SPRING,
    SUMMER,
    FALL,
    ;

    public companion object {
        /** The season a month (1 to 12) falls in. */
        public fun forMonth(month: Int): AnimeSeason {
            require(month in 1..12) { "Month must be 1 to 12, was $month" }
            return entries[(month - 1) / 3]
        }
    }
}

/** What's [popular] right now, and a picture for each genre that has one, by AniList's name for the genre. */
public data class SearchStart(
    val popular: List<AnimeCard>,
    val genrePictures: Map<String, String>,
)
