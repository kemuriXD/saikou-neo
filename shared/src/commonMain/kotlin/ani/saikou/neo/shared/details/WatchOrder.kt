package ani.saikou.neo.shared.details

import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.catalogue.AnimeDetails
import ani.saikou.neo.shared.catalogue.AnimeTitle
import ani.saikou.neo.shared.catalogue.ChiakiEntry
import ani.saikou.neo.shared.catalogue.ChiakiKind
import ani.saikou.neo.shared.catalogue.RelatedAnime
import ani.saikou.neo.shared.catalogue.Relation

/** One anime in a watch order, and how it's related to the show on Details, or null for that show. */
public data class WatchOrderStep(
    val card: AnimeCard,
    val relation: Relation?,
)

/**
 * The show and the anime AniList relates to it, in the order they came out. One without a date isn't out yet, so it
 * comes last.
 */
public fun AnimeDetails.watchOrder(): List<WatchOrderStep> =
    (listOf(WatchOrderStep(card, null)) + related.map { WatchOrderStep(it.card, it.relation) })
        .distinctBy { it.card.id }
        .sortedWith(compareBy(nullsLast()) { step: WatchOrderStep -> step.card.seasonYear }.thenBy(nullsLast()) { it.card.season })

/** The anime to watch after this one: its earliest sequel, or one with no date yet if that's all there is. */
public fun AnimeDetails.nextEntry(): AnimeCard? =
    related
        .filter { it.relation == Relation.SEQUEL }
        .sortedWith(compareBy(nullsLast()) { sequel: RelatedAnime -> sequel.card.seasonYear }.thenBy(nullsLast()) { it.card.season })
        .firstOrNull()
        ?.card

/** One entry in Chiaki's watch order for the show on Details (ADR 0088). */
public data class ChiakiStep(
    /** AniList's card, or one with Chiaki's title and MAL's cover when AniList doesn't have the entry. */
    val card: AnimeCard,
    /** A recap or a short side entry, which the story doesn't need. */
    val optional: Boolean,
    /** False when AniList doesn't have the entry, so there's no Details page to open. */
    val openable: Boolean,
    /** The show on Details. */
    val here: Boolean,
    /** How it's related to the show on Details, when Chiaki says and the app has a name for it. */
    val relation: Relation? = null,
)

/**
 * Chiaki's [order] as steps, with AniList's [cards] by id, leaving out music videos, trailers and adverts. The show on
 * Details is [animeId] on AniList, or [malId] on MAL where Chiaki has no AniList id for it. An entry AniList doesn't have
 * takes its cover from [covers], by MAL id. Null when nothing is left but this show.
 */
internal fun chiakiSteps(
    order: List<ChiakiEntry>,
    cards: Map<Int, AnimeCard>,
    animeId: Int,
    malId: Int?,
    covers: Map<Int, String> = emptyMap(),
): List<ChiakiStep>? {
    fun isHere(entry: ChiakiEntry) = entry.aniListId == animeId || entry.malId == malId
    val here = order.firstOrNull(::isHere)
    val steps =
        order.filter { it.kind != ChiakiKind.Extra }.map { entry ->
            // This show is AniList's [animeId] even when Chiaki's row for it has no AniList id.
            val card = (if (isHere(entry)) cards[animeId] else null) ?: entry.aniListId?.let(cards::get)
            ChiakiStep(
                card = card ?: entry.standIn(covers[entry.malId]),
                optional = entry.kind == ChiakiKind.Optional,
                openable = card != null,
                here = isHere(entry),
                relation = if (isHere(entry)) null else here?.relationOf(entry),
            )
        }
    return steps.takeIf { it.size > 1 }
}

/**
 * What [entry] is to this show, as this show's row names it, or else worked out from [entry]'s own row. MAL's other
 * relations, such as summaries and alternative versions, get no name.
 */
private fun ChiakiEntry.relationOf(entry: ChiakiEntry): Relation? =
    related[entry.malId]?.let(MAL_RELATIONS::get)
        ?: entry.related[malId]?.let(INVERSE_RELATIONS::get)

private val MAL_RELATIONS =
    mapOf(
        "Prequel" to Relation.PREQUEL,
        "Sequel" to Relation.SEQUEL,
        "Side Story" to Relation.SIDE_STORY,
        "Parent Story" to Relation.PARENT,
        "Spin-off" to Relation.SPIN_OFF,
    )

// Seen from the other entry: when this show is its prequel, it's this show's sequel.
private val INVERSE_RELATIONS =
    mapOf(
        "Prequel" to Relation.SEQUEL,
        "Sequel" to Relation.PREQUEL,
        "Side Story" to Relation.PARENT,
    )

/** A card for an entry AniList doesn't have, from what Chiaki says. Its id is negative, so it never meets an AniList one. */
private fun ChiakiEntry.standIn(cover: String?): AnimeCard =
    AnimeCard(
        id = -malId,
        title = AnimeTitle(romaji = title, english = null, native = null),
        coverImageUrl = cover,
        coverColor = null,
        bannerImageUrl = null,
        format = format?.let { CHIAKI_FORMATS[it] ?: it },
        episodes = episodes,
        averageScore = null,
        season = null,
        seasonYear = started?.year,
    )

// Chiaki's format names as AniList's, so they read the same on a card.
private val CHIAKI_FORMATS =
    mapOf(
        "TV" to "TV",
        "Movie" to "MOVIE",
        "OVA" to "OVA",
        "ONA" to "ONA",
        "Special" to "SPECIAL",
        "TV Special" to "SPECIAL",
        "Music" to "MUSIC",
    )
