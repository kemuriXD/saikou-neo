package ani.saikou.neo.shared.update

import com.apollographql.apollo.api.http.HttpRequest
import com.apollographql.apollo.api.http.HttpResponse
import com.apollographql.apollo.network.http.HttpEngine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okio.Buffer
import okio.ByteString.Companion.encodeUtf8
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toOkioPath
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val LIST = "https://api.example.com/releases"
private const val APK_URL = "https://example.com/saikou-neo-alpha-0.2.0.apk"
private const val APK = "the new build"
private const val HOUR = 3_600L

@OptIn(ExperimentalCoroutinesApi::class)
class AppUpdateViewModelTest {
    private val main = UnconfinedTestDispatcher()

    init {
        Dispatchers.setMain(main)
    }

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private fun test(body: suspend TestScope.() -> Unit) = runTest(main) { body() }

    private val file = Files.createTempDirectory("update").toOkioPath() / "update.apk"
    private var digest = APK.encodeUtf8().sha256().hex()
    private val pages = mutableMapOf<String, Pair<Int, String>>()
    private val installer = FakeInstaller()
    private var now = 10_000L

    private fun listWith(version: String = "0.2.0") {
        pages[LIST] = 200 to
            """[{"tag_name": "v$version-alpha", "body": "Notes", "published_at": "2026-12-05T10:00:00Z",
                "assets": [{"name": "saikou-neo-alpha-$version.apk", "size": ${APK.length},
                            "digest": "sha256:$digest", "browser_download_url": "$APK_URL"}]}]"""
        pages[APK_URL] = 200 to APK
    }

    private fun viewModel(): AppUpdateViewModel {
        val engine = PagesEngine(pages)
        return AppUpdateViewModel(
            AppReleases(engine, LIST, main),
            UpdateDownload(engine, main),
            installer,
            ReleaseVersion(0, 1, 1),
            ReleaseChannel.ALPHA,
            file,
            FileSystem.SYSTEM,
            main,
        ) { now }
    }

    // After an update installs, the app starts again with the old APK still in its cache.
    @Test
    fun aLeftoverApkIsDeletedAtStart() =
        test {
            FileSystem.SYSTEM.write(file) { writeUtf8(APK) }

            viewModel()

            assertFalse(FileSystem.SYSTEM.exists(file))
        }

    @Test
    fun theFirstStartFindsTheUpdate() =
        test {
            listWith()
            val viewModel = viewModel()

            viewModel.checkIfDue()

            assertEquals(
                "v0.2.0-alpha",
                viewModel.state.value.available
                    ?.tag,
            )
            assertEquals(now, viewModel.state.value.lastChecked)
        }

    @Test
    fun checksAgainOnlyAfterSixHours() =
        test {
            listWith()
            val viewModel = viewModel()
            viewModel.checkIfDue()
            listWith("0.3.0")

            now += 5 * HOUR
            viewModel.checkIfDue()
            assertEquals(
                "v0.2.0-alpha",
                viewModel.state.value.available
                    ?.tag,
            )

            now += 1 * HOUR
            viewModel.checkIfDue()
            assertEquals(
                "v0.3.0-alpha",
                viewModel.state.value.available
                    ?.tag,
            )
        }

    @Test
    fun checkNowDoesntWait() =
        test {
            listWith()
            val viewModel = viewModel()
            viewModel.checkIfDue()
            listWith("0.3.0")

            viewModel.checkNow()

            assertEquals(
                "v0.3.0-alpha",
                viewModel.state.value.available
                    ?.tag,
            )
        }

    @Test
    fun aFailedCheckSaysSoAndOffersNothing() =
        test {
            pages[LIST] = 403 to "{}"
            val viewModel = viewModel()

            viewModel.checkNow()

            assertTrue(viewModel.state.value.checkFailed)
            assertNull(viewModel.state.value.available)
            assertFalse(viewModel.state.value.checking)
        }

    @Test
    fun upToDateOffersNothing() =
        test {
            listWith("0.1.1")
            val viewModel = viewModel()

            viewModel.checkNow()

            assertNull(viewModel.state.value.available)
            assertFalse(viewModel.state.value.checkFailed)
        }

    @Test
    fun installDownloadsThenHandsTheFileToAndroid() =
        test {
            listWith()
            val viewModel = viewModel()
            viewModel.checkNow()

            viewModel.install()

            assertEquals(UpdateStep.Installing, viewModel.state.value.step)
            assertEquals(file, installer.installed)
        }

