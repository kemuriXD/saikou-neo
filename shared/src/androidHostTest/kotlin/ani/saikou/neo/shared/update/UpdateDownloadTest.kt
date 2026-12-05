package ani.saikou.neo.shared.update

import com.apollographql.apollo.api.http.HttpRequest
import com.apollographql.apollo.api.http.HttpResponse
import com.apollographql.apollo.network.http.HttpEngine
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import okio.Buffer
import okio.ByteString.Companion.encodeUtf8
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UpdateDownloadTest {
    private val fs = FileSystem.SYSTEM
    private val file = Files.createTempDirectory("update").toOkioPath() / "update.apk"

    @Test
    fun keepsAFileThatMatchesTheRelease() =
        runTest {
            val progress = mutableListOf<Long>()

            val result = download(APK, release(), progress::add)

            assertEquals(DownloadResult.Done, result)
            assertEquals(APK, fs.read(file) { readUtf8() })
            assertEquals(APK.length.toLong(), progress.last())
        }

    @Test
    fun throwsAwayAFileWithTheWrongDigest() =
        runTest {
            val result = download(APK, release(sha256 = "00".repeat(32)))

            assertEquals(DownloadResult.Mismatch, result)
            assertFalse(fs.exists(file))
        }

    @Test
    fun throwsAwayAFileBiggerThanTheRelease() =
        runTest {
            val result = download(APK + "more", release())

            assertEquals(DownloadResult.Mismatch, result)
            assertFalse(fs.exists(file))
        }

    @Test
    fun refusesAReleaseWithNoDigest() =
        runTest {
            assertEquals(DownloadResult.Mismatch, download(APK, release(sha256 = null)))
        }

    @Test
    fun failsWhenTheServerDoes() =
        runTest {
            val result = download(APK, release(), status = 404)

            assertEquals(DownloadResult.Failed, result)
            assertFalse(fs.exists(file))
        }

    @Test
    fun refusesPlainHttpUnlessAllowed() =
        runTest {
            assertEquals(DownloadResult.Failed, download(APK, release(url = "http://x/a.apk")))
            assertTrue(download(APK, release(url = "http://x/a.apk"), allowHttp = true) == DownloadResult.Done)
        }

    private suspend fun kotlinx.coroutines.test.TestScope.download(
        body: String,
        release: AppRelease,
        progress: (Long) -> Unit = {},
        status: Int = 200,
        allowHttp: Boolean = false,
    ): DownloadResult =
        UpdateDownload(BytesEngine(body, status), StandardTestDispatcher(testScheduler), allowHttp)
            .download(release, file, fs, progress)

    private companion object {
        const val APK = "a pretend apk"

        fun release(
            sha256: String? = APK.encodeUtf8().sha256().hex(),
            url: String = "https://x/a.apk",
        ) = AppRelease("v0.2.0-alpha", ReleaseChannel.ALPHA, ReleaseVersion(0, 2, 0), url, APK.length.toLong(), sha256, "", "")
    }
}

private class BytesEngine(
    private val body: String,
    private val status: Int,
) : HttpEngine {
    override suspend fun execute(request: HttpRequest): HttpResponse = HttpResponse.Builder(status).body(Buffer().writeUtf8(body)).build()

    override fun close() {}
}
