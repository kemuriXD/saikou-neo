package ani.saikou.neo.tv.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import ani.saikou.neo.extension.api.MediaLoader
import ani.saikou.neo.extension.api.MediaRequest
import ani.saikou.neo.extension.api.MediaResponse
import ani.saikou.neo.extension.api.Quality
import ani.saikou.neo.extension.api.Stream
import ani.saikou.neo.extension.api.StreamFormat
import com.sun.net.httpserver.HttpServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.io.InterruptedIOException
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList

private val headers = mapOf("Referer" to "https://example.com/", "Cookie" to "session=1")

private fun stream(loader: MediaLoader? = null) =
    Stream(listOf(Quality(1080, "https://example.com/1080.m3u8", StreamFormat.Hls)), headers = headers, mediaLoader = loader)

/** Serves [bytes] from memory, remembering what it was asked for. */
private class FakeResponse(
    private val bytes: ByteArray,
) : MediaResponse {
    var read = 0
    var closed = false

    override val length: Long = bytes.size.toLong()

    override fun read(
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int {
        if (read == bytes.size) return MediaResponse.END
        val count = minOf(length, bytes.size - read)
        bytes.copyInto(buffer, offset, read, read + count)
        read += count
        return count
    }

    override fun close() {
        closed = true
    }
}

@RunWith(RobolectricTestRunner::class)
class StreamRequestsTest {
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private val received = CopyOnWriteArrayList<Map<String, String?>>()

    private fun serve() {
        server.createContext("/") { exchange ->
            received += headers.keys.associateWith { exchange.requestHeaders.getFirst(it) }
            val body = "#EXTM3U".toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
    }

    @After
    fun stop() = server.stop(0)

    private val client = OkHttpClient()

    private fun open(
        stream: Stream,
        url: String,
        position: Long = 0,
        length: Long = C.LENGTH_UNSET.toLong(),
    ) = stream.dataSourceFactory(client).createDataSource().also {
        it.open(
            DataSpec
                .Builder()
                .setUri(Uri.parse(url))
                .setPosition(position)
                .setLength(length)
                .build(),
        )
    }

    @Test
    fun theHeadersGoWithEveryRequest() {
        serve()
        val base = "http://127.0.0.1:${server.address.port}"

        listOf("$base/playlist.m3u8", "$base/subtitles.srt").forEach { open(stream(), it).close() }

        assertEquals(listOf(headers, headers), received.toList())
    }

    @Test
    fun theHttpPathStreamsThroughTheGivenClient() {
        serve()
        val seen = CopyOnWriteArrayList<String>()
        // A stream with no media loader of its own reads over HTTP; that HTTP has to go through the shared client.
        val tagged =
            OkHttpClient
                .Builder()
                .addInterceptor { chain ->
                    seen += chain.request().url.toString()
                    chain.proceed(chain.request())
                }.build()
        val base = "http://127.0.0.1:${server.address.port}"

        stream().dataSourceFactory(tagged).createDataSource().also {
            it.open(DataSpec.Builder().setUri(Uri.parse("$base/x.m3u8")).build())
            it.close()
        }

        assertTrue(seen.any { it.endsWith("/x.m3u8") })
    }

    @Test
    fun theHttpPathRunsOnAThreadThatNamesNoHost() {
        serve()
        val names = CopyOnWriteArrayList<String>()
        // A crash report lists every thread's name, and OkHttp names its own after the host.
        val tagged =
            OkHttpClient
                .Builder()
                .addInterceptor { chain ->
                    names += Thread.currentThread().name
                    chain.proceed(chain.request())
                }.build()
        val base = "http://127.0.0.1:${server.address.port}"

        stream().dataSourceFactory(tagged).createDataSource().also {
            it.open(DataSpec.Builder().setUri(Uri.parse("$base/x.m3u8")).build())
            it.close()
        }

        assertEquals(listOf("Stream"), names.toList())
    }

    @Test
    fun theLoaderGetsTheUrlHeadersAndRange() {
        val asked = mutableListOf<MediaRequest>()
        val source =
            open(
                stream({
                    asked += it
                    FakeResponse(ByteArray(4))
                }),
                "https://example.com/a.ts",
                position = 100,
                length = 50,
            )

        source.close()

        assertEquals(listOf(MediaRequest("https://example.com/a.ts", headers, 100, 50)), asked)
    }

    @Test
    fun theLoaderReadsToTheEnd() {
        val response = FakeResponse(byteArrayOf(1, 2, 3))
        val source = open(stream({ response }), "https://example.com/a.ts")
        val buffer = ByteArray(8)

        assertEquals(3, source.read(buffer, 0, 8))
        assertEquals(C.RESULT_END_OF_INPUT, source.read(buffer, 0, 8))
    }

    @Test
    fun anErrorFromTheLoaderBecomesAnIoException() {
        val thrown = StackOverflowError("A broken source")
        val source = stream({ throw thrown }).dataSourceFactory(client).createDataSource()

        val error = assertThrows(IOException::class.java) { source.open(DataSpec(Uri.parse("https://example.com/a.ts"))) }

        assertSame(thrown, error.cause)
    }

    @Test
    fun anErrorWhileReadingBecomesAnIoException() {
        val response =
            object : MediaResponse {
                override val length: Long? = null

                override fun read(
                    buffer: ByteArray,
                    offset: Int,
                    length: Int,
                ): Int = throw IllegalStateException("Broken")

                override fun close() = Unit
            }
        val source = open(stream({ response }), "https://example.com/a.ts")

        assertThrows(IOException::class.java) { source.read(ByteArray(8), 0, 8) }
    }

    @Test
    fun anInterruptedLoaderStaysInterrupted() {
        val source = stream({ throw InterruptedException("Stopped") }).dataSourceFactory(client).createDataSource()

        try {
            assertThrows(InterruptedIOException::class.java) { source.open(DataSpec(Uri.parse("https://example.com/a.ts"))) }
            assertTrue(Thread.currentThread().isInterrupted)
        } finally {
            Thread.interrupted()
        }
    }

    @Test
    fun closingClosesTheResponse() {
        val response = FakeResponse(ByteArray(4))
        val source = open(stream({ response }), "https://example.com/a.ts")

        source.close()

        assertTrue(response.closed)
    }

    @Test
    fun aPassedOnRequestLoadsOverTheSharedClientWithTheStreamsHeaders() {
        serve()
        val seen = CopyOnWriteArrayList<String>()
        val tagged =
            OkHttpClient
                .Builder()
                .addInterceptor { chain ->
                    seen += chain.request().url.toString()
                    chain.proceed(chain.request())
                }.build()
        val base = "http://127.0.0.1:${server.address.port}"
        val asked = mutableListOf<MediaRequest>()
        val loader =
            MediaLoader {
                asked += it
                MediaResponse.PASS_ON
            }

        val source =
            stream(loader).dataSourceFactory(tagged).createDataSource().also {
                it.open(DataSpec.Builder().setUri(Uri.parse("$base/seg.ts")).build())
            }
        val buffer = ByteArray(16)
        val count = source.read(buffer, 0, 16)
        source.close()

        assertEquals(1, asked.size)
        assertEquals("#EXTM3U", String(buffer, 0, count))
        assertTrue(seen.any { it.endsWith("/seg.ts") })
        assertEquals(listOf(headers), received.toList())
    }

    @Test
    fun aPassedOnRequestKeepsItsRange() {
        val ranges = CopyOnWriteArrayList<String?>()
        server.createContext("/") { exchange ->
            ranges += exchange.requestHeaders.getFirst("Range")
            exchange.sendResponseHeaders(206, 0)
            exchange.responseBody.close()
        }
        server.start()
        val base = "http://127.0.0.1:${server.address.port}"

        stream({ MediaResponse.PASS_ON }).dataSourceFactory(client).createDataSource().also {
            it.open(
                DataSpec
                    .Builder()
                    .setUri(Uri.parse("$base/seg.ts"))
                    .setPosition(100)
                    .setLength(50)
                    .build(),
            )
            it.close()
        }

        assertEquals(listOf<String?>("bytes=100-149"), ranges.toList())
    }

    @Test
    fun aLoaderThatAnswersStillServesItself() {
        serve()
        val base = "http://127.0.0.1:${server.address.port}"
        val own = byteArrayOf(9, 8, 7)

        val source = open(stream({ FakeResponse(own) }), "$base/a.m3u8")
        val buffer = ByteArray(8)

        assertEquals(3, source.read(buffer, 0, 8))
        assertEquals(emptyList<Map<String, String?>>(), received.toList())
    }

    @Test
    fun theLoaderCanAnswerSomeRequestsAndPassOnOthers() {
        serve()
        val base = "http://127.0.0.1:${server.address.port}"
        val loader =
            MediaLoader { if (it.url.endsWith(".m3u8")) FakeResponse(byteArrayOf(1)) else MediaResponse.PASS_ON }

        val playlist = open(stream(loader), "$base/a.m3u8")
        val segment = open(stream(loader), "$base/a.ts")

        assertEquals(1, playlist.read(ByteArray(8), 0, 8))
        assertEquals(7, segment.read(ByteArray(8), 0, 8))
        assertEquals(1, received.size)
        playlist.close()
        segment.close()
    }

    @Test
    fun aFailedPassedOnRequestLeavesTheDataSourceReusable() {
        var status = 403
        server.createContext("/") { exchange ->
            val body = "ok".toByteArray()
            exchange.sendResponseHeaders(status, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        val base = "http://127.0.0.1:${server.address.port}"
        val own = FakeResponse(byteArrayOf(5))
        val source = stream({ if (it.url.endsWith("/own")) own else MediaResponse.PASS_ON }).dataSourceFactory(client).createDataSource()

        assertThrows(IOException::class.java) { source.open(DataSpec(Uri.parse("$base/seg.ts"))) }
        source.close()
        status = 200
        source.open(DataSpec(Uri.parse("$base/seg.ts")))
        assertEquals(2, source.read(ByteArray(8), 0, 8))
        source.close()
        source.open(DataSpec(Uri.parse("$base/own")))
        assertEquals(1, source.read(ByteArray(8), 0, 8))
        source.close()
    }
}
