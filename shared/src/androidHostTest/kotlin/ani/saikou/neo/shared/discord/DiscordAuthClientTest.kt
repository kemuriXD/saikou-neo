package ani.saikou.neo.shared.discord

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers.Companion.headersOf
import okhttp3.OkHttpClient
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.URLDecoder
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
class DiscordAuthClientTest {
    private val server = MockWebServer()
    private lateinit var client: DiscordAuthClient
    private val grant = DiscordGrant("the-access", "the-refresh", 2_000_000_000, setOf("identify"))
    private val redirect = "ani.saikou.neo://oauth/discord"
    private val allScopes = "identify openid sdk.social_layer_presence"

    @BeforeTest
    fun start() {
        server.start()
        client = DiscordAuthClient(OkHttpClient(), apiUrl = server.url("/api/v10").toString())
    }

    @AfterTest
    fun stop() = server.close()

    private fun tokens(
        access: String = "new-access",
        refresh: String? = "new-refresh",
        expiresIn: Long = 604_800,
        type: String = "Bearer",
        scope: String = allScopes,
    ) = buildString {
        append("""{"token_type":"$type","expires_in":$expiresIn,"access_token":"$access","scope":"$scope","id_token":"x.y.z"""")
        if (refresh != null) append(""","refresh_token":"$refresh"""")
        append("}")
    }

    private fun json(
        code: Int,
        body: String,
    ) = MockResponse(code = code, headers = headersOf("Content-Type", "application/json"), body = body)

    private fun form(body: String) =
        body.split('&').associate {
            URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8")
        }

    @Test
    fun exchangeSendsTheFormWithNoSecretAndReadsTheGrant() =
        runTest {
            server.enqueue(json(200, tokens()))

            val result = client.exchange("cid", "the-code", "the-verifier", redirect, now = 1_000)

            val saved = assertIs<DiscordAuthResult.Success<DiscordGrant>>(result).value
            assertEquals("new-access", saved.accessToken)
            assertEquals("new-refresh", saved.refreshToken)
            assertEquals(1_000 + 604_800L, saved.expiresAtEpochSeconds)
            assertEquals(setOf("identify", "openid", "sdk.social_layer_presence"), saved.scopes)
            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/api/v10/oauth2/token", request.url.encodedPath)
            assertNull(request.headers["Authorization"])
            assertEquals(
                mapOf(
                    "client_id" to "cid",
                    "grant_type" to "authorization_code",
                    "code" to "the-code",
                    "code_verifier" to "the-verifier",
                    "redirect_uri" to redirect,
                ),
                form(request.body!!.utf8()),
            )
        }

    @Test
    fun aHugeLifetimeDoesNotOverflow() =
        runTest {
            server.enqueue(json(200, tokens(expiresIn = Long.MAX_VALUE)))

            val saved = assertIs<DiscordAuthResult.Success<DiscordGrant>>(client.exchange("cid", "c", "v", redirect, now = 1_000)).value

            assertEquals(1_000 + 31_536_000L, saved.expiresAtEpochSeconds)
        }

    @Test
    fun aGrantWithoutThePresenceScopeIsRefused() =
        runTest {
            server.enqueue(json(200, tokens(scope = "identify openid")))

            val result = client.exchange("cid", "c", "v", redirect, now = 1)

            assertIs<DiscordAuthError.Unexpected>(assertIs<DiscordAuthResult.Failure>(result).error)
        }

    @Test
    fun aGrantWithoutARefreshTokenIsRefused() =
        runTest {
            server.enqueue(json(200, tokens(refresh = null)))

            val result = client.exchange("cid", "c", "v", redirect, now = 1)

            assertIs<DiscordAuthError.Unexpected>(assertIs<DiscordAuthResult.Failure>(result).error)
        }

    @Test
    fun oddTokenRepliesAreRefused() =
        runTest {
            listOf(
                tokens(type = "MAC"),
                tokens(expiresIn = 0),
                tokens(access = ""),
                tokens(access = "a b"),
                "not json",
                "[]",
            ).forEach { body ->
                server.enqueue(json(200, body))
                val result = client.exchange("cid", "c", "v", redirect, now = 1)
                assertIs<DiscordAuthError.Unexpected>(assertIs<DiscordAuthResult.Failure>(result).error, body)
            }
        }

    @Test
    fun aRefusedCodeIsAnInvalidGrant() =
        runTest {
            server.enqueue(json(400, """{"error":"invalid_grant","error_description":"Invalid \"code\" in request."}"""))

            val result = client.exchange("cid", "c", "v", redirect, now = 1)

            assertEquals(DiscordAuthError.InvalidGrant, assertIs<DiscordAuthResult.Failure>(result).error)
        }

    @Test
    fun aRefusedClientIsAnHttpErrorAndNotASignOut() =
        runTest {
            server.enqueue(json(401, """{"error":"invalid_client"}"""))

            val result = client.exchange("cid", "c", "v", redirect, now = 1)

            assertEquals(DiscordAuthError.Http(401), assertIs<DiscordAuthResult.Failure>(result).error)
        }

    @Test
    fun aRateLimitSaysHowLongToWait() =
        runTest {
            server.enqueue(
                MockResponse(
                    code = 429,
                    headers = headersOf("Content-Type", "application/json", "Retry-After", "3"),
                    body = """{"message":"You are being rate limited.","retry_after":2.5,"global":false}""",
                ),
            )

            val result = client.refresh("cid", grant, now = 1)

            assertEquals(DiscordAuthError.RateLimited(3), assertIs<DiscordAuthResult.Failure>(result).error)
        }

    @Test
    fun aRateLimitWithoutAHeaderReadsTheBody() =
        runTest {
            server.enqueue(json(429, """{"message":"You are being rate limited.","retry_after":2.5,"global":false}"""))

            val result = client.refresh("cid", grant, now = 1)

            assertEquals(DiscordAuthError.RateLimited(3), assertIs<DiscordAuthResult.Failure>(result).error)
        }

    @Test
    fun aServerErrorIsAnHttpError() =
        runTest {
            server.enqueue(MockResponse(code = 502, body = "<html>bad gateway</html>"))

            val result = client.refresh("cid", grant, now = 1)

            assertEquals(DiscordAuthError.Http(502), assertIs<DiscordAuthResult.Failure>(result).error)
        }

    @Test
    fun refreshSendsTheRefreshTokenAndKeepsTheNewOne() =
        runTest {
            server.enqueue(json(200, tokens(refresh = "rotated")))

            val result = client.refresh("cid", grant, now = 5)

            assertEquals("rotated", assertIs<DiscordAuthResult.Success<DiscordGrant>>(result).value.refreshToken)
            assertEquals(
                mapOf("client_id" to "cid", "grant_type" to "refresh_token", "refresh_token" to "the-refresh"),
                form(server.takeRequest().body!!.utf8()),
            )
        }

    @Test
    fun aRefusedRefreshTokenIsAnInvalidGrant() =
        runTest {
            server.enqueue(json(400, """{"error":"invalid_grant"}"""))

            val result = client.refresh("cid", grant, now = 5)

            assertEquals(DiscordAuthError.InvalidGrant, assertIs<DiscordAuthResult.Failure>(result).error)
        }

    @Test
    fun revokeSendsTheRefreshToken() =
        runTest {
            server.enqueue(json(200, "{}"))

            val result = client.revoke("cid", grant)

            assertIs<DiscordAuthResult.Success<Unit>>(result)
            val request = server.takeRequest()
            assertEquals("/api/v10/oauth2/token/revoke", request.url.encodedPath)
            assertNull(request.headers["Authorization"])
            assertEquals(
                mapOf("client_id" to "cid", "token" to "the-refresh", "token_type_hint" to "refresh_token"),
                form(request.body!!.utf8()),
            )
        }

    @Test
    fun aFailedRevokeSaysWhy() =
        runTest {
            server.enqueue(json(401, """{"error":"invalid_client"}"""))

            val result = client.revoke("cid", grant)

            assertEquals(DiscordAuthError.Http(401), assertIs<DiscordAuthResult.Failure>(result).error)
        }

    @Test
    fun profileReadsTheNamesAndAvatar() =
        runTest {
            server.enqueue(
                json(
                    200,
                    """{"id":"80351110224678912","username":"nelly","global_name":"Nelly","avatar":"8342729096ea3675442027381ff50dfe",""" +
                        """"discriminator":"0","public_flags":0}""",
                ),
            )

            val result = client.profile(grant)

            val profile = assertIs<DiscordAuthResult.Success<DiscordProfile>>(result).value
            assertEquals("80351110224678912", profile.id)
            assertEquals("nelly", profile.username)
            assertEquals("Nelly", profile.displayName)
            assertEquals(
                "https://cdn.discordapp.com/avatars/80351110224678912/8342729096ea3675442027381ff50dfe.png?size=256",
                profile.avatarUrl,
            )
            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/v10/users/@me", request.url.encodedPath)
            assertEquals("Bearer the-access", request.headers["Authorization"])
        }

    @Test
    fun anAnimatedAvatarIsAGif() =
        runTest {
            server.enqueue(
                json(
                    200,
                    """{"id":"80351110224678912","username":"nelly","global_name":null,"avatar":"a_1269e74af4df7417b13759eae50c83dc"}""",
                ),
            )

            val profile = assertIs<DiscordAuthResult.Success<DiscordProfile>>(client.profile(grant)).value

            assertEquals("nelly", profile.displayName)
            assertEquals(
                "https://cdn.discordapp.com/avatars/80351110224678912/a_1269e74af4df7417b13759eae50c83dc.gif?size=256",
                profile.avatarUrl,
            )
        }

    @Test
    fun withoutAnAvatarTheDefaultOneIsUsed() =
        runTest {
            server.enqueue(json(200, """{"id":"80351110224678912","username":"nelly","global_name":"","avatar":null}"""))

            val profile = assertIs<DiscordAuthResult.Success<DiscordProfile>>(client.profile(grant)).value

            assertEquals("nelly", profile.displayName)
            // (80351110224678912 >> 22) % 6
            assertEquals("https://cdn.discordapp.com/embed/avatars/${(80351110224678912L shr 22) % 6}.png", profile.avatarUrl)
        }

    @Test
    fun anAvatarHashThatCouldChangeTheLinkIsNotUsed() =
        runTest {
            server.enqueue(json(200, """{"id":"80351110224678912","username":"nelly","avatar":"../../evil?x="}"""))

            val profile = assertIs<DiscordAuthResult.Success<DiscordProfile>>(client.profile(grant)).value

            assertEquals("https://cdn.discordapp.com/embed/avatars/${(80351110224678912L shr 22) % 6}.png", profile.avatarUrl)
        }

    @Test
    fun aProfileWithoutAnIdOrNameIsRefused() =
        runTest {
            listOf(
                """{"username":"nelly"}""",
                """{"id":"abc","username":"nelly"}""",
                """{"id":"80351110224678912","username":""}""",
                "nope",
            ).forEach { body ->
                server.enqueue(json(200, body))
                assertIs<DiscordAuthError.Unexpected>(assertIs<DiscordAuthResult.Failure>(client.profile(grant)).error, body)
            }
        }

    @Test
    fun aRefusedAccessTokenIsSignedOut() =
        runTest {
            server.enqueue(json(401, """{"message":"401: Unauthorized","code":0}"""))

            val result = client.profile(grant)

            assertEquals(DiscordAuthError.SignedOut, assertIs<DiscordAuthResult.Failure>(result).error)
        }

    @Test
    fun anUnreachableServerIsANetworkError() =
        runTest {
            server.close()

            val result = client.profile(grant)

            assertIs<DiscordAuthError.Network>(assertIs<DiscordAuthResult.Failure>(result).error)
        }

    @Test
    fun aRedirectIsNotFollowed() =
        runTest {
            server.enqueue(MockResponse(code = 302, headers = headersOf("Location", server.url("/elsewhere").toString())))

            val result = client.profile(grant)

            assertEquals(DiscordAuthError.Http(302), assertIs<DiscordAuthResult.Failure>(result).error)
            assertEquals(1, server.requestCount)
        }
}
