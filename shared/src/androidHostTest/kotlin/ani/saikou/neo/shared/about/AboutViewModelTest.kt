package ani.saikou.neo.shared.about

import ani.saikou.neo.shared.update.AppReleases
import ani.saikou.neo.shared.update.ReleaseChannel
import com.apollographql.apollo.api.http.HttpRequest
import com.apollographql.apollo.api.http.HttpResponse
import com.apollographql.apollo.network.http.HttpEngine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okio.Buffer
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class AboutViewModelTest {
    private val main = UnconfinedTestDispatcher()
    private val gitHub = GitHub()

    init {
        Dispatchers.setMain(main)
    }

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private fun model(
        version: String = "0.9.0",
        flavor: String = "beta",
    ) = AboutViewModel(AboutBuild(version, flavor, "2026-12-24", "Amazon AFTKA", "11"), AppReleases(gitHub, "https://x", main))

    @Test
    fun itShowsTheBuildAndItsChannel() {
        val state = model(flavor = "alpha").state.value

        assertEquals("0.9.0", state.build.version)
        assertEquals(ReleaseChannel.ALPHA, state.build.channel)
        assertNull(
            model(flavor = "unknown")
                .state.value.build.channel,
        )
    }

    @Test
    fun nothingIsAskedOfGitHubUntilWhatsNewOpens() {
        val model = model()
        assertEquals(0, gitHub.asked)

        model.openWhatsNew()

        assertEquals(1, gitHub.asked)
        val shown = WhatsNew.Shown("2026-12-09T19:10:03Z", listOf(TextBlock.Heading("TV"), TextBlock.Bullet("Setup")))
        assertEquals(shown, model.state.value.whatsNew)
    }

    @Test
    fun openingItAgainUsesTheListAlreadyRead() {
        val model = model()
        model.openWhatsNew()
        model.closeWhatsNew()
        assertNull(model.state.value.whatsNew)

        model.openWhatsNew()

        assertEquals(1, gitHub.asked)
        assertEquals(true, model.state.value.whatsNew is WhatsNew.Shown)
    }

    @Test
    fun aVersionWithoutAReleaseHasNoNotes() {
        val model = model(version = "0.9.1")

        model.openWhatsNew()

        assertEquals(WhatsNew.None, model.state.value.whatsNew)
    }

    @Test
    fun offlineSaysSoAndOpeningAgainRetries() {
        gitHub.status = 503
        val model = model()
        model.openWhatsNew()
        assertEquals(WhatsNew.Failed, model.state.value.whatsNew)
        model.closeWhatsNew()

        gitHub.status = 200
        model.openWhatsNew()

        assertEquals(true, model.state.value.whatsNew is WhatsNew.Shown)
    }

    @Test
    fun closedWhileLoadingItStaysClosed() {
        val gate = CompletableDeferred<Unit>()
        gitHub.gate = gate
        val model = model()
        model.openWhatsNew()
        assertEquals(WhatsNew.Loading, model.state.value.whatsNew)

        model.closeWhatsNew()
        gate.complete(Unit)

        assertNull(model.state.value.whatsNew)
    }

    private class GitHub : HttpEngine {
        var status = 200
        var asked = 0
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun execute(request: HttpRequest): HttpResponse {
            asked++
            gate?.await()
            return HttpResponse.Builder(status).body(Buffer().writeUtf8(LIST)).build()
        }

        override fun close() {}
    }

    private companion object {
        const val LIST =
            """[{"tag_name": "v0.9.0-beta", "draft": false, "published_at": "2026-12-09T19:10:03Z",
                "body": "### TV\n* [09b75e0](https://x/c): Setup ([#712](https://x/712))",
                "assets": [{"name": "a.apk", "size": 1, "browser_download_url": "https://x/a.apk"}]}]"""
    }
}
