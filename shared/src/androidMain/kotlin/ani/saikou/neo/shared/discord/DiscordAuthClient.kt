package ani.saikou.neo.shared.discord

import ani.saikou.neo.shared.log.AppLog
import ani.saikou.neo.shared.log.NetworkLogInterceptor
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.ceil

/** The outcome of a Discord sign-in call. */
public sealed interface DiscordAuthResult<out T> {
    public data class Success<T>(
        val value: T,
    ) : DiscordAuthResult<T>

    public data class Failure(
        val error: DiscordAuthError,
    ) : DiscordAuthResult<Nothing>
}

/** Why a Discord sign-in call failed. */
public sealed interface DiscordAuthError {
    /** Discord refused the code or refresh token for good. A refused refresh token means the grant is gone. */
    public data object InvalidGrant : DiscordAuthError

    /** Discord refused the access token, so it needs refreshing or the person needs to sign in again. */
    public data object SignedOut : DiscordAuthError

    /** Discord asked us to wait [retryAfterSeconds] before trying again. */
    public data class RateLimited(
        val retryAfterSeconds: Long,
    ) : DiscordAuthError

    /** Discord answered with another error status. */
    public data class Http(
        val statusCode: Int,
    ) : DiscordAuthError

    /** Discord couldn't be reached. */
    public data class Network(
        val message: String?,
    ) : DiscordAuthError

    /** Discord answered, but not with what we asked for. */
    public data class Unexpected(
        val message: String?,
    ) : DiscordAuthError
}

/** Who a Discord grant belongs to. */
public data class DiscordProfile(
    val id: String,
    /** The unique `@` name. */
    val username: String,
    /** The name shown on the profile, or the username when there isn't one. */
    val displayName: String,
    /** Their avatar on Discord's CDN, or Discord's default one when they haven't set one. */
    val avatarUrl: String,
)

/**
 * Calls Discord to sign in, read who signed in, and refresh or revoke the grant. These calls send Discord tokens and go
 * only to discord.com. Nothing follows a redirect, and no body, header or token is logged. Adapted from Dartotsu's
 * Discord sign-in, with its owners' permission.
 */
