package ani.saikou.neo.shared.account

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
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
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class MalAccountClientTest {
    private val server = MockWebServer()
    private lateinit var client: MalAccountClient
    private val token = MalToken("the-access", "the-refresh", 2_000_000_000)

    @BeforeTest
    fun start() {
        server.start()
        client =
            MalAccountClient(OkHttpClient(), tokenUrl = server.url("/v1/oauth2/token").toString(), apiUrl = server.url("/v2").toString())
    }

    @AfterTest
    fun stop() = server.close()

    private fun tokens(
        access: String = "new-access",
        refresh: String = "new-refresh",
        expiresIn: Long = 2_678_400,
        type: String = "Bearer",
    ) = """{"token_type":"$type","expires_in":$expiresIn,"access_token":"$access","refresh_token":"$refresh"}"""

    private fun form(body: String) =
        body.split('&').associate {
            URLDecoder.decode(it.substringBefore('='), "UTF-8") to
                URLDecoder.decode(it.substringAfter('='), "UTF-8")
        }

    @Test
    fun exchangeSendsTheFormWithNoSecretAndReadsTheTokens() =
        runTest {
            server.enqueue(MockResponse(body = tokens()))

            val result = client.exchange("cid", "the-code", "the-verifier", "app://oauth/mal", now = 1_000)

            val saved = assertIs<MalResult.Success<MalToken>>(result).value
            assertEquals("new-access", saved.accessToken)
            assertEquals("new-refresh", saved.refreshToken)
            assertEquals(1_000 + 2_678_400L, saved.expiresAtEpochSeconds)
            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertNull(request.headers["Authorization"])
            assertEquals(
                mapOf(
                    "client_id" to "cid",
                    "grant_type" to "authorization_code",
                    "code" to "the-code",
                    "code_verifier" to "the-verifier",
                    "redirect_uri" to "app://oauth/mal",
                ),
                form(request.body!!.utf8()),
            )
        }

    @Test
    fun refreshKeepsTheNewRefreshToken() =
        runTest {
            server.enqueue(MockResponse(body = tokens(refresh = "rotated")))

            val result = client.refresh("cid", token, now = 5)

            assertEquals("rotated", assertIs<MalResult.Success<MalToken>>(result).value.refreshToken)
            assertEquals(
                mapOf("client_id" to "cid", "grant_type" to "refresh_token", "refresh_token" to "the-refresh"),
                form(server.takeRequest().body!!.utf8()),
            )
        }

    @Test
    fun aRefusedRefreshTokenIsInvalidGrant() =
        runTest {
            server.enqueue(MockResponse(code = 400, body = """{"error":"invalid_grant","message":"Invalid refresh token"}"""))

            assertEquals(MalResult.Failure(MalError.InvalidGrant), client.refresh("cid", token, now = 5))
        }

    @Test
    fun aRefreshTokenMyAnimeListWontTakeIsInvalidGrant() =
        runTest {
            // What myanimelist.net answers for a refresh token it can't use, such as a revoked or made-up one.
            server.enqueue(
                MockResponse(
                    code = 401,
                    body =
                        """{"error":"invalid_request","message":"The refresh token is invalid.",""" +
                            """"hint":"Cannot decrypt the refresh token"}""",
                ),
            )

            assertEquals(MalResult.Failure(MalError.InvalidGrant), client.refresh("cid", token, now = 5))
        }

    @Test
    fun aClientIdMyAnimeListDoesntKnowIsAnHttpError() =
        runTest {
            // Our setup is wrong, not the account: it mustn't be forgotten.
            server.enqueue(MockResponse(code = 401, body = """{"error":"invalid_client","message":"Client authentication failed"}"""))

            assertEquals(MalResult.Failure(MalError.Http(401)), client.refresh("cid", token, now = 5))
        }

    @Test
    fun otherBadRequestsAreHttpErrors() =
        runTest {
            server.enqueue(MockResponse(code = 400, body = """{"error":"invalid_request"}"""))
            server.enqueue(MockResponse(code = 503, body = "down"))

            assertEquals(MalResult.Failure(MalError.Http(400)), client.refresh("cid", token, now = 5))
            assertEquals(MalResult.Failure(MalError.Http(503)), client.refresh("cid", token, now = 5))
        }

    @Test
    fun tokensWeCantUseAreUnexpected() =
        runTest {
            server.enqueue(MockResponse(body = tokens(type = "mac")))
            server.enqueue(MockResponse(body = tokens(expiresIn = 0)))
            server.enqueue(MockResponse(body = tokens(access = "")))
            server.enqueue(MockResponse(body = "not json"))

            repeat(4) { assertIs<MalError.Unexpected>(assertIs<MalResult.Failure>(client.refresh("cid", token, now = 5)).error) }
        }

    @Test
    fun aRedirectIsNotFollowed() =
        runTest {
            server.enqueue(MockResponse(code = 307, headers = okhttp3.Headers.headersOf("Location", server.url("/elsewhere").toString())))

            assertEquals(MalResult.Failure(MalError.Http(307)), client.refresh("cid", token, now = 5))
            assertEquals(1, server.requestCount)
        }

    @Test
    fun profileReadsTheIdAndNameWithABearerToken() =
        runTest {
            server.enqueue(MockResponse(body = """{"id":4242,"name":"Kemuri","picture":"x","location":""}"""))

            val result = client.profile(token)

            assertEquals(MalResult.Success(MalProfile(4242, "Kemuri")), result)
            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/v2/users/@me", request.url.encodedPath)
            assertEquals("Bearer the-access", request.headers["Authorization"])
        }

    @Test
    fun aRefusedAccessTokenIsSignedOut() =
        runTest {
            server.enqueue(MockResponse(code = 401, body = """{"error":"invalid_token"}"""))

            assertEquals(MalResult.Failure(MalError.SignedOut), client.profile(token))
        }

    @Test
    fun aProfileWithoutAnIdIsUnexpected() =
        runTest {
            server.enqueue(MockResponse(body = """{"name":"Kemuri"}"""))

            assertIs<MalError.Unexpected>(assertIs<MalResult.Failure>(client.profile(token)).error)
        }

    @Test
    fun noConnectionIsANetworkError() =
        runTest {
            server.close()

            assertIs<MalError.Network>(assertIs<MalResult.Failure>(client.profile(token)).error)
        }

    @Test
    fun errorsNeverCarryTheTokens() =
        runTest {
            server.enqueue(MockResponse(code = 500, body = "the-access the-refresh"))

            val text = client.profile(token).toString()

            assertTrue("the-access" !in text && "the-refresh" !in text)
        }
}
