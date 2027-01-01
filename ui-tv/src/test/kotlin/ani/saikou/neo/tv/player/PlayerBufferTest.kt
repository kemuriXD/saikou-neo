package ani.saikou.neo.tv.player

import android.content.Context
import android.net.Uri
import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.upstream.DefaultAllocator
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.test.core.app.ApplicationProvider
import ani.saikou.neo.extension.api.MediaResponse
import ani.saikou.neo.extension.api.Quality
import ani.saikou.neo.extension.api.SourceException
import ani.saikou.neo.extension.api.Stream
import ani.saikou.neo.extension.api.StreamFormat
import ani.saikou.neo.extension.api.SubtitleFormat
import ani.saikou.neo.extension.api.SubtitleTrack
import ani.saikou.neo.shared.playback.FailReason
import ani.saikou.neo.shared.playback.FoundServer
import ani.saikou.neo.shared.playback.PlayServer
import ani.saikou.neo.shared.playback.PlayerError
import ani.saikou.neo.shared.playback.PlayerPhase
import ani.saikou.neo.shared.playback.PlayerState
import ani.saikou.neo.shared.playback.ServerEdition
import ani.saikou.neo.shared.settings.SubtitleSettings
import ani.saikou.neo.shared.settings.drawing
import ani.saikou.neo.shared.sources.InstalledSource
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

private const val MB = 1024L * 1024

/**
 * An endless recording at [BYTES_PER_SECOND], which runs the app out of memory once [fullAfter] bytes have loaded. Only
 * about the first megabyte loads until [restAfter] opens.
 */
