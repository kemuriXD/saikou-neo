package ani.saikou.neo.shared.catalogue

import com.apollographql.apollo.api.http.HttpMethod
import com.apollographql.apollo.api.http.HttpRequest
import com.apollographql.apollo.api.json.JsonReader
import com.apollographql.apollo.api.json.jsonReader
import com.apollographql.apollo.exception.ApolloException
import com.apollographql.apollo.network.http.DefaultHttpEngine
import com.apollographql.apollo.network.http.HttpEngine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okio.IOException
import kotlin.time.Clock

/**
 * A static copy of AniList's anime catalogue, rebuilt each day in a public GitHub repository and served by jsDelivr, for
 * when AniList fails while the TV is online (#670). The latest commit is looked up on GitHub at most once an hour and
 * read at that commit, so the copy follows each rebuild without an app update. Only the catalogue and each show's own
 * metadata file are read: titles, art, story and episodes. Music videos, adult shows and entries with no format are left
 * out. [now] is the time in milliseconds.
 */
public class BackupCatalogue internal constructor(
    private val engine: HttpEngine,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    public constructor() : this(DefaultHttpEngine(TIMEOUT_MILLIS))

    // Each is held while its value is fetched, so rows asking at once share one download.
    private val versionLock = Mutex()
    private val catalogueLock = Mutex()

    // The commit the copy is read at, or "main" without GitHub, and when it was looked up.
    private var version: Pair<String, Long>? = null

    // The catalogue at that commit, with the shows the app can use.
    private var catalogue: Pair<String, List<BackupEntry>>? = null

    /** What's airing, most popular first. AniList's trending isn't in the copy. */
    public suspend fun trending(
        page: Int,
        perPage: Int,
        showUnreleased: Boolean,
    ): AnimePage? = list(page, perPage, showUnreleased) { it.status == RELEASING }

    public suspend fun popular(
        page: Int,
        perPage: Int,
        showUnreleased: Boolean,
    ): AnimePage? = list(page, perPage, showUnreleased) { true }

    /** The shows of [year], most popular first. The catalogue has no seasons, so it's the whole year. */
    public suspend fun season(
        year: Int,
        page: Int,
        perPage: Int,
        showUnreleased: Boolean,
    ): AnimePage? = list(page, perPage, showUnreleased) { it.year == year }

    /**
     * The shows of [genre] that fit [filter], most popular first. Null with a season set: the catalogue has none, and the
     * whole year in its place would be wrong.
     */
    public suspend fun genre(
        genre: String,
        page: Int,
        perPage: Int,
        showUnreleased: Boolean,
        filter: GenreFilter = GenreFilter.NONE,
    ): AnimePage? {
        if (filter.season != null) return null
        val formats = filter.formats?.map { it.name }
        return list(page, perPage, showUnreleased) {
            genre in it.genres && (filter.year == null || it.year == filter.year) && (formats == null || it.format in formats)
        }
    }

    /** Shows whose title has [text] in it, whatever the case, most popular first. */
    public suspend fun search(
        text: String,
        filter: SearchFilter,
        page: Int,
        perPage: Int,
        showUnreleased: Boolean,
    ): AnimePage? {
        val wanted = text.trim().lowercase()
        return list(page, perPage, showUnreleased) { entry ->
            wanted in entry.title.lowercase() &&
                when (filter) {
                    SearchFilter.ALL -> true
                    SearchFilter.TV -> entry.format == "TV" || entry.format == "TV_SHORT"
                    SearchFilter.MOVIES -> entry.format == "MOVIE"
                    SearchFilter.AIRING -> entry.status == RELEASING
                }
        }
    }

    /** One show's details from its own file, or null if the copy doesn't have it or can't be reached. */
    public suspend fun details(id: Int): AnimeDetails? = file(id)?.toDetails()

    /**
     * The anime series [id] belongs to, follows, is followed by or is another version of, in that order with TV series
     * first in each, as [AniListClient.relatedSeries] lists them. Null if the copy doesn't have it.
     */
    public suspend fun relatedSeries(id: Int): List<Int>? {
        val show = file(id)?.map("anilist") ?: return null
        return show
            .map("relations")
            ?.list("edges")
            .orEmpty()
            .mapNotNull { edge ->
                val related = edge as? Map<*, *> ?: return@mapNotNull null
                val rank = SERIES_RELATIONS.indexOf(related.string("relationType")).takeIf { it >= 0 } ?: return@mapNotNull null
                val node = related.map("node") ?: return@mapNotNull null
                val format = node.string("format")?.takeIf { it in ANIME_FORMATS } ?: return@mapNotNull null
                node.int("id")?.let { SeriesLink(it, rank, tv = format == "TV") }
            }.sortedWith(compareBy({ it.rank }, { !it.tv }))
            .map { it.id }
    }

    /** The show's own file. Its `anilist` object is the show as AniList last sent it. */
    private suspend fun file(id: Int): Map<*, *>? {
        val base = base()
        val file = get("$base/anime/${id / SHARD}/$id/index.json") as? Map<*, *> ?: return null
        // A file that isn't this show's is ignored, so a mistake in the copy can't put one show in another's place.
        return file.takeIf { it.map("anilist")?.int("id") == id }
    }

    private suspend fun list(
        page: Int,
        perPage: Int,
        showUnreleased: Boolean,
        keep: (BackupEntry) -> Boolean,
    ): AnimePage? {
        val shows = entries() ?: return null
        val picked = shows.filter { (showUnreleased || it.status != NOT_YET_RELEASED) && keep(it) }
        val from = (page - 1).coerceAtLeast(0) * perPage
        return AnimePage(picked.drop(from).take(perPage).map { it.card }, hasNextPage = picked.size > from + perPage)
    }

    /** The catalogue at the latest commit, most popular first, read once per commit. */
    private suspend fun entries(): List<BackupEntry>? {
        val base = base()
        return catalogueLock.withLock {
            catalogue?.takeIf { it.first == base }?.second
                ?: (get("$base/index.json") as? List<*>)
                    ?.mapNotNull { (it as? Map<*, *>)?.toEntry() }
                    ?.sortedByDescending { it.popularity }
                    ?.also { catalogue = base to it }
        }
    }

    /** Where the copy is read from: the latest commit, looked up once an hour, or the main branch without GitHub. */
    private suspend fun base(): String =
        versionLock.withLock {
            val time = now()
            val ref =
                version?.takeIf { time - it.second <= VERSION_LASTS_MILLIS }?.first
                    ?: (((get(COMMIT_URL) as? Map<*, *>)?.get("sha") as? String)?.takeIf { SHA.matches(it) } ?: "main")
                        .also { version = it to time }
            "$CDN@$ref/data"
        }

    private suspend fun get(url: String): Any? =
        withContext(io) {
            try {
                val request =
                    HttpRequest
                        .Builder(HttpMethod.Get, url)
                        // GitHub asks every caller to say who it is.
                        .addHeader("User-Agent", "SaikouNeo")
                        .build()
                engine.execute(request).readIfOk { it.jsonReader().readValue() }
            } catch (_: ApolloException) {
                null
            } catch (_: IOException) {
                null
            }
        }

    private companion object {
        const val COMMIT_URL = "https://api.github.com/repos/sanilili/media-index/commits/main"
        const val CDN = "https://cdn.jsdelivr.net/gh/sanilili/media-index"
        const val TIMEOUT_MILLIS = 20_000L
        const val VERSION_LASTS_MILLIS = 60 * 60 * 1_000L
        const val SHARD = 1_000
        val SHA = Regex("[0-9a-f]{40}")
    }
}

