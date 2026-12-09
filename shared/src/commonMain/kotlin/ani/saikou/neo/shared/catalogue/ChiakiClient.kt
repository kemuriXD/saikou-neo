package ani.saikou.neo.shared.catalogue

import ani.saikou.neo.shared.log.AppLog
import com.apollographql.apollo.api.http.HttpMethod
import com.apollographql.apollo.api.http.HttpRequest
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

/** How an entry in Chiaki's watch order fits the series. */
public enum class ChiakiKind {
    /** Part of the story. */
    Main,

    /** A recap, or a short side entry Chiaki greys out. Worth a look, but the story doesn't need it. */
    Optional,

    /** A music video, trailer or advert. */
    Extra,
}

/** One entry in Chiaki's watch order for a series. */
public data class ChiakiEntry(
    val malId: Int,
    /** Null when AniList doesn't have the entry, as with many recaps. */
    val aniListId: Int?,
    val title: String,
    /** Chiaki's name for the format, such as `TV`, `Movie`, `ONA` or `TV Special`. */
    val format: String?,
    val episodes: Int?,
    val episodeMinutes: Int?,
    /** When it started, or a film came out. */
    val started: AirDate?,
    val kind: ChiakiKind,
    /** Other entries by MAL id, each with what it is to this one in MAL's words, such as `Sequel` or `Summary`. */
    val related: Map<Int, String> = emptyMap(),
)

/**
 * Reads Chiaki's watch order for a series: every entry, by air date, recaps and shorts included (ADR 0088). Chiaki has no
 * API, so this reads its page for one show at a time and keeps what it found, for the session and on a [ChiakiShelf]. It allows about 15 quick
 * requests from an address before it blocks it for a while, so nothing here asks twice for a series it already has.
 */
public class ChiakiClient internal constructor(
    private val engine: HttpEngine,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val shelf: ChiakiShelf? = null,
) {
    /** Keeps answers on [shelf], when given, so a series isn't asked for again after the app restarts. */
    public constructor(shelf: ChiakiShelf? = null) : this(DefaultHttpEngine(TIMEOUT_MILLIS), shelf = shelf)

    // The last few shows' orders, oldest first. A map keeps the order things were put in.
    private val kept = mutableMapOf<Int, List<ChiakiEntry>>()
    private val keptLock = Mutex()

    /** The series [malId] belongs to, in Chiaki's order, or null when Chiaki doesn't list it or can't answer. */
    public suspend fun watchOrder(malId: Int): List<ChiakiEntry>? {
        // Asking for a show again moves it to the end, so the one left alone longest goes first.
        // Chiaki's order is the same for every show in a series, so a kept one that lists this show is its answer too.
        keptLock
            .withLock {
                val key =
                    kept.keys.firstOrNull { it == malId } ?: kept.entries.firstOrNull { (_, order) -> order.any { it.malId == malId } }?.key
                key?.let { kept.remove(it)?.also { order -> kept[it] = order } }
            }?.let { return it }
        shelf?.series(malId)?.let { order ->
            keep(malId, order)
            return order
        }
        val order = page("$CHIAKI_URL/?/tools/watch_order/id/$malId")?.let(::chiakiWatchOrder)?.takeIf { it.isNotEmpty() }
        if (order != null) {
            keep(malId, order)
            shelf?.keep(order)
        }
        return order
    }

    private suspend fun keep(
        malId: Int,
        order: List<ChiakiEntry>,
    ) = keptLock.withLock {
        kept[malId] = order
        if (kept.size > KEPT_SHOWS) kept.remove(kept.keys.first())
    }

    private suspend fun page(url: String): String? =
        withContext(io) {
            try {
                val response =
                    engine.execute(
                        // Named, as Chiaki can tell who's asking.
                        HttpRequest.Builder(HttpMethod.Get, url).addHeader("User-Agent", "SaikouNeo").build(),
                    )
                if (response.statusCode != 200) AppLog.w(TAG, "Request answered ${response.statusCode}")
                response.readIfOk { it.readUtf8() }
            } catch (e: ApolloException) {
                AppLog.w(TAG, "Request failed", e)
                null
            } catch (e: IOException) {
                AppLog.w(TAG, "Request failed", e)
                null
            }
        }

    private companion object {
        const val CHIAKI_URL = "https://chiaki.site"
        const val TAG = "Chiaki"
        const val TIMEOUT_MILLIS = 15_000L
        const val KEPT_SHOWS = 20
    }
}

