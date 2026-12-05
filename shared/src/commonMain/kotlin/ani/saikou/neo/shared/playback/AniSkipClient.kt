package ani.saikou.neo.shared.playback

import ani.saikou.neo.shared.catalogue.getJson
import com.apollographql.apollo.api.json.JsonReader
import com.apollographql.apollo.network.http.DefaultHttpEngine
import com.apollographql.apollo.network.http.HttpEngine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlin.math.roundToLong

/** Where an episode's opening and ending run, looked up for a stream of a given length. */
public fun interface SkipTimes {
    /** The times for [episode] of the show with [malId], in a stream [lengthMs] long, or none when nothing is known. */
    public suspend fun skipTimes(
        malId: Int,
        episode: Int,
        lengthMs: Long,
    ): List<Segment>
}

/**
 * Reads opening and ending times from AniSkip. It only answers with times submitted for a video within about 20 seconds
 * of the length it's given, so the stream's real length goes with the request.
 */
public class AniSkipClient internal constructor(
    private val engine: HttpEngine,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : SkipTimes {
    public constructor() : this(DefaultHttpEngine(TIMEOUT_MILLIS))

    override suspend fun skipTimes(
        malId: Int,
        episode: Int,
        lengthMs: Long,
    ): List<Segment> {
        val url = "$ANISKIP_URL/$malId/$episode?types%5B%5D=op&types%5B%5D=ed&episodeLength=${lengthMs / 1000.0}"
        return engine.getJson(url, io, LOG_TAG) { segments() }.orEmpty()
    }

    private companion object {
        const val ANISKIP_URL = "https://api.aniskip.com/v2/skip-times"
        const val TIMEOUT_MILLIS = 10_000L
        const val LOG_TAG = "AniSkip"
    }
}

/** Reads `results`, keeping the openings and endings. */
private fun JsonReader.segments(): List<Segment> {
    val segments = mutableListOf<Segment>()
    beginObject()
    while (hasNext()) {
        if (nextName() != "results" || peek() != JsonReader.Token.BEGIN_ARRAY) {
            skipValue()
            continue
        }
        beginArray()
        while (hasNext()) result()?.let(segments::add)
        endArray()
    }
    endObject()
    return segments
}

/** One result, or null for a kind the player doesn't offer to skip. */
private fun JsonReader.result(): Segment? {
    var kind: SegmentKind? = null
    var startMs: Long? = null
    var endMs: Long? = null
    beginObject()
    while (hasNext()) {
        when (nextName()) {
            "skipType" -> {
                kind =
                    when (nextString()) {
                        "op" -> SegmentKind.Opening
                        "ed" -> SegmentKind.Ending
                        else -> null
                    }
            }

            "interval" -> {
                beginObject()
                while (hasNext()) {
                    when (nextName()) {
                        "startTime" -> startMs = seconds()
                        "endTime" -> endMs = seconds()
                        else -> skipValue()
                    }
                }
                endObject()
            }

            else -> {
                skipValue()
            }
        }
    }
    endObject()
    return Segment(kind ?: return null, startMs ?: return null, endMs ?: return null)
}

private fun JsonReader.seconds(): Long? = nextString()?.toDoubleOrNull()?.let { (it * 1000).roundToLong() }
