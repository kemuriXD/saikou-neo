package ani.saikou.neo.tv.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

private const val TRIES = 2

/**
 * Asks [requests] for everything, but one of [files] that fails twice is empty from then on. Media3 holds the video up while
 * it asks for a subtitle file it works out as it loads, and asks for a broken one many times over (#862).
 */
@OptIn(UnstableApi::class)
internal class BrokenFilesAsEmpty(
    private val requests: DataSource.Factory,
    private val files: Set<Uri>,
) : DataSource.Factory {
    private val failures = ConcurrentHashMap<Uri, AtomicInteger>()

    override fun createDataSource(): DataSource {
        val source = requests.createDataSource()
        return if (files.isEmpty()) source else Forgiving(source)
    }

    private inner class Forgiving(
        private val source: DataSource,
    ) : DataSource by source {
        private var asked: Uri? = null
        private var empty = false

        // Java's default methods aren't delegated.
        override fun getResponseHeaders(): Map<String, List<String>> = source.responseHeaders

        override fun getUri(): Uri? = source.uri ?: asked

        override fun open(dataSpec: DataSpec): Long {
            asked = dataSpec.uri
            empty = false
            return unlessBroken(C.LENGTH_UNSET.toLong()) { source.open(dataSpec) }
        }

        override fun read(
            buffer: ByteArray,
            offset: Int,
            length: Int,
        ): Int = if (empty) C.RESULT_END_OF_INPUT else unlessBroken(C.RESULT_END_OF_INPUT) { source.read(buffer, offset, length) }

        private inline fun <T> unlessBroken(
            nothing: T,
            call: () -> T,
        ): T =
            try {
                call()
            } catch (e: IOException) {
                val file = asked?.takeIf { it in files && !e.ranOutOfMemory() } ?: throw e
                if (failures.getOrPut(file, ::AtomicInteger).incrementAndGet() < TRIES) throw e
                empty = true
                nothing
            }
    }
}
