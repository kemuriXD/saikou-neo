package ani.saikou.neo.shared.discord.status

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * [DiscordStatusApi] over Discord's headless sessions endpoint, as Dartotsu calls it. Discord doesn't document the
 * endpoint (ADR 0045), so anything unexpected is [HeadlessResult.Failed] and the status quietly stays as it was. Tokens
 * only ever go to [baseUrl], which tests point at a local server.
 */
public class HeadlessSessionsClient internal constructor(
    private val applicationId: String,
    private val http: OkHttpClient,
    private val io: CoroutineDispatcher,
    private val baseUrl: String,
) : DiscordStatusApi {
    public constructor(applicationId: String) : this(applicationId, defaultClient, Dispatchers.IO, API_URL)

    override suspend fun show(
        accessToken: String,
        activity: DiscordActivity,
        session: String?,
    ): HeadlessResult {
        val body = JSONObject().put("activities", JSONArray().put(activityJson(activity)))
        session?.let { body.put("token", it) }
        return post(accessToken, "users/@me/headless-sessions", body) { response ->
            when (response.code) {
                200 -> {
                    val token =
                        response
                            .json()
                            ?.takeUnless { it.isNull("token") }
                            ?.optString("token")
                            ?.takeIf { it.isNotEmpty() }
                    if (token == null) HeadlessResult.Failed else HeadlessResult.Done(token)
                }

                // Accepted for later. Dartotsu reads retry_after in milliseconds and waits 4 seconds without one.
                202 -> {
                    HeadlessResult.Later(response.json()?.optLong("retry_after", DEFAULT_RETRY_AFTER) ?: DEFAULT_RETRY_AFTER)
                }

                else -> {
                    HeadlessResult.Failed
                }
            }
        }
    }

    override suspend fun delete(
        accessToken: String,
        session: String,
    ): HeadlessResult =
        post(accessToken, "users/@me/headless-sessions/delete", JSONObject().put("token", session)) { response ->
            if (response.isSuccessful) HeadlessResult.Done() else HeadlessResult.Failed
        }

    private fun activityJson(activity: DiscordActivity): JSONObject {
        val json =
            JSONObject()
                .put("application_id", applicationId)
                .put("name", fitted(activity.name))
                .put("type", WATCHING)
                .put("platform", "android")
                .putOpt("details", fitted(activity.details))
                .putOpt("details_url", activity.detailsUrl)
                .putOpt("state", fitted(activity.state))
        if (activity.detailsInMemberList) json.put("status_display_type", DISPLAY_DETAILS)
        if (activity.startMillis != null || activity.endMillis != null) {
            json.put("timestamps", JSONObject().putOpt("start", activity.startMillis).putOpt("end", activity.endMillis))
        }
        json.put(
            "assets",
            JSONObject()
                .putOpt("large_image", activity.largeImage)
                .putOpt("large_text", fitted(activity.largeText))
                .putOpt("large_url", activity.largeUrl)
                .putOpt("small_image", activity.smallImage)
                .putOpt("small_text", fitted(activity.smallText)),
        )
        val buttons = activity.buttons.take(MAX_BUTTONS)
        if (buttons.isNotEmpty()) {
            json.put("buttons", JSONArray(buttons.map { JSONObject().put("label", it.label).put("url", it.url) }))
        }
        return json
    }

    /**
     * [text] in the 2 to 128 characters Discord takes. A long one is cut, never through an emoji, and a one-letter title
     * gets a zero-width space, so neither costs the whole status.
     */
    private fun fitted(text: String?): String? =
        when {
            text == null -> null
            text.length > MAX_TEXT -> text.take(MAX_TEXT - 1).let { if (it.last().isHighSurrogate()) it.dropLast(1) else it } + "…"
            text.length == 1 -> text + ZERO_WIDTH_SPACE
            else -> text
        }

    private suspend fun post(
        accessToken: String,
        path: String,
        body: JSONObject,
        read: (Response) -> HeadlessResult,
    ): HeadlessResult =
        // OkHttp blocks while it waits for the network.
        withContext(io) {
            val request =
                try {
                    Request
                        .Builder()
                        .url(baseUrl + path)
                        .header("Authorization", "Bearer $accessToken")
                        .post(body.toString().toRequestBody(JSON))
                        .build()
                } catch (_: IllegalArgumentException) {
                    // A token with characters a header can't carry was never a good one.
                    return@withContext HeadlessResult.Unauthorized
                }
            try {
                http.newCall(request).execute().use { response ->
                    if (response.code == UNAUTHORIZED) HeadlessResult.Unauthorized else read(response)
                }
            } catch (_: IOException) {
                HeadlessResult.Failed
            } catch (e: CancellationException) {
                throw e
            } catch (_: RuntimeException) {
                // Discord doesn't document this endpoint, so an answer this can't read changes nothing.
                HeadlessResult.Failed
            }
        }

    /** The answer as JSON, or null when it's empty, too big or not JSON. */
    private fun Response.json(): JSONObject? {
        val source = body.source()
        if (source.request(MAX_BODY_BYTES + 1)) return null
        return try {
            JSONObject(source.buffer.readUtf8())
        } catch (_: JSONException) {
            null
        }
    }

    internal companion object {
        private const val API_URL = "https://discord.com/api/v10/"
        private const val UNAUTHORIZED = 401
        private const val WATCHING = 3
        private const val MAX_BUTTONS = 2

        // The member list shows the details line, by Discord's status display types.
        private const val DISPLAY_DETAILS = 2
        private const val MAX_TEXT = 128
        private const val ZERO_WIDTH_SPACE = '\u200B'
        private const val DEFAULT_RETRY_AFTER = 4_000L
        private const val MAX_BODY_BYTES = 64L * 1024
        private val JSON = "application/json".toMediaType()

        /** Its own client, so the sources' cookies never reach Discord. A redirect isn't followed, so a token stays here. */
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