private const val RELEASING = "RELEASING"
private const val NOT_YET_RELEASED = "NOT_YET_RELEASED"

/** The formats the app shows. Music videos, and entries with none, are left out. */
private val ANIME_FORMATS = setOf("TV", "TV_SHORT", "MOVIE", "SPECIAL", "OVA", "ONA")

/** AniList's genre for adult shows, which lists and search never show. */
private const val ADULT_GENRE = "Hentai"

/** One show in the catalogue, with what lists need to pick and sort it. */
private class BackupEntry(
    val card: AnimeCard,
    val title: String,
    val status: String?,
    val format: String,
    val year: Int?,
    val popularity: Int,
    val genres: List<String>,
)

private fun Map<*, *>.toEntry(): BackupEntry? {
    val id = int("id") ?: return null
    val format = string("format")?.takeIf { it in ANIME_FORMATS } ?: return null
    val genres = strings("genres")
    if (ADULT_GENRE in genres) return null
    val title = string("title") ?: return null
    val card =
        AnimeCard(
            id = id,
            // The catalogue has one title, English where there is one.
            title = AnimeTitle(romaji = title, english = title, native = null),
            coverImageUrl = string("poster")?.largeCover(),
            coverColor = string("poster_color"),
            bannerImageUrl = null,
            format = format,
            episodes = int("episodes"),
            averageScore = int("score"),
            season = null,
            seasonYear = int("year"),
            genres = genres,
        )
    return BackupEntry(card, title, string("status"), format, int("year"), int("popularity") ?: 0, genres)
}

private class SeriesLink(
    val id: Int,
    val rank: Int,
    val tv: Boolean,
)