private val ROW = Regex("""<tr\b([^>]*\bdata-id="\d+"[^>]*)>(.*?)</tr>""", RegexOption.DOT_MATCHES_ALL)
private val ATTRIBUTE = Regex("""([\w-]+)=(?:"([^"]*)"|'([^']*)')""")
private val TITLE = Regex("""<span class="wo_title">(.*?)</span>""", RegexOption.DOT_MATCHES_ALL)
private val META = Regex("""<span class="wo_meta">(.*?)<span class="wo_rating">""", RegexOption.DOT_MATCHES_ALL)
private val WHITESPACE = Regex("""\s+""")
private val RELATED = Regex(""""(\d+)"\s*:\s*"([^"]*)"""")

// Chiaki's type numbers, which are MAL's: 6 music, 7 advert, 8 trailer.
private val EXTRA_TYPES = setOf(6, 7, 8)

/** The entries in a Chiaki watch order page, in its order. Only its `wo_list` table counts. A page without one has none. */
internal fun chiakiWatchOrder(html: String): List<ChiakiEntry> {
    val list = html.substringAfter("id=\"wo_list\"", missingDelimiterValue = "").substringBefore("</table>")
    return ROW.findAll(list).mapNotNull { entry(it.groupValues[1], it.groupValues[2]) }.toList()
}

private fun entry(
    tag: String,
    body: String,
): ChiakiEntry? {
    val attributes = ATTRIBUTE.findAll(tag).associate { it.groupValues[1] to it.groupValues[2].ifEmpty { it.groupValues[3] } }
    val malId = attributes["data-id"]?.toIntOrNull() ?: return null
    val title =
        TITLE
            .find(body)
            ?.groupValues
            ?.get(1)
            ?.let(::unescape)
            ?.trim()
            ?.takeIf { it.isNotEmpty() } ?: return null
    // "Jul 3, 2009 – Jun 25, 2010 | TV | 15ep × 25min. |"
    val meta =
        META
            .find(body)
            ?.groupValues
            ?.get(1)
            ?.split('|')
            ?.map { it.replace(WHITESPACE, " ").trim() }
            .orEmpty()
    val type = attributes["data-type"]?.toIntOrNull()
    // An entry that relates to a "Full Story" sums one up.
    val related =
        RELATED
            .findAll(unescape(attributes["data-related"].orEmpty()))
            .mapNotNull { match -> match.groupValues[1].toIntOrNull()?.let { it to match.groupValues[2] } }
            .toMap()
    val recap = "Full Story" in related.values
    val secondary = "wo_row_secondary" in attributes["class"].orEmpty()
    return ChiakiEntry(
        malId = malId,
        aniListId = attributes["data-anilist-id"]?.toIntOrNull(),
        title = title,
        format = meta.getOrNull(1)?.takeIf { it.isNotEmpty() },
        episodes = attributes["data-eps"]?.toIntOrNull()?.takeIf { it > 0 },
        episodeMinutes =
            attributes["data-duration"]?.toIntOrNull()?.takeIf { it > 0 }?.let {
                (it + SECONDS_PER_MINUTE / 2) /
                    SECONDS_PER_MINUTE
            },
        started = meta.firstOrNull()?.let(::startOf),
        kind =
            when {
                type in EXTRA_TYPES -> ChiakiKind.Extra
                recap || secondary -> ChiakiKind.Optional
                else -> ChiakiKind.Main
            },
        related = related,
    )
}

private const val SECONDS_PER_MINUTE = 60

private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
private val FULL_DATE = Regex("""^([A-Z][a-z]{2}) (\d{1,2}), (\d{4})""")
private val MONTH_DAY = Regex("""^([A-Z][a-z]{2}) (\d{1,2})\b""")
private val YEAR = Regex("""\b(\d{4})\b""")
private val MONTH_YEAR = Regex("""^([A-Z][a-z]{2}) (\d{4})""")

/**
 * When a run of dates such as "Jul 3, 2009 – Jun 25, 2010" starts. A run within one year names the year once, at its end:
 * "Jan 8 – Mar 18, 2012". An unknown day or month counts as the first.
 */
private fun startOf(dates: String): AirDate? {
    FULL_DATE.find(dates)?.destructured?.let { (month, day, year) -> return date(year, month, day) }
    MONTH_YEAR.find(dates)?.destructured?.let { (month, year) -> return date(year, month, "1") }
    val year = YEAR.find(dates)?.groupValues?.get(1) ?: return null
    MONTH_DAY.find(dates)?.destructured?.let { (month, day) -> return date(year, month, day) }
    return year.toIntOrNull()?.let { AirDate(it, 1, 1) }
}

private fun date(
    year: String,
    month: String,
    day: String,
): AirDate? {
    val number = MONTHS.indexOf(month).takeIf { it >= 0 } ?: return null
    return AirDate(year.toIntOrNull() ?: return null, number + 1, day.toIntOrNull() ?: 1)
}

private val ENTITY = Regex("""&(#\d+|#[xX][0-9a-fA-F]+|amp|lt|gt|quot|apos);""")

private fun unescape(text: String): String =
    ENTITY.replace(text) {
        when (val name = it.groupValues[1]) {
            "amp" -> {
                "&"
            }

            "lt" -> {
                "<"
            }

            "gt" -> {
                ">"
            }

            "quot" -> {
                "\""
            }

            "apos" -> {
                "'"
            }

            // One that names no character, such as one too big for an Int, is left as written rather than failing the page.
            else -> {
                numericEntityText(name.drop(1)) ?: it.value
            }
        }
    }