private class Recording(
    private val fullAfter: Long = Long.MAX_VALUE,
    private val restAfter: CountDownLatch? = null,
) : MediaResponse {
    private val header = wavHeader()
    private var loaded = 0L

    override val length: Long? = null

    override fun read(
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int {
        if (loaded >= fullAfter) throw OutOfMemoryError("Full")
        if (loaded >= MB) restAfter?.await(30, TimeUnit.SECONDS)
        val count =
            if (loaded < header.size) {
                minOf(
                    length,
                    header.size - loaded.toInt(),
                    20,
                ).also { header.copyInto(buffer, offset, loaded.toInt(), loaded.toInt() + it) }
            } else {
                // A video with subtitles loads past its limit when a megabyte comes faster than the player can look (#879).
                Thread.sleep(1)
                length
            }
        loaded += count
        return count
    }

    override fun close() = Unit
}

private const val SUBTITLES = "https://example.com/en"

private class Text(
    text: String,
) : MediaResponse {
    private val left = text.byteInputStream()

    override val length: Long? = null

    override fun read(
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int = left.read(buffer, offset, length).let { if (it < 0) MediaResponse.END else it }

    override fun close() = Unit
}

private const val RATE = 96_000
private const val FRAME = 16
private const val BYTES_PER_SECOND = RATE * FRAME

private fun wavHeader(): ByteArray =
    ByteBuffer
        .allocate(44)
        .order(ByteOrder.LITTLE_ENDIAN)
        .apply {
            put("RIFF".toByteArray()).putInt(Int.MAX_VALUE).put("WAVE".toByteArray())
            put("fmt ".toByteArray()).putInt(16).putShort(1).putShort((FRAME / 2).toShort())
            putInt(RATE).putInt(BYTES_PER_SECOND).putShort(FRAME.toShort()).putShort(16)
            put("data".toByteArray()).putInt(Int.MAX_VALUE - 36)
        }.array()

@UnstableApi
@RunWith(RobolectricTestRunner::class)
class PlayerBufferTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var player: ExoPlayer? = null

    @After
    fun release() {
        player?.release()
    }

    @Test
    fun aSmallTvKeepsLessLoaded() {
        assertEquals((24 * MB).toInt(), bufferBytes(96 * MB))
        assertEquals((32 * MB).toInt(), bufferBytes(128 * MB))
        assertEquals((48 * MB).toInt(), bufferBytes(192 * MB))
    }

    // While one episode fades into the next, both their players are loaded.
    @Test
    fun twoPlayersLeaveHalfTheMemoryForTheApp() {
        listOf(96, 128, 192, 256, 512, 1024).forEach { assertTrue("$it MB", 2L * bufferBytes(it * MB) <= it * MB / 2) }
    }

    @Test
    fun aLargeTvKeepsNoMoreThanThePlayersOwnLimit() {
        assertEquals(144_310_272, bufferBytes(1024 * MB))
        assertEquals(144_310_272, bufferBytes(Long.MAX_VALUE))
    }

    private val allocator = DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE)
    private var error: PlaybackException? = null

    private fun load(
        recording: Recording,
        memory: Long,
        subtitles: String? = null,
        format: SubtitleFormat = SubtitleFormat.Vtt,
        beforeSubtitles: () -> Unit = {},
    ): ExoPlayer {
        val stream =
            Stream(
                listOf(Quality(1080, "https://example.com/a.wav", StreamFormat.Progressive)),
                subtitles = listOfNotNull(subtitles?.let { SubtitleTrack(SUBTITLES, "en", "English", format) }),
                mediaLoader = {
                    if (it.url == SUBTITLES) {
                        beforeSubtitles()
                        Text(subtitles.orEmpty())
                    } else {
                        recording
                    }
                },
            )
        return exoPlayer(context, SubtitleDelay(), loadControl(memory, allocator)).also {
            player = it
            it.addListener(
                object : Player.Listener {
                    override fun onPlayerError(e: PlaybackException) {
                        error = e
                    }
                },
            )
            it.setMediaSource(stream.mediaSource(context, ServerEdition.SUB, { error("Everything comes from the source") }))
            it.prepare()
        }
    }

    private fun waitFor(done: () -> Boolean) {
        val giveUp = System.nanoTime() + 60_000_000_000
        while (!done()) {
            assertTrue("Timed out", System.nanoTime() < giveUp)
            // The player checks for errors on a timer, and time only passes here when it's told to.
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
            Thread.sleep(5)
        }
    }

    /** Plays from [ms], when every line is on, as how fast it plays here varies. */
    private fun ExoPlayer.playFrom(ms: Long) {
        seekTo(ms)
        play()
    }

    /** Long enough for several more reads, if it were still loading. */
    private fun settle() {
        val settled = System.nanoTime() + 1_000_000_000
        waitFor { System.nanoTime() > settled }
    }

    // 50 seconds of it take 73 MB, so without a limit it would fill a TV that allows 32.
    @Test
    fun loadingStopsAtTheLimit() {
        val limit = bufferBytes(32 * MB)

        load(Recording(), 32 * MB)
        waitFor { allocator.totalBytesAllocated >= limit }
        settle()

        assertTrue("${allocator.totalBytesAllocated} bytes", allocator.totalBytesAllocated <= limit + 2 * MB)
    }

    // Signs drawn letter by letter can have a hundred lines on at once. Media3's own way copies every line that's on each
    // time one comes or goes, which took a 355 KB file past 100 MB (#829).
    @Test
    fun aCrowdedSubtitleFileTakesLittleMemory() {
        val lines = 250
        val file = (0 until lines).joinToString("\n\n", prefix = "WEBVTT\n\n") { "00:00.%03d --> 10:00.%03d\nLine $it".format(it, it) }

        val limit = bufferBytes(32 * MB)

        val player = load(Recording(), 32 * MB, file)
        waitFor { allocator.totalBytesAllocated >= limit }
        settle()

        assertTrue("${allocator.totalBytesAllocated} bytes", allocator.totalBytesAllocated <= limit + 2 * MB)
        player.playFrom(1_000)
        waitFor { player.currentCues.cues.size == lines }
    }

    // Lines on at the same time are shown together, whichever way the file is read.
    @Test
    fun linesThatOverlapAreShownTogether() {
        val files =
            mapOf(
                SubtitleFormat.Vtt to "WEBVTT\n\n00:00.000 --> 10:00.000\nSign\n\n00:00.000 --> 10:00.000\nSpoken\n",
                SubtitleFormat.Srt to
                    "1\n00:00:00,000 --> 00:10:00,000\nSign\n\n2\n00:00:00,000 --> 00:10:00,000\nSpoken\n",
                SubtitleFormat.Ass to
                    "[Script Info]\n\n[Events]\nFormat: Start, End, Text\n" +
                    "Dialogue: 0:00:00.00,0:10:00.00,Sign\nDialogue: 0:00:00.00,0:10:00.00,Spoken\n",
            )

        files.forEach { (format, file) ->
            val player = load(Recording(), 32 * MB, file, format)
            player.play()
            waitFor {
                player.currentCues.cues
                    .map { it.text.toString() }
                    .toSet() == setOf("Sign", "Spoken")
            }
            player.release()
        }
    }

    // Going back to read a line again.
    @Test
    fun seekingWhilePausedShowsTheLineThere() {
        listOf(
            SubtitleFormat.Vtt to "WEBVTT\n\n00:02.000 --> 00:04.000\nBack here\n",
            SubtitleFormat.Ass to
                "[Script Info]\n\n[Events]\nFormat: Start, End, Text\nDialogue: 0:00:02.00,0:00:04.00,Back here\n",
        ).forEach { (format, file) ->
            val player = load(Recording(), 32 * MB, file, format)
            waitFor { player.playbackState == Player.STATE_READY }
            assertEquals(emptyList<String>(), player.currentCues.cues.map { "${it.text}" })

            player.seekTo(3_000)

            waitFor { player.currentCues.cues.map { "${it.text}" } == listOf("Back here") }
            player.release()
        }
    }

    @Test
    fun theVideoPlaysOnWhenItsSubtitlesWontLoad() {
        SubtitleFormat.entries.forEach { format ->
            val asked = AtomicInteger()
            val askedOnce = CountDownLatch(1)
            val player =
                load(Recording(restAfter = askedOnce), 128 * MB, "", format) {
                    asked.incrementAndGet()
                    askedOnce.countDown()
                    throw SourceException.LinkExpired()
                }
            player.play()
            val from = SystemClock.elapsedRealtime()
            waitFor { player.playbackState == Player.STATE_READY }
            val took = SystemClock.elapsedRealtime() - from
            // Every try at a broken SRT file once held the video up for 15 seconds (#862).
            assertTrue("$format started after $took ms", took < 5_000)

            // Long enough for every try at the file.
            repeat(200) {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
                Thread.sleep(1)
            }

            // The playback state can't be checked, as sound plays at once here and can empty the player.
            assertTrue("$format was asked for $asked times", asked.get() in 1..3)
            assertTrue("$format stopped it loading ahead", player.bufferedPosition > player.currentPosition)
            assertEquals("$format", null, error)
            player.release()
        }
    }

    @Test
    fun aSubtitleFileThatFailsOnceIsAskedForAgain() {
        val files =
            mapOf(
                SubtitleFormat.Vtt to "WEBVTT\n\n00:00.000 --> 10:00.000\nHere\n",
                SubtitleFormat.Srt to "1\n00:00:00,000 --> 00:10:00,000\nHere\n",
            )

        files.forEach { (format, file) ->
            val asked = AtomicInteger()
            val player =
                load(Recording(), 128 * MB, file, format) {
                    if (asked.getAndIncrement() ==
                        0
                    ) {
                        throw IOException("Connection reset")
                    }
                }
            player.play()

            waitFor { player.currentCues.cues.map { "${it.text}" } == listOf("Here") }
            player.release()
        }
    }

    // Part way through the header, as the player only reports an error once it has nothing left to play.
    @Test
    fun runningOutOfMemoryWhileLoadingReachesThePlayer() {
        load(Recording(fullAfter = 20), 128 * MB)
        waitFor { error != null }

        assertEquals(PlayerError.Failed(FailReason.OutOfMemory), error?.toPlayerError())
        waitFor { allocator.totalBytesAllocated == 0 }
    }

    @Test
    fun runningOutOfMemoryIsntLoadedAgain() {
        fun retry(error: IOException) =
            MemoryAwareRetries.getRetryDelayMsFor(
                LoadErrorHandlingPolicy.LoadErrorInfo(
                    LoadEventInfo.Builder(1, DataSpec(Uri.EMPTY), 0).build(),
                    MediaLoadData(C.DATA_TYPE_MEDIA),
                    error,
                    1,
                ),
            )

        assertEquals(C.TIME_UNSET, retry(IOException("canceled", IOException("canceled", OutOfMemoryError("Full")))))
        assertNotEquals(C.TIME_UNSET, retry(IOException("Connection reset")))
    }

    // A source can run out of memory finding a stream while the last one is still loaded.
    @Test
    fun stoppingOutOfMemoryFreesTheStreamStillLoaded() {
        val playback = ExoPlayback(load(Recording(), 32 * MB), SubtitleDelay())
        waitFor { allocator.totalBytesAllocated > 4 * MB }
        val server =
            PlayServer(InstalledSource("com.example.demo", "Demo source", "1.0.0"), FoundServer("1", "Server 1", ServerEdition.SUB, 24), 1)
        val state = PlayerState<Stream>(server, PlayerPhase.Stopped(FailReason.OutOfMemory, null, null, null))

        compose.setContent {
            StreamVideo(state, ServerEdition.SUB, playback, {}, { _, _ -> }, { error("Nothing new loads") }, SubtitleSettings().drawing())
        }
        compose.waitForIdle()

        waitFor { allocator.totalBytesAllocated == 0 }
    }
}
