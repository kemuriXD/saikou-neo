package ani.saikou.neo.shared.catalogue

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import okio.Path.Companion.toPath

/** Chiaki's answers, kept between runs of the app so a series isn't asked for again for a week (ADR 0088). */
public interface ChiakiShelf {
    /** The kept series that lists [malId], or null when none does or it was kept a week ago or more. */
    public suspend fun series(malId: Int): List<ChiakiEntry>?

    /** Keeps [order], in place of an earlier answer for the same series. */
    public suspend fun keep(order: List<ChiakiEntry>)
}

private const val DAY_MILLIS = 24 * 60 * 60 * 1000L

/** Chiaki's orders change when a new season is announced, so a week keeps them close to current. */
private const val KEPT_MILLIS = 7 * DAY_MILLIS

/** About a week of browsing. Each series takes a few kilobytes. */
private const val KEPT_SERIES = 50

private const val SERIES = "series_"
private const val FIELDS = "\t"
private const val LINES = "\n"

/**
 * Keeps a [ChiakiShelf] in a file, a series to a key under the first entry's MAL id. Only one store may have a file open
 * at a time, so the app makes one and shares it. [clock] says when it is.
 */
public class ChiakiShelfStore private constructor(
    private val dataStore: DataStore<Preferences>,
    private val clock: () -> Long,
) : ChiakiShelf {
    override suspend fun series(malId: Int): List<ChiakiEntry>? =
        dataStore.data
            .first()
            .shelved()
            .filter { clock() - it.keptAt < KEPT_MILLIS }
            .firstOrNull { shelved -> shelved.order.any { it.malId == malId } }
            ?.order

    override suspend fun keep(order: List<ChiakiEntry>) {
        val first = order.firstOrNull() ?: return
        val now = clock()
        dataStore.edit { saved ->
            saved[stringPreferencesKey("$SERIES${first.malId}")] = encodeShelved(Shelved(now, order))
            // Old answers go, then the oldest past the limit.
            val stale =
                saved.shelved().let { all ->
                    all.filter { now - it.keptAt >= KEPT_MILLIS } + all.sortedByDescending { it.keptAt }.drop(KEPT_SERIES)
                }
            stale.forEach { saved.remove(stringPreferencesKey("$SERIES${it.order.first().malId}")) }
        }
    }

    public companion object {
        /** A store kept in the file at [path], which reads and writes in [scope] until that ends. */
        public fun at(
            path: String,
            scope: CoroutineScope,
            clock: () -> Long,
        ): ChiakiShelfStore = ChiakiShelfStore(PreferenceDataStoreFactory.createWithPath(scope = scope) { path.toPath() }, clock)
    }
}

private class Shelved(
    val keptAt: Long,
    val order: List<ChiakiEntry>,
)

private fun Preferences.shelved(): List<Shelved> =
    asMap().mapNotNull { (key, value) -> if (key.name.startsWith(SERIES)) (value as? String)?.let(::decodeShelved) else null }

private val BREAKS = Regex("[\t\r\n]")

/** When it was kept, then an entry a line. MAL's relation names never hold `=` or `;`. */
private fun encodeShelved(shelved: Shelved): String =
    (
        listOf(shelved.keptAt.toString()) +
            shelved.order.map { entry ->
                listOf(
                    entry.malId.toString(),
                    entry.aniListId?.toString().orEmpty(),
                    entry.title.replace(BREAKS, " "),
                    entry.format.orEmpty(),
                    entry.episodes?.toString().orEmpty(),
                    entry.episodeMinutes?.toString().orEmpty(),
                    entry.started?.let { "${it.year}-${it.month}-${it.day}" }.orEmpty(),
                    entry.kind.name,
                    entry.related.entries.joinToString(";") { (id, name) -> "$id=$name" },
                ).joinToString(FIELDS)
            }
    ).joinToString(LINES)

/** Reads what [encodeShelved] wrote, or null when it can't, so the series is asked for again. */
private fun decodeShelved(text: String): Shelved? {
    val lines = text.split(LINES)
    val keptAt = lines.first().toLongOrNull() ?: return null
    val order = lines.drop(1).map { decodeEntry(it) ?: return null }
    return Shelved(keptAt, order).takeIf { order.isNotEmpty() }
}

private fun decodeEntry(line: String): ChiakiEntry? {
    val fields = line.split(FIELDS)
    if (fields.size != 9) return null
    val started =
        fields[6].split('-').mapNotNull(String::toIntOrNull).takeIf { it.size == 3 }?.let { (year, month, day) ->
            AirDate(year, month, day)
        }
    return ChiakiEntry(
        malId = fields[0].toIntOrNull() ?: return null,
        aniListId = fields[1].toIntOrNull(),
        title = fields[2],
        format = fields[3].ifEmpty { null },
        episodes = fields[4].toIntOrNull(),
        episodeMinutes = fields[5].toIntOrNull(),
        started = started,
        kind = ChiakiKind.entries.firstOrNull { it.name == fields[7] } ?: return null,
        related =
            fields[8]
                .split(';')
                .mapNotNull { pair ->
                    val (id, name) = pair.split('=', limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
                    id.toIntOrNull()?.let { it to name }
                }.toMap(),
    )
}