    // Android refused the archive (another app or an older version), so nothing is left behind.
    @Test
    fun aRefusedApkIsDeleted() =
        test {
            listWith()
            installer.accepts = false
            val viewModel = viewModel()
            viewModel.checkNow()

            viewModel.install()

            assertEquals(UpdateStep.Failed, viewModel.state.value.step)
            assertFalse(FileSystem.SYSTEM.exists(file))
        }

    @Test
    fun withoutPermissionItAsksFirst() =
        test {
            listWith()
            installer.allowed = false
            val viewModel = viewModel()
            viewModel.checkNow()

            viewModel.install()

            assertEquals(UpdateStep.NeedsPermission(screenOpened = null), viewModel.state.value.step)
            assertNull(installer.installed)
        }

    @Test
    fun withNoPermissionScreenItShowsTheSteps() =
        test {
            listWith()
            installer.allowed = false
            installer.hasScreen = false
            val viewModel = viewModel()
            viewModel.checkNow()
            viewModel.install()

            viewModel.openPermission()

            assertEquals(UpdateStep.NeedsPermission(screenOpened = false), viewModel.state.value.step)
        }

    @Test
    fun comingBackWithPermissionClearsTheAsk() =
        test {
            listWith()
            installer.allowed = false
            val viewModel = viewModel()
            viewModel.checkNow()
            viewModel.install()

            installer.allowed = true
            viewModel.checkIfDue()

            assertEquals(UpdateStep.Idle, viewModel.state.value.step)
        }

    @Test
    fun aFileThatDoesntMatchIsNeverInstalled() =
        test {
            digest = "00".repeat(32)
            listWith()
            val viewModel = viewModel()
            viewModel.checkNow()

            viewModel.install()

            assertEquals(UpdateStep.Mismatch, viewModel.state.value.step)
            assertNull(installer.installed)
        }

    @Test
    fun aDownloadThatNeverCameFails() =
        test {
            listWith()
            pages[APK_URL] = 500 to ""
            val viewModel = viewModel()
            viewModel.checkNow()

            viewModel.install()

            assertEquals(UpdateStep.Failed, viewModel.state.value.step)
        }

    @Test
    fun cancelStopsTheDownload() =
        test {
            listWith()
            val gate = CompletableDeferred<Unit>()
            pages[APK_URL] = 200 to APK
            val viewModel = viewModelWaitingOn(gate)
            viewModel.checkNow()
            viewModel.install()
            assertTrue(viewModel.state.value.step is UpdateStep.Downloading)

            viewModel.cancel()

            assertEquals(UpdateStep.Idle, viewModel.state.value.step)
            assertFalse(FileSystem.SYSTEM.exists(file))
        }

    @Test
    fun comingBackFromAndroidsInstallScreenStartsOver() =
        test {
            listWith()
            val viewModel = viewModel()
            viewModel.checkNow()
            viewModel.install()

            viewModel.checkIfDue()

            assertEquals(UpdateStep.Idle, viewModel.state.value.step)
        }

    private fun viewModelWaitingOn(gate: CompletableDeferred<Unit>): AppUpdateViewModel {
        val engine = PagesEngine(pages, wait = APK_URL to gate)
        return AppUpdateViewModel(
            AppReleases(engine, LIST, main),
            UpdateDownload(engine, main),
            installer,
            ReleaseVersion(0, 1, 1),
            ReleaseChannel.ALPHA,
            file,
            FileSystem.SYSTEM,
            main,
        ) { now }
    }
}

private class FakeInstaller : UpdateInstaller {
    var allowed = true
    var hasScreen = true
    var installed: Path? = null
    var accepts = true

    override fun canInstall(): Boolean = allowed

    override fun openPermissionScreen(): Boolean = hasScreen

    override suspend fun install(apk: Path): Boolean {
        installed = apk
        return accepts
    }
}

/** Answers each url from [pages], waiting first on [wait]'s gate for its url. */
private class PagesEngine(
    private val pages: Map<String, Pair<Int, String>>,
    private val wait: Pair<String, CompletableDeferred<Unit>>? = null,
) : HttpEngine {
    override suspend fun execute(request: HttpRequest): HttpResponse {
        if (wait != null && request.url == wait.first) wait.second.await()
        val (status, body) = pages[request.url] ?: (404 to "")
        return HttpResponse.Builder(status).body(Buffer().writeUtf8(body)).build()
    }

    override fun close() {}
}
