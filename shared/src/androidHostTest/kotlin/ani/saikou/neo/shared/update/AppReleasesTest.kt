package ani.saikou.neo.shared.update

import com.apollographql.apollo.api.http.HttpRequest
import com.apollographql.apollo.api.http.HttpResponse
import com.apollographql.apollo.network.http.HttpEngine
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import okio.Buffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppReleasesTest {
    @Test
    fun readsEachReleaseWithItsApk() =
        runTest {
            val releases = AppReleases(JsonEngine(LIST), URL, StandardTestDispatcher(testScheduler)).list()

            assertEquals(listOf("v0.2.0-beta", "v0.1.1-alpha", "v1.0.0"), releases?.map { it.tag })
            val alpha = releases!![1]
            assertEquals(ReleaseChannel.ALPHA, alpha.channel)
            assertEquals(ReleaseVersion(0, 1, 1), alpha.version)
            assertEquals("https://github.com/o/r/releases/download/v0.1.1-alpha/saikou-neo-alpha-0.1.1.apk", alpha.apkUrl)
            assertEquals(10_836_061L, alpha.apkSize)
            assertEquals("379b44", alpha.sha256)
            assertEquals("Fixes", alpha.notes)
        }

    @Test
    fun skipsReleasesWithoutAnApkOrWithAnOddTag() =
        runTest {
            val releases = AppReleases(JsonEngine(LIST), URL, StandardTestDispatcher(testScheduler)).list()

            assertEquals(false, releases!!.any { it.tag == "v0.3.0-rc" || it.tag == "v0.0.9-alpha" })
        }

    @Test
    fun givesNothingWhenGitHubRefuses() =
        runTest {
            assertNull(AppReleases(JsonEngine(LIST, status = 403), URL, StandardTestDispatcher(testScheduler)).list())
        }

    @Test
    fun anAlphaIsOfferedTheNewestPreview() {
        val withoutNewestAlpha = RELEASES.filter { it.tag != "v0.4.0-alpha" }

        assertEquals("v0.4.0-alpha", newestUpdate(RELEASES, ReleaseVersion(0, 1, 1), ReleaseChannel.ALPHA)?.tag)
        assertEquals("v0.3.0-beta", newestUpdate(withoutNewestAlpha, ReleaseVersion(0, 1, 1), ReleaseChannel.ALPHA)?.tag)
    }

    @Test
    fun aBetaIsOnlyOfferedBetas() {
        assertEquals("v0.3.0-beta", newestUpdate(RELEASES, ReleaseVersion(0, 1, 1), ReleaseChannel.BETA)?.tag)
    }

    @Test
    fun aBetaNeverGetsAnAlphaEvenWhenItsNewer() {
        val update = newestUpdate(RELEASES, ReleaseVersion(0, 3, 0), ReleaseChannel.BETA)

        assertNull(update)
    }

    @Test
    fun stableOnlySeesStable() {
        assertEquals("v1.0.0", newestUpdate(RELEASES, ReleaseVersion(0, 0, 0), ReleaseChannel.STABLE)?.tag)
        assertNull(newestUpdate(RELEASES, ReleaseVersion(1, 0, 0), ReleaseChannel.STABLE))
    }

    @Test
    fun nothingWhenTheInstalledBuildIsNewest() {
        assertNull(newestUpdate(RELEASES, ReleaseVersion(0, 4, 0), ReleaseChannel.ALPHA))
    }

    @Test
    fun otherVersionsListTheNewestOfEachPreviewTrackAndStable() {
        val offered = newestUpdate(RELEASES, ReleaseVersion(0, 1, 1), ReleaseChannel.ALPHA)

        val others = otherVersions(RELEASES, ReleaseVersion(0, 1, 1), offered, stableInstalled = null)

        assertEquals(listOf("v0.3.0-beta", "v1.0.0"), others.map { it.tag })
    }

    @Test
    fun otherVersionsShowAnAlphaToABetaOnlyTv() {
        val offered = newestUpdate(RELEASES, ReleaseVersion(0, 1, 1), ReleaseChannel.BETA)

        val others = otherVersions(RELEASES, ReleaseVersion(0, 1, 1), offered, stableInstalled = null)

        assertEquals(listOf("v0.4.0-alpha", "v1.0.0"), others.map { it.tag })
    }

    @Test
    fun otherVersionsNeverListAnOlderBuild() {
        val others = otherVersions(RELEASES, ReleaseVersion(0, 3, 0), offered = null, stableInstalled = ReleaseVersion(1, 0, 0))

        assertEquals(listOf("v0.4.0-alpha"), others.map { it.tag })
    }

    @Test
    fun aNewerStableIsListedOverAnOlderStableApp() {
        val others = otherVersions(RELEASES, ReleaseVersion(0, 4, 0), offered = null, stableInstalled = ReleaseVersion(0, 0, 9))

        assertEquals(listOf("v1.0.0"), others.map { it.tag })
    }

    @Test
    fun onlyAlphaAndBetaArePreviews() {
        assertTrue(ReleaseChannel.ALPHA.isPreview)
        assertTrue(ReleaseChannel.BETA.isPreview)
        assertFalse(ReleaseChannel.STABLE.isPreview)
    }

    @Test
    fun versionsCompareByNumberNotText() {
        assertEquals(true, ReleaseVersion(0, 10, 0) > ReleaseVersion(0, 9, 3))
        assertEquals(ReleaseVersion(1, 2, 3), ReleaseVersion.parse("1.2.3"))
        assertNull(ReleaseVersion.parse("1.2"))
    }

    @Test
    fun notesLoseTheirMarkdownAndBuildLine() {
        val notes =
            "### Features\n* [9e11f4a](https://github.com/o/r/commit/9e11f4a): Skip openings (#76)\n" +
                "  Press Skip when it shows. See [the guide](https://x).\n\n\n" +
                "Built from commit 9e11f4a (version code 2).\n"

        assertEquals("Features\n• Skip openings (#76)\n  Press Skip when it shows. See the guide.", plainNotes(notes))
    }

    @Test
    fun channelsComeFromTheFlavor() {
        assertEquals(ReleaseChannel.ALPHA, ReleaseChannel.fromFlavor("alpha"))
        assertEquals(ReleaseChannel.STABLE, ReleaseChannel.fromFlavor("stable"))
        assertNull(ReleaseChannel.fromFlavor("unknown"))
    }

    private companion object {
        const val URL = "https://api.github.com/repos/o/r/releases?per_page=50"

        val RELEASES =
            listOf(
                release("v0.4.0-alpha", ReleaseChannel.ALPHA, ReleaseVersion(0, 4, 0)),
                release("v0.3.0-beta", ReleaseChannel.BETA, ReleaseVersion(0, 3, 0)),
                release("v0.2.0-alpha", ReleaseChannel.ALPHA, ReleaseVersion(0, 2, 0)),
                release("v1.0.0", ReleaseChannel.STABLE, ReleaseVersion(1, 0, 0)),
            )

        fun release(
            tag: String,
            channel: ReleaseChannel,
            version: ReleaseVersion,
        ) = AppRelease(tag, channel, version, "https://x/$tag.apk", 1, null, "", "")

        val LIST =
            """
            [
              {"tag_name": "v0.3.0-rc", "draft": false, "body": "",
               "assets": [{"name": "a.apk", "size": 1, "digest": null, "browser_download_url": "https://x/a.apk"}]},
              {"tag_name": "v0.2.0-beta", "draft": false, "body": null, "published_at": "2026-12-05T10:00:00Z",
               "assets": [{"name": "saikou-neo-beta-0.2.0.apk", "size": 5, "digest": "sha256:abc", "browser_download_url": "https://x/b.apk"}]},
              {"tag_name": "v0.1.1-alpha", "draft": false, "body": "Fixes", "published_at": "2026-12-01T19:46:18Z",
               "author": {"login": "o"},
               "assets": [
                 {"name": "notes.txt", "size": 3, "browser_download_url": "https://x/notes.txt"},
                 {"name": "saikou-neo-alpha-0.1.1.apk", "size": 10836061, "digest": "sha256:379b44",
                  "browser_download_url": "https://github.com/o/r/releases/download/v0.1.1-alpha/saikou-neo-alpha-0.1.1.apk"}
               ]},
              {"tag_name": "v0.0.9-alpha", "draft": false, "body": "", "assets": []},
              {"tag_name": "v1.0.0", "draft": false, "body": "", "published_at": "2026-12-09T00:00:00Z",
               "assets": [{"name": "saikou-neo-1.0.0.apk", "size": 7, "browser_download_url": "https://x/s.apk"}]}
            ]
            """.trimIndent()
    }
}

/** Answers every request with [body] and [status]. */
internal class JsonEngine(
    private val body: String,
    private val status: Int = 200,
) : HttpEngine {
    val urls = mutableListOf<String>()

    override suspend fun execute(request: HttpRequest): HttpResponse {
        urls += request.url
        return HttpResponse.Builder(status).body(Buffer().writeUtf8(body)).build()
    }

    override fun close() {}
}
