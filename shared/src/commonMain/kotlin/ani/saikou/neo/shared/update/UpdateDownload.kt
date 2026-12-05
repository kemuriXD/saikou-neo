package ani.saikou.neo.shared.update

import ani.saikou.neo.shared.log.AppLog
import com.apollographql.apollo.api.http.HttpMethod
import com.apollographql.apollo.api.http.HttpRequest
import com.apollographql.apollo.exception.ApolloException
import com.apollographql.apollo.network.http.DefaultHttpEngine
import com.apollographql.apollo.network.http.HttpEngine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okio.Buffer
import okio.FileSystem
import okio.HashingSink
import okio.IOException
import okio.Path
import okio.blackholeSink
import kotlin.coroutines.coroutineContext

/** How a download went: [Done] when the file matches its release, [Mismatch] when it doesn't, [Failed] when it never came. */
public enum class DownloadResult { Done, Mismatch, Failed }

/**
 * Downloads a release's APK and checks it against the size and sha256 GitHub lists for it. Only a file that matches is
 * kept. Links must be https unless [allowHttp], which only a test build pointed at this computer sets.
 */
public class UpdateDownload(
    private val engine: HttpEngine,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val allowHttp: Boolean = false,
) {
    public constructor(allowHttp: Boolean) : this(DefaultHttpEngine(TIMEOUT_MILLIS), allowHttp = allowHttp)

    /** Downloads [release] to [to] on [fs], telling [progress] the bytes so far. Anything but [DownloadResult.Done] deletes the file. */
    public suspend fun download(
        release: AppRelease,
        to: Path,
        fs: FileSystem,
        progress: (Long) -> Unit,
    ): DownloadResult {
        if (!release.apkUrl.startsWith("https://") && !(allowHttp && release.apkUrl.startsWith("http://"))) return DownloadResult.Failed
        val expected = release.sha256 ?: return DownloadResult.Mismatch
        var result = DownloadResult.Failed
        try {
            result = withContext(io) { fetch(release, expected, to, fs, progress) }
        } finally {
            if (result != DownloadResult.Done) fs.delete(to)
        }
        return result
    }

    private suspend fun fetch(
        release: AppRelease,
        expected: String,
        to: Path,
        fs: FileSystem,
        progress: (Long) -> Unit,
    ): DownloadResult =
        try {
            val response = engine.execute(HttpRequest.Builder(HttpMethod.Get, release.apkUrl).build())
            val body = response.body
            if (response.statusCode != 200 || body == null) {
                body?.close()
                DownloadResult.Failed
            } else {
                body.use { source ->
                    val hashing = HashingSink.sha256(blackholeSink())
                    var total = 0L
                    fs.write(to) {
                        val chunk = Buffer()
                        // Stops one chunk past the listed size, so a wrong file can't fill the disk.
                        while (total <= release.apkSize) {
                            coroutineContext.ensureActive()
                            val read = source.read(chunk, CHUNK)
                            if (read == -1L) break
                            total += read
                            hashing.write(chunk.copy(), read)
                            writeAll(chunk)
                            progress(total)
                        }
                    }
                    val matches = total == release.apkSize && hashing.hash.hex() == expected.lowercase()
                    if (matches) DownloadResult.Done else DownloadResult.Mismatch
                }
            }
        } catch (e: ApolloException) {
            AppLog.w(LOG_TAG, "Update download failed", e)
            DownloadResult.Failed
        } catch (e: IOException) {
            // The connection dropped part way.
            AppLog.w(LOG_TAG, "Update download failed", e)
            DownloadResult.Failed
        }

    private companion object {
        const val TIMEOUT_MILLIS = 30_000L
        const val CHUNK = 64 * 1024L
        const val LOG_TAG = "Updates"
    }
}
