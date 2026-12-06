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
                try {
                    source.buffer.jsonReader().fields(nested = setOf("my_list_status"))
                } catch (_: Exception) {
                    // Not JSON, such as an error page from a proxy, or nested too deep.
                    null
                } ?: return@call AniListResult.Failure(AniListError.Unexpected("Not an anime"))
            AniListResult.Success(showEntry(json, malId))
        }

    override suspend fun save(
        token: String,
        malId: Int,
        update: ProgressUpdate,
    ): AniListResult<Unit> {
        val body = form(update).toRequestBody(FORM)
        return call(token, Request.Builder().url(statusUrl(malId)).patch(body)) { AniListResult.Success(Unit) }
    }

    override suspend fun remove(
        token: String,
        malId: Int,
    ): AniListResult<Unit> =
        call(token, Request.Builder().url(statusUrl(malId)).delete(), missingIsDone = true) { AniListResult.Success(Unit) }

    private fun statusUrl(malId: Int) = "${baseUrl}anime/$malId/my_list_status"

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
                        200 -> read(response)

                        // Removing a show that isn't on the list has nothing left to do.
                        404 if missingIsDone -> read(response)

                        401 -> AniListResult.Failure(AniListError.SignedOut)

                        429 -> AniListResult.Failure(AniListError.RateLimited(1.minutes))

                        else -> AniListResult.Failure(AniListError.Http(response.code))
                    }
                }
            } catch (e: IOException) {
                AniListResult.Failure(AniListError.Network(e.message))
            }
        }

    internal companion object {
        private const val API_URL = "https://api.myanimelist.net/v2/"
        private const val MAX_BODY_BYTES = 64L * 1024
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
            ListEntry(
                listStatus,
                (it["num_episodes_watched"] as? Number)?.toInt() ?: 0,
                hasStartDate = (it["start_date"] as? String).isNullOrEmpty().not(),
                repeat = (it["num_times_rewatched"] as? Number)?.toInt() ?: 0,
                hasFinishDate = (it["finish_date"] as? String).isNullOrEmpty().not(),
            )
        }
    return ShowEntry(episodes, entry, finished = json["status"] == "finished_airing", malId = malId)
}

/** [update] as MyAnimeList's form fields. Score and notes are never sent. */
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
        update.startedAt?.let { add("start_date" to it.iso) }
        update.completedAt?.let { add("finish_date" to it.iso) }
        update.repeat?.let { add("num_times_rewatched" to it.toString()) }
    }.joinToString("&") { (name, value) -> "$name=$value" }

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