/** The relations [BackupCatalogue.relatedSeries] follows, in its order. */
private val SERIES_RELATIONS = listOf("PARENT", "PREQUEL", "SEQUEL", "ALTERNATIVE")

/** A show's own file. Its `anilist` object is the show as AniList last sent it. */
private fun Map<*, *>.toDetails(): AnimeDetails? {
    val show = map("anilist") ?: return null
    val card = show.toCard() ?: return null
    if (show["isAdult"] == true) return null
    val next = show.map("nextAiringEpisode")
    return AnimeDetails(
        card = card,
        description = show.string("description"),
        status = show.string("status"),
        episodeMinutes = show.int("duration"),
        genres = show.strings("genres"),
        studios =
            show
                .map("studios")
                ?.list("nodes")
                .orEmpty()
                .mapNotNull { node -> (node as? Map<*, *>)?.takeIf { it["isAnimationStudio"] == true }?.string("name") }
                .distinct(),
        nextEpisode =
            next?.let { episode ->
                val number = episode.int("episode") ?: return@let null
                val at = episode.long("airingAt") ?: return@let null
                NextEpisode(number, at)
            },
        related =
            show
                .map("relations")
                ?.list("edges")
                .orEmpty()
                .mapNotNull { edge ->
                    val related = edge as? Map<*, *> ?: return@mapNotNull null
                    val relation = Relation.entries.firstOrNull { it.name == related.string("relationType") } ?: return@mapNotNull null
                    val node = related.map("node")?.takeIf { it["isAdult"] != true } ?: return@mapNotNull null
                    node.toCard()?.let { RelatedAnime(it, relation) }
                }.sortedBy { it.relation },
        recommendations =
            list("recommendations")
                .orEmpty()
                .mapNotNull { (it as? Map<*, *>)?.takeIf { show -> show["isAdult"] != true }?.toCard() },
        malId = show.int("idMal"),
        startDate =
            show.map("startDate")?.let { date ->
                val year = date.int("year")
                val month = date.int("month")
                val day = date.int("day")
                if (year != null && month != null && day != null) AirDate(year, month, day) else null
            },
    )
}

/** A show in AniList's shape, or null for one that isn't anime the app shows, such as a manga. */
private fun Map<*, *>.toCard(): AnimeCard? {
    val id = int("id") ?: return null
    val format = string("format")?.takeIf { it in ANIME_FORMATS } ?: return null
    val title = map("title")
    val cover = map("coverImage")
    return AnimeCard(
        id = id,
        title = AnimeTitle(romaji = title?.string("romaji"), english = title?.string("english"), native = title?.string("native")),
        coverImageUrl = cover?.string("extraLarge") ?: cover?.string("large")?.largeCover(),
        coverColor = cover?.string("color"),
        bannerImageUrl = string("bannerImage"),
        format = format,
        episodes = int("episodes"),
        averageScore = int("averageScore"),
        season = AnimeSeason.entries.firstOrNull { it.name == string("season") },
        seasonYear = int("seasonYear"),
        country = string("countryOfOrigin"),
        genres = strings("genres"),
        description = string("description"),
    )
}

/** AniList's cover at the size the app shows, from the medium one the catalogue lists. */
private fun String.largeCover(): String = replace("/cover/medium/", "/cover/large/")

private fun Map<*, *>.string(key: String): String? = this[key] as? String

private fun Map<*, *>.int(key: String): Int? = (this[key] as? Number)?.toInt()

private fun Map<*, *>.long(key: String): Long? = (this[key] as? Number)?.toLong()

private fun Map<*, *>.map(key: String): Map<*, *>? = this[key] as? Map<*, *>

private fun Map<*, *>.list(key: String): List<*>? = this[key] as? List<*>

private fun Map<*, *>.strings(key: String): List<String> = list(key).orEmpty().filterIsInstance<String>()

/** The next JSON value as maps, lists, strings, numbers, booleans and nulls. */
private fun JsonReader.readValue(): Any? =
    when (peek()) {
        JsonReader.Token.BEGIN_OBJECT -> {
            beginObject()
            val map = LinkedHashMap<String, Any?>()
            while (hasNext()) map[nextName()] = readValue()
            endObject()
            map
        }

        JsonReader.Token.BEGIN_ARRAY -> {
            beginArray()
            val list = ArrayList<Any?>()
            while (hasNext()) list += readValue()
            endArray()
            list
        }

        JsonReader.Token.NUMBER, JsonReader.Token.LONG -> {
            nextString()?.let { it.toLongOrNull() ?: it.toDoubleOrNull() }
        }

        JsonReader.Token.BOOLEAN -> {
            nextBoolean()
        }

        JsonReader.Token.NULL -> {
            nextNull()
        }

        else -> {
            nextString()
        }
    }
