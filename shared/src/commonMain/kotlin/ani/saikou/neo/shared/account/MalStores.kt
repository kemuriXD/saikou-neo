package ani.saikou.neo.shared.account

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import okio.Path.Companion.toPath

private const val PREFIX = "pending_"
private const val SEPARATOR = ";"

/**
 * Keeps the [MalQueue] in a file, so changes still wait after the app restarts. It holds AniList and MyAnimeList show
 * and user IDs, never the token. Only one store may have a file open at a time, so the app makes one and shares it.
 *
 * Each show is `user;malId;kind;value`, with `;kind;value` again for each later change, and an empty `malId` until it's
 * known. Earlier versions kept one change with an ID, which reads the same way.
 */
public class MalQueueStore private constructor(
    private val dataStore: DataStore<Preferences>,
) : MalQueue {
    override suspend fun all(): List<MalPending> =
        dataStore.data.first().asMap().mapNotNull { (key, value) ->
            val animeId = key.name.removePrefix(PREFIX).toIntOrNull() ?: return@mapNotNull null
            val fields = (value as? String)?.split(SEPARATOR) ?: return@mapNotNull null
            val userId = fields.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
            val malText = fields.getOrNull(1) ?: return@mapNotNull null
            val malId = if (malText.isEmpty()) null else malText.toIntOrNull() ?: return@mapNotNull null
            val pairs = fields.drop(2).takeIf { it.isNotEmpty() && it.size % 2 == 0 } ?: return@mapNotNull null
            // A change this version doesn't know leaves the show's changes unread, rather than sent in part.
            val changes = pairs.chunked(2).map { (kind, value) -> change(kind, value) ?: return@mapNotNull null }
            MalPending(animeId, malId, userId, changes)
        }

    override suspend fun put(pending: MalPending) {
        val changes = pending.changes.flatMap { it.fields().toList() }
        val value = (listOf(pending.userId.toString(), pending.malId?.toString().orEmpty()) + changes).joinToString(SEPARATOR)
        dataStore.edit { it[key(pending.animeId)] = value }
    }

    override suspend fun remove(animeId: Int) {
        dataStore.edit { it.remove(key(animeId)) }
    }

    private fun key(animeId: Int) = stringPreferencesKey("$PREFIX$animeId")

    public companion object {
        /** A store kept in the file at [path], which reads and writes in [scope] until that ends. */
        public fun at(
            path: String,
            scope: CoroutineScope,
        ): MalQueueStore = MalQueueStore(PreferenceDataStoreFactory.createWithPath(scope = scope) { path.toPath() })
    }
}

/** Keeps [MalIds] in a file. Each is two small numbers, so it's left to grow with the shows opened. */
public class MalIdStore private constructor(
    private val dataStore: DataStore<Preferences>,
) : MalIds {
    override suspend fun malId(animeId: Int): Int? = dataStore.data.first()[intPreferencesKey("$animeId")]

    override suspend fun remember(
        animeId: Int,
        malId: Int,
    ) {
        dataStore.edit { it[intPreferencesKey("$animeId")] = malId }
    }

    public companion object {
        /** A store kept in the file at [path], which reads and writes in [scope] until that ends. */
        public fun at(
            path: String,
            scope: CoroutineScope,
        ): MalIdStore = MalIdStore(PreferenceDataStoreFactory.createWithPath(scope = scope) { path.toPath() })
    }
}

private fun MalChange.fields(): Pair<String, String> =
    when (this) {
        is MalChange.Watched -> "watched" to "$episode"
        is MalChange.Status -> "status" to to.name
        MalChange.Removed -> "removed" to ""
        is MalChange.MarkedWatched -> "marked" to "$upTo"
        is MalChange.MarkedUnwatched -> "unmarked" to "$episode"
        is MalChange.MovedBack -> "moved" to "$progress"
    }

// A change this version doesn't know, such as one a newer version left, is skipped.
private fun change(
    kind: String?,
    value: String?,
): MalChange? {
    val number = value?.toIntOrNull()
    return when (kind) {
        "watched" -> number?.let(MalChange::Watched)
        "status" -> ListStatus.entries.firstOrNull { it.name == value }?.let(MalChange::Status)
        "removed" -> MalChange.Removed
        "marked" -> number?.let(MalChange::MarkedWatched)
        "unmarked" -> number?.let(MalChange::MarkedUnwatched)
        "moved" -> number?.let(MalChange::MovedBack)
        else -> null
    }
}
