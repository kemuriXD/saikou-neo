package ani.saikou.neo.tv.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.upstream.DefaultAllocator

// What's loaded sits in the app's own memory, which small TVs hold to 128 MB or so. As one episode fades into the next
// there are two players, so this leaves the rest of the app at least half.
private const val MEMORY_SHARE = 4

/**
 * How many bytes one player keeps loaded when the TV lets the app use [appMemory] bytes. The player's own limit is about
 * 137 MB whatever the TV, which is more than a small one allows the whole app (#829).
 */
@OptIn(UnstableApi::class)
internal fun bufferBytes(appMemory: Long): Int =
    (appMemory / MEMORY_SHARE).coerceAtMost(DefaultLoadControl.DEFAULT_MUXED_BUFFER_SIZE.toLong()).toInt()

/** Loads as far ahead as usual, unless that takes more memory than [bufferBytes] allows. */
@OptIn(UnstableApi::class)
internal fun loadControl(
    appMemory: Long = Runtime.getRuntime().maxMemory(),
    allocator: DefaultAllocator = DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE),
): DefaultLoadControl =
    DefaultLoadControl
        .Builder()
        .setAllocator(allocator)
        .setTargetBufferBytes(bufferBytes(appMemory))
        .build()
