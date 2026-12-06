package ani.saikou.neo.shared.catalogue

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okio.ByteString.Companion.encodeUtf8
import java.io.File
import java.io.IOException

/**
 * Saves each answer as one file in [dir], named by its key's SHA-256, so a key never becomes a path. Once the files
 * pass [maxBytes], the ones written longest ago go first. [now] is the time in milliseconds each file is marked with.
 * Anything that can't be read or written is dropped quietly: the saved copy is only a fallback (#319).
 */
public class FileSavedResponses(
    private val dir: File,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
    private val now: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : SavedResponses {
    private val lock = Mutex()

    override suspend fun read(key: String): String? =
        withContext(io) {
            lock.withLock {
                try {
                    fileFor(key).takeIf { it.isFile }?.readText()
                } catch (_: IOException) {
                    null
                }
            }
        }

    override suspend fun write(
        key: String,
        json: String,
    ): Unit =
        withContext(io) {
            lock.withLock {
                try {
                    dir.mkdirs()
                    val file = fileFor(key)
                    val part = File(dir, file.name + PART)
                    part.writeText(json)
                    // Android replaces the file at once; elsewhere renameTo won't replace one that's there.
                    if (!part.renameTo(file)) {
                        file.delete()
                        part.renameTo(file)
                    }
                    file.setLastModified(now())
                    trim()
                } catch (_: IOException) {
                    // Nothing saved this time. AniList's answer is still shown.
                }
            }
        }

    /** Drops writes left half done, then the files written longest ago until the rest fit in [maxBytes]. */
    private fun trim() {
        dir.listFiles { file -> file.name.endsWith(PART) }.orEmpty().forEach { it.delete() }
        val files = dir.listFiles { file -> file.name.endsWith(SUFFIX) }.orEmpty().sortedBy { it.lastModified() }
        var total = files.sumOf { it.length() }
        for (file in files) {
            if (total <= maxBytes) break
            total -= file.length()
            file.delete()
        }
    }

    private fun fileFor(key: String): File = File(dir, key.encodeUtf8().sha256().hex() + SUFFIX)

    private companion object {
        // About a hundred shows' Details, with Home's rows.
        const val DEFAULT_MAX_BYTES = 4L * 1024 * 1024
        const val SUFFIX = ".json"
        const val PART = ".part"
    }
}
