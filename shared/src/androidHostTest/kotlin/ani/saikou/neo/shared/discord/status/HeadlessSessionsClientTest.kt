package ani.saikou.neo.shared.discord.status

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

@RunWith(RobolectricTestRunner::class)
class HeadlessSessionsClientTest {
    private val server = MockWebServer()

    @BeforeTest
    fun start() = server.start()

    @AfterTest
    fun stop() = server.close()

    private fun client() =
        HeadlessSessionsClient("1234", HeadlessSessionsClient.defaultClient, Dispatchers.Unconfined, server.url("/api/v10/").toString())

    private fun answer(
        status: Int,
        body: String = "",
    ) = server.enqueue(
        MockResponse
            .Builder()
            .code(status)
            .body(body)
            .build(),
    )

    private fun RecordedRequest.json(): JSONObject = JSONObject(body!!.utf8())

    private fun JSONObject.activity(): JSONObject = getJSONArray("activities").getJSONObject(0)

    private val episode =
        DiscordActivity(
            name = "Saikou Neo",
            details = "A show",
            state = "Episode 3",
            largeImage = "https://example.com/cover.jpg",
            startMillis = 1_000,
            buttons =
                listOf(
                    DiscordButton("One", "https://example.com/1"),
                    DiscordButton("Two", "https://example.com/2"),
                    DiscordButton("Three", "https://example.com/3"),
                ),
        )

    @Test
    fun showPostsTheActivityAndReadsTheSession() =
        runTest {
            answer(200, """{"token":"session-1","activities":[]}""")

            val result = client().show("access", episode, session = null)

            val asked = server.takeRequest()
            assertEquals(HeadlessResult.Done("session-1"), result)
            assertEquals("POST", asked.method)
            assertEquals("/api/v10/users/@me/headless-sessions", asked.url.encodedPath)
            assertEquals("Bearer access", asked.headers["Authorization"])
            val sent = asked.json()
            val activity = sent.activity()
            assertEquals(1, sent.getJSONArray("activities").length())
            assertEquals("1234", activity.getString("application_id"))
            assertEquals("Saikou Neo", activity.getString("name"))
            assertEquals(3, activity.getInt("type"))
            assertEquals("A show", activity.getString("details"))
            assertEquals("Episode 3", activity.getString("state"))
            assertEquals(1_000L, activity.getJSONObject("timestamps").getLong("start"))
            assertEquals("https://example.com/cover.jpg", activity.getJSONObject("assets").getString("large_image"))
            val buttons: JSONArray = activity.getJSONArray("buttons")
            assertEquals(listOf("One", "Two"), (0 until buttons.length()).map { buttons.getJSONObject(it).getString("label") })
            assertFalse(sent.has("token"))
        }

    @Test
    fun aResendCarriesTheSession() =
        runTest {
            answer(200, """{"token":"session-1"}""")

            client().show("access", DiscordActivity("Saikou Neo"), session = "session-1")

            val sent = server.takeRequest().json()
            assertEquals("session-1", sent.getString("token"))
            assertFalse(sent.activity().has("details"))
        }

    private suspend fun sent(activity: DiscordActivity): JSONObject {
        answer(200, """{"token":"session-1"}""")
        client().show("access", activity, session = null)
        return server.takeRequest().json().activity()
    }

    @Test
    fun theMemberListLineAndLinksGoOutWhenSet() =
        runTest {
            val url = "https://anilist.co/anime/1"

            val activity = sent(episode.copy(detailsInMemberList = true, detailsUrl = url, largeUrl = url))

            // 2 is Details in Discord's status display types.
            assertEquals(2, activity.getInt("status_display_type"))
            assertEquals(url, activity.getString("details_url"))
            assertEquals(url, activity.getJSONObject("assets").getString("large_url"))
        }

    @Test
    fun theMemberListLineAndLinksAreLeftOutWhenNotSet() =
        runTest {
            val activity = sent(episode)

            assertFalse(activity.has("status_display_type"))
            assertFalse(activity.has("details_url"))
            assertFalse(activity.getJSONObject("assets").has("large_url"))
        }

    @Test
    fun textLongerThanDiscordTakesIsCutShort() =
        runTest {
            val long = "a".repeat(200)

            val activity = sent(DiscordActivity(long, details = long, state = long, largeText = long, smallText = long))

            val cut = "a".repeat(127) + "…"
            val assets = activity.getJSONObject("assets")
            val texts =
                listOf("name", "details", "state").map(activity::getString) + listOf("large_text", "small_text").map(assets::getString)
            assertEquals(List(5) { cut }, texts)
        }

    @Test
    fun aCutNeverSplitsAnEmoji() =
        runTest {
            val activity = sent(DiscordActivity("App", details = "a".repeat(126) + "😀😀"))

            assertEquals("a".repeat(126) + "…", activity.getString("details"))
        }

    @Test
    fun aOneLetterTitleIsPaddedToTheTwoCharactersDiscordNeeds() =
        runTest {
            assertEquals("K\u200B", sent(DiscordActivity("App", details = "K")).getString("details"))
        }

    @Test
    fun aLaterAnswerReadsRetryAfter() =
        runTest {
            answer(202, """{"retry_after":2500}""")

            assertEquals(HeadlessResult.Later(2_500), client().show("access", episode, null))
        }

    @Test
    fun aLaterAnswerWithoutRetryAfterWaitsFourSeconds() =
        runTest {
            answer(202)

            assertEquals(HeadlessResult.Later(4_000), client().show("access", episode, null))
        }

    @Test
    fun aRefusedTokenIsUnauthorized() =
        runTest {
            answer(401, """{"message":"401: Unauthorized"}""")

            assertEquals(HeadlessResult.Unauthorized, client().show("access", episode, null))
        }

    @Test
    fun anErrorPageFails() =
        runTest {
            answer(200, "<html>")
            answer(500)

            assertEquals(HeadlessResult.Failed, client().show("access", episode, null))
            assertEquals(HeadlessResult.Failed, client().show("access", episode, null))
        }

    @Test
    fun noConnectionFails() =
        runTest {
            server.close()

            assertEquals(HeadlessResult.Failed, client().show("access", episode, null))
        }

    @Test
    fun deletePostsTheSession() =
        runTest {
            answer(204)

            val result = client().delete("access", "session-1")

            val asked = server.takeRequest()
            assertEquals(HeadlessResult.Done(), result)
            assertEquals("POST", asked.method)
            assertEquals("/api/v10/users/@me/headless-sessions/delete", asked.url.encodedPath)
            assertEquals("Bearer access", asked.headers["Authorization"])
            assertEquals("session-1", asked.json().getString("token"))
            assertEquals(1, asked.json().length())
        }

    @Test
    fun deleteOfARefusedTokenIsUnauthorized() =
        runTest {
            answer(401)

            assertEquals(HeadlessResult.Unauthorized, client().delete("access", "session-1"))
        }

    @Test
    fun aMissingSessionFails() =
        runTest {
            answer(200, """{"token":null}""")

            assertEquals(HeadlessResult.Failed, client().show("access", episode, null))
        }
}