public class DiscordAuthClient internal constructor(
    client: OkHttpClient,
    private val apiUrl: String = API_URL,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    public constructor(client: OkHttpClient) : this(client, API_URL)

    /** With its own client, for an app that holds no networking of its own. */
    public constructor() : this(OkHttpClient())

    private val http: OkHttpClient =
        client
            .newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            // A profile or token reply must never be served from a cache shared with other calls.
            .cache(null)
            .callTimeout(CALL_SECONDS, TimeUnit.SECONDS)
            .addInterceptor(NetworkLogInterceptor())
            .build()

    /** Swaps the [code] from the browser for a grant. [now] is when the answer came, in seconds since 1970. */
    public suspend fun exchange(
        clientId: String,
        code: String,
        verifier: String,
        redirectUri: String,
        now: Long,
    ): DiscordAuthResult<DiscordGrant> = tokens(DiscordSignIn.exchangeForm(clientId, code, verifier, redirectUri), now)

    /** Trades [grant]'s refresh token for a new grant. Keep the new refresh token: Discord replaces the old one. */
    public suspend fun refresh(
        clientId: String,
        grant: DiscordGrant,
        now: Long,
    ): DiscordAuthResult<DiscordGrant> = tokens(DiscordSignIn.refreshForm(clientId, grant.refreshToken), now)

    /** Ends [grant] with Discord, so the app leaves the person's Authorized Apps for this device. */
    public suspend fun revoke(
        clientId: String,
        grant: DiscordGrant,
    ): DiscordAuthResult<Unit> =
        call(post("$apiUrl/oauth2/token/revoke", DiscordSignIn.revokeForm(clientId, grant.refreshToken)), "revoke") { response, _ ->
            if (response.code in 200..299) DiscordAuthResult.Success(Unit) else DiscordAuthResult.Failure(errorFor(response, ""))
        }

    /** Who [grant] belongs to. A token Discord refuses gives [DiscordAuthError.SignedOut]. */
    public suspend fun profile(grant: DiscordGrant): DiscordAuthResult<DiscordProfile> =
        call(
            Request
                .Builder()
                .url("$apiUrl/users/@me")
                .header("Authorization", "Bearer ${grant.accessToken}")
                .build(),
            "profile",
        ) { response, body ->
            when (response.code) {
                401 -> DiscordAuthResult.Failure(DiscordAuthError.SignedOut)
                in 200..299 -> parseProfile(body)
                else -> DiscordAuthResult.Failure(errorFor(response, body))
            }
        }

    private suspend fun tokens(
        fields: List<Pair<String, String>>,
        now: Long,
    ): DiscordAuthResult<DiscordGrant> =
        call(post("$apiUrl/oauth2/token", fields), "token") { response, body ->
            when {
                response.code in 200..299 -> parseGrant(body, now)
                response.code == 400 && errorOf(body) == "invalid_grant" -> DiscordAuthResult.Failure(DiscordAuthError.InvalidGrant)
                else -> DiscordAuthResult.Failure(errorFor(response, body))
            }
        }

    private fun post(
        url: String,
        fields: List<Pair<String, String>>,
    ): Request {
        val form = FormBody.Builder().apply { fields.forEach { (name, value) -> add(name, value) } }.build()
        return Request
            .Builder()
            .url(url)
            .post(form)
            .build()
    }

    private suspend fun <T> call(
        request: Request,
        what: String,
        read: (Response, String) -> DiscordAuthResult<T>,
    ): DiscordAuthResult<T> =
        withContext(io) {
            try {
                http.newCall(request).execute().use { response -> read(response, response.peekBody(MAX_BODY_BYTES).string()) }
            } catch (e: IOException) {
                AppLog.w(TAG, "$what failed: ${e.javaClass.simpleName}")
                DiscordAuthResult.Failure(DiscordAuthError.Network(e.javaClass.simpleName))
            }
        }

    private fun errorFor(
        response: Response,
        body: String,
    ): DiscordAuthError =
        if (response.code == 429) {
            DiscordAuthError.RateLimited(retryAfter(response, body))
        } else {
            DiscordAuthError.Http(response.code)
        }

    /** Seconds to wait, from the Retry-After header or the body's `retry_after`, rounded up. */
    private fun retryAfter(
        response: Response,
        body: String,
    ): Long {
        val seconds =
            response.header("Retry-After")?.toDoubleOrNull()
                ?: runCatching { JSONObject(body).optDouble("retry_after") }.getOrNull()?.takeUnless { it.isNaN() }
                ?: DEFAULT_RETRY_SECONDS.toDouble()
        return ceil(seconds).toLong().coerceIn(1, MAX_RETRY_SECONDS)
    }

    private fun parseGrant(
        body: String,
        now: Long,
    ): DiscordAuthResult<DiscordGrant> =
        try {
            val json = JSONObject(body)
            val access = json.optString("access_token")
            val refresh = json.optString("refresh_token")
            val lifetime = json.optLong("expires_in", 0).coerceAtMost(MAX_LIFETIME_SECONDS)
            val scopes =
                json
                    .optString("scope")
                    .split(' ')
                    .filter { it.isNotEmpty() }
                    .toSet()
            when {
                !json.optString("token_type").equals("Bearer", ignoreCase = true) -> unexpected("token type")
                !access.isUsable() || !refresh.isUsable() || lifetime <= 0 -> unexpected("tokens")
                !scopes.containsAll(NEEDED_SCOPES) -> unexpected("scope")
                else -> DiscordAuthResult.Success(DiscordGrant(access, refresh, now + lifetime, scopes))
            }
        } catch (e: JSONException) {
            unexpected("tokens: ${e.javaClass.simpleName}")
        }

    private fun parseProfile(body: String): DiscordAuthResult<DiscordProfile> =
        try {
            val json = JSONObject(body)
            val id = json.optString("id")
            val username = json.optString("username")
            val globalName = json.optString("global_name").takeUnless { json.isNull("global_name") }.orEmpty()
            val avatar = json.optString("avatar").takeUnless { json.isNull("avatar") }.orEmpty()
            if (id.isEmpty() || !id.all { it in '0'..'9' } || id.length > MAX_ID_DIGITS || username.isEmpty()) {
                unexpected("profile")
            } else {
                DiscordAuthResult.Success(
                    DiscordProfile(
                        id = id,
                        username = username,
                        displayName = globalName.ifBlank { username },
                        avatarUrl = avatarUrl(id, avatar),
                    ),
                )
            }
        } catch (e: JSONException) {
            unexpected("profile: ${e.javaClass.simpleName}")
        }

    /** Discord's CDN link for [hash], or the default avatar Discord gives an account without one. */
    private fun avatarUrl(
        id: String,
        hash: String,
    ): String =
        if (hash.isNotEmpty() && hash.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' } &&
            hash.length <= MAX_HASH_LENGTH
        ) {
            val type = if (hash.startsWith("a_")) "gif" else "png"
            "$CDN_URL/avatars/$id/$hash.$type?size=$AVATAR_SIZE"
        } else {
            "$CDN_URL/embed/avatars/${((id.toULongOrNull() ?: 0u) shr SNOWFLAKE_TIME_SHIFT) % DEFAULT_AVATARS}.png"
        }

    private fun errorOf(body: String): String? = runCatching { JSONObject(body).optString("error").ifEmpty { null } }.getOrNull()

    // Only a note of what was wrong goes in the result, never any of the body, which can hold a token.
    private fun unexpected(what: String): DiscordAuthResult.Failure {
        AppLog.w(TAG, "Unexpected answer: $what")
        return DiscordAuthResult.Failure(DiscordAuthError.Unexpected(what))
    }

    private fun String.isUsable() = isNotEmpty() && none { it.isWhitespace() || it.code < 32 }

    internal companion object {
        const val API_URL = "https://discord.com/api/v10"
        private const val CDN_URL = "https://cdn.discordapp.com"
        private val NEEDED_SCOPES = setOf("identify", "sdk.social_layer_presence")
        private const val AVATAR_SIZE = 256
        private const val DEFAULT_AVATARS = 6u
        private const val SNOWFLAKE_TIME_SHIFT = 22
        private const val MAX_ID_DIGITS = 20
        private const val MAX_HASH_LENGTH = 64
        private const val DEFAULT_RETRY_SECONDS = 5
        private const val MAX_RETRY_SECONDS = 3600L

        // Discord's grants last a week, so a year is far past any real answer and can't overflow.
        private const val MAX_LIFETIME_SECONDS = 365L * 24 * 60 * 60
        private const val CALL_SECONDS = 30L
        private const val MAX_BODY_BYTES = 64L * 1024
        private const val TAG = "DiscordAuth"
    }
}
