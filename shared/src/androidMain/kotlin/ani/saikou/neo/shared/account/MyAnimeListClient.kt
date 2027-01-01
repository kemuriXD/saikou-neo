package ani.saikou.neo.shared.account

import ani.saikou.neo.shared.catalogue.AniListError
import ani.saikou.neo.shared.catalogue.AniListResult
import com.apollographql.apollo.api.json.JsonReader
import com.apollographql.apollo.api.json.jsonReader
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSource
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.minutes

/**
 * [MalListClient] over MyAnimeList's v2 API. Apollo's engine can't send PATCH or DELETE, so it uses OkHttp. The token
 * only ever goes to [baseUrl], which tests point at a local server.
 */
public class MyAnimeListClient(
    private val http: OkHttpClient = defaultClient,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val baseUrl: String = API_URL,
) : MalListClient {
    override suspend fun show(
        token: String,
        malId: Int,
    ): AniListResult<ShowEntry> =
        call(token, Request.Builder().url("${baseUrl}anime/$malId?fields=num_episodes,status,my_list_status").get()) { response ->
            // The answer is a few hundred bytes. A much bigger one isn't an anime, and isn't read into memory. A dropped
            // connection while it's read throws IOException, which waits for the next try.
            val source = response.body.source()
            if (source.request(MAX_BODY_BYTES + 1)) return@call AniListResult.Failure(AniListError.Unexpected("Too large"))
            val json =
                source.json(nested = setOf("my_list_status")) ?: return@call AniListResult.Failure(AniListError.Unexpected("Not an anime"))
            AniListResult.Success(showEntry(json, malId))
        }

    override suspend fun save(
        token: String,
        malId: Int,
        update: ProgressUpdate,
    ): AniListResult<Unit> {
        val body = form(update).toRequestBody(FORM)
        return call(token, Request.Builder().url(statusUrl(malId)).patch(body), read = ::saved)
    }

    override suspend fun restore(
        token: String,
        malId: Int,
        entry: ListEntry,
    ): AniListResult<Unit> {
        val body = form(entry).toRequestBody(FORM)
        return call(token, Request.Builder().url(statusUrl(malId)).patch(body), read = ::saved)
    }

    override suspend fun remove(
        token: String,
        malId: Int,
    ): AniListResult<Unit> =
        call(token, Request.Builder().url(statusUrl(malId)).delete(), missingIsDone = true) { response ->
            // MyAnimeList answers with nothing, or with JSON. A page, such as for maintenance, means it wasn't removed.
            val text = response.body.source().text() ?: return@call AniListResult.Failure(AniListError.Unexpected("Too large"))
            if (text.isEmpty() || text.first() == '{' || text.first() == '[') {
                AniListResult.Success(Unit)
            } else {
                AniListResult.Failure(AniListError.Unexpected("Not removed"))
            }
        }

    private fun statusUrl(malId: Int) = "${baseUrl}anime/$malId/my_list_status"

    // A save counts only once MyAnimeList answers with the entry it saved. A maintenance or proxy page on 200 doesn't.
    private fun saved(response: Response): AniListResult<Unit> {
        val json = response.body.source().json()
        return if (json != null && ("status" in json || "num_episodes_watched" in json)) {
            AniListResult.Success(Unit)
        } else {
            AniListResult.Failure(AniListError.Unexpected("Not saved"))
        }
    }

    private suspend fun <T> call(
        token: String,
        request: Request.Builder,
        missingIsDone: Boolean = false,
        read: (Response) -> AniListResult<T>,
    ): AniListResult<T> =
        // OkHttp blocks while it waits for the network.
        withContext(io) {
            val signed =
                try {
                    request.header("Authorization", "Bearer $token").build()
                } catch (_: IllegalArgumentException) {
                    // A token with characters a header can't carry was never a good one.
                    return@withContext AniListResult.Failure(AniListError.SignedOut)
                }
            try {
                http.newCall(signed).execute().use { response ->
                    when (response.code) {
                        in 200..299 -> read(response)

                        // Removing a show that isn't on the list has nothing left to do.
                        404 if missingIsDone -> read(response)

                        401 -> AniListResult.Failure(AniListError.SignedOut)

                        429 -> AniListResult.Failure(AniListError.RateLimited(1.minutes))

                        // MyAnimeList refuses a bad field with JSON. A page from something in front of it, such as a
                        // proxy, isn't MyAnimeList refusing the change, so the change waits rather than being dropped.
                        400 if response.body.source().json() == null -> AniListResult.Failure(AniListError.Unexpected("Bad request page"))

                        else -> AniListResult.Failure(AniListError.Http(response.code))
                    }
                }
            } catch (e: IOException) {
                AniListResult.Failure(AniListError.Network(e.message))
            }
        }

    internal companion object {
        private const val API_URL = "https://api.myanimelist.net/v2/"
        private val FORM = "application/x-www-form-urlencoded".toMediaType()

        /**
         * Its own client, so the sources' cookies and User-Agent never reach MyAnimeList. A redirect isn't followed, so a
         * save or removal is never sent twice or elsewhere.
         */
        val defaultClient: OkHttpClient by lazy {
            OkHttpClient
                .Builder()
                .callTimeout(30, TimeUnit.SECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .build()
        }
    }
}

/**
 * The JSON object here, read as [fields], or null when it isn't one, such as an error page from a proxy, or it's too
 * large or nested too deep. A dropped connection while it's read throws IOException.
 */
private fun BufferedSource.json(nested: Set<String> = emptySet()): Map<String, Any?>? {
    if (request(MAX_BODY_BYTES + 1)) return null
    return try {
        buffer.jsonReader().fields(nested)
    } catch (_: Exception) {
        null
    }
}

/** The whole answer here, trimmed, or null when it's too large. A dropped connection while it's read throws IOException. */
private fun BufferedSource.text(): String? = if (request(MAX_BODY_BYTES + 1)) null else readUtf8().trim()

private const val MAX_BODY_BYTES = 64L * 1024

/** The anime in [json] as AniList's [ShowEntry]. MyAnimeList keeps a rewatch as completed while rewatching. */
private fun showEntry(
    json: Map<*, *>,
    malId: Int,
): ShowEntry {
    val episodes = (json["num_episodes"] as? Number)?.toInt()?.takeIf { it > 0 }
    val status = json["my_list_status"] as? Map<*, *>
    val entry =
        status?.let {
            val rewatching = it["is_rewatching"] == true
            val listStatus =
                when (it["status"]) {
                    "watching" -> ListStatus.WATCHING
                    "completed" -> if (rewatching) ListStatus.REWATCHING else ListStatus.COMPLETED
                    "on_hold" -> ListStatus.PAUSED
                    "dropped" -> ListStatus.DROPPED
                    else -> ListStatus.PLANNING
                }
            val startedAt = entryDate(it["start_date"] as? String)
            val completedAt = entryDate(it["finish_date"] as? String)
            ListEntry(
                listStatus,
                (it["num_episodes_watched"] as? Number)?.toInt() ?: 0,
                hasStartDate = startedAt != null,
                repeat = (it["num_times_rewatched"] as? Number)?.toInt() ?: 0,
                hasFinishDate = completedAt != null,
                startedAt = startedAt,
                completedAt = completedAt,
                // Out of 10 on MyAnimeList, out of 100 here.
                score = ((it["score"] as? Number)?.toInt() ?: 0) * 10,
            )
        }
    return ShowEntry(episodes, entry, finished = json["status"] == "finished_airing", malId = malId)
}

/** [update] as MyAnimeList's form fields, with an empty date to clear one. Score, notes and private are never sent. */
private fun form(update: ProgressUpdate): String =
    buildList {
        add("num_watched_episodes" to update.progress.toString())
        when (update.status) {
            null -> {}

            ListStatus.REWATCHING -> {
                add("status" to "completed").also { add("is_rewatching" to "true") }
            }

            else -> {
                add("status" to update.status.malName).also { add("is_rewatching" to "false") }
            }
        }
        if (update.startedAt != null || update.clearStart) add("start_date" to update.startedAt?.iso.orEmpty())
        if (update.completedAt != null || update.clearFinish) add("finish_date" to update.completedAt?.iso.orEmpty())
        update.repeat?.let { add("num_times_rewatched" to it.toString()) }
    }.joinToString("&") { (name, value) -> "$name=$value" }

/**
 * [entry] as MyAnimeList's form fields, every one Undo puts back, with an empty date to clear one. The score is the
 * user's own from MyAnimeList, so a removed entry comes back with it. Notes are never sent.
 */
private fun form(entry: ListEntry): String =
    listOf(
        "status" to entry.status.malName,
        "is_rewatching" to (entry.status == ListStatus.REWATCHING).toString(),
        "num_watched_episodes" to entry.progress.toString(),
        "num_times_rewatched" to entry.repeat.toString(),
        "start_date" to entry.startedAt?.iso.orEmpty(),
        "finish_date" to entry.completedAt?.iso.orEmpty(),
        "score" to (entry.score / 10).toString(),
    ).joinToString("&") { (name, value) -> "$name=$value" }

/** A MyAnimeList date, which can be just a year or a year and month. Null when there's none. */
private fun entryDate(text: String?): EntryDate? {
    val parts = text?.split("-") ?: return null
    val year = parts[0].toIntOrNull() ?: return null
    return EntryDate(year, parts.getOrNull(1)?.toIntOrNull(), parts.getOrNull(2)?.toIntOrNull())
}

// As far as the date goes. One with no year is no date.
private val EntryDate.iso: String?
    get() =
        year?.let {
            buildString {
                append(it)
                month?.let { month ->
                    append("-${month.toString().padStart(2, '0')}")
                    day?.let { day -> append("-${day.toString().padStart(2, '0')}") }
                }
            }
        }

private val ListStatus.malName: String
    get() =
        when (this) {
            ListStatus.WATCHING -> "watching"
            ListStatus.COMPLETED, ListStatus.REWATCHING -> "completed"
            ListStatus.PAUSED -> "on_hold"
            ListStatus.DROPPED -> "dropped"
            ListStatus.PLANNING -> "plan_to_watch"
        }

private val ListDate.iso: String
    get() = "$year-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"

/**
 * The fields of the object here with plain values, and the fields named in [nested] as objects of their own plain
 * values. Everything else is skipped, so a deep answer can't run the reader out of stack. Null when it isn't an object.
 */
private fun JsonReader.fields(nested: Set<String> = emptySet()): Map<String, Any?>? {
    if (peek() != JsonReader.Token.BEGIN_OBJECT) return null
    beginObject()
    val fields = mutableMapOf<String, Any?>()
    while (hasNext()) {
        val name = nextName()
        fields[name] =
            when (peek()) {
                JsonReader.Token.BEGIN_OBJECT -> if (name in nested) fields() else null.also { skipValue() }
                JsonReader.Token.BEGIN_ARRAY -> null.also { skipValue() }
                JsonReader.Token.NUMBER, JsonReader.Token.LONG -> nextString()?.toDoubleOrNull()
                JsonReader.Token.BOOLEAN -> nextBoolean()
                JsonReader.Token.NULL -> nextNull()
                else -> nextString()
            }
    }
    endObject()
    return fields
}
