package ani.saikou.neo.shared.account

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

/** The outcome of a MyAnimeList sign-in call. */
public sealed interface MalResult<out T> {
    public data class Success<T>(
        val value: T,
    ) : MalResult<T>

    public data class Failure(
        val error: MalError,
    ) : MalResult<Nothing>
}

/** Why a MyAnimeList sign-in call failed. */
public sealed interface MalError {
    /** MyAnimeList refused the code or refresh token for good. A refused refresh token means the account is gone. */
    public data object InvalidGrant : MalError

    /** MyAnimeList refused the access token, so it needs refreshing or the person needs to sign in again. */
    public data object SignedOut : MalError

    /** MyAnimeList answered with another error status. */
    public data class Http(
        val statusCode: Int,
    ) : MalError

    /** MyAnimeList couldn't be reached. */
    public data class Network(
        val message: String?,
    ) : MalError

    /** MyAnimeList answered, but not with what we asked for. */
    public data class Unexpected(
        val message: String?,
    ) : MalError
}

/**
 * Calls MyAnimeList to sign in and to read who signed in. These calls, with the list calls, are the only ones that send
 * the MyAnimeList tokens, and they go only to myanimelist.net. Nothing follows a redirect, and no body, header or token is logged.
 */
public class MalAccountClient internal constructor(
    client: OkHttpClient,
    private val tokenUrl: String = TOKEN_URL,
    private val apiUrl: String = API_URL,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    public constructor() : this(OkHttpClient())

    private val http: OkHttpClient =
        client
            .newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .callTimeout(CALL_SECONDS, TimeUnit.SECONDS)
            .addInterceptor(NetworkLogInterceptor())
            .build()

    /** Swaps the [code] from the browser for tokens. [now] is when the answer came, in seconds since 1970. */
    public suspend fun exchange(
        clientId: String,
        code: String,
        verifier: String,
        redirectUri: String,
        now: Long,
    ): MalResult<MalToken> = tokens(MalSignIn.exchangeForm(clientId, code, verifier, redirectUri), now)

    /** Trades [token]'s refresh token for new tokens. Keep the new refresh token: the old one is revoked. */
    public suspend fun refresh(
        clientId: String,
        token: MalToken,
        now: Long,
    ): MalResult<MalToken> = tokens(MalSignIn.refreshForm(clientId, token.refreshToken), now)

    /** Who [token] belongs to. A token MyAnimeList refuses gives [MalError.SignedOut]. */
    public suspend fun profile(token: MalToken): MalResult<MalProfile> =
        call(
            Request
                .Builder()
                .url("$apiUrl/users/@me")
                .header("Authorization", "Bearer ${token.accessToken}")
                .build(),
            "profile",
        ) { code, body ->
            when {
                code == 401 -> MalResult.Failure(MalError.SignedOut)
                code !in 200..299 -> MalResult.Failure(MalError.Http(code))
                else -> parseProfile(body)
            }
        }

    private suspend fun tokens(
        fields: List<Pair<String, String>>,
        now: Long,
    ): MalResult<MalToken> {
        val form = FormBody.Builder().apply { fields.forEach { (name, value) -> add(name, value) } }.build()
        return call(
            Request
                .Builder()
                .url(tokenUrl)
                .post(form)
                .build(),
            "token",
        ) { code, body ->
            when {
                code in 200..299 -> parseTokens(body, now)

                code == 400 && errorOf(body) == "invalid_grant" -> MalResult.Failure(MalError.InvalidGrant)

                // How myanimelist.net refuses a refresh token for good, such as a revoked one. A 401 for our client ID
                // says invalid_client instead, and leaves the account alone.
                code == 401 && errorOf(body) == "invalid_request" -> MalResult.Failure(MalError.InvalidGrant)

                else -> MalResult.Failure(MalError.Http(code))
            }
        }
    }

    private suspend fun <T> call(
        request: Request,
        what: String,
        read: (Int, String) -> MalResult<T>,
    ): MalResult<T> =
        withContext(io) {
            try {
                http.newCall(request).execute().use { response -> read(response.code, response.bodyText()) }
            } catch (e: IOException) {
                AppLog.w(TAG, "$what failed: ${e.javaClass.simpleName}")
                MalResult.Failure(MalError.Network(e.javaClass.simpleName))
            }
        }

    private fun parseTokens(
        body: String,
        now: Long,
    ): MalResult<MalToken> =
        try {
            val json = JSONObject(body)
            val access = json.optString("access_token")
            val refresh = json.optString("refresh_token")
            val lifetime = json.optLong("expires_in", 0)
            when {
                !json.optString("token_type").equals("Bearer", ignoreCase = true) -> unexpected("token type")
                access.isUsable() && refresh.isUsable() && lifetime > 0 -> MalResult.Success(MalToken(access, refresh, now + lifetime))
                else -> unexpected("tokens")
            }
        } catch (e: JSONException) {
            unexpected("tokens: ${e.javaClass.simpleName}")
        }

    private fun parseProfile(body: String): MalResult<MalProfile> =
        try {
            val json = JSONObject(body)
            val id = json.optLong("id", 0)
            val name = json.optString("name")
            if (id > 0 && name.isNotEmpty()) MalResult.Success(MalProfile(id, name)) else unexpected("profile")
        } catch (e: JSONException) {
            unexpected("profile: ${e.javaClass.simpleName}")
        }

    private fun errorOf(body: String): String? = runCatching { JSONObject(body).optString("error").ifEmpty { null } }.getOrNull()

    // Only a note of what was wrong goes in the result, never any of the body, which can hold a token.
    private fun unexpected(what: String): MalResult.Failure {
        AppLog.w(TAG, "Unexpected answer: $what")
        return MalResult.Failure(MalError.Unexpected(what))
    }

    private fun String.isUsable() = isNotEmpty() && none { it.isWhitespace() || it.code < 32 }

    private fun Response.bodyText(): String = peekBody(MAX_BODY_BYTES).string()

    internal companion object {
        const val TOKEN_URL = "https://myanimelist.net/v1/oauth2/token"
        const val API_URL = "https://api.myanimelist.net/v2"
        private const val CALL_SECONDS = 30L
        private const val MAX_BODY_BYTES = 64L * 1024
        private const val TAG = "MalAccount"
    }
}
