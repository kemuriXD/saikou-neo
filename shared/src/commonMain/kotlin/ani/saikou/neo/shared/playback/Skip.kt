package ani.saikou.neo.shared.playback

// A time this far past the end of the stream is taken as the same cut, a little longer, and ends with the stream.
private const val PAST_END_SLACK_MS = 2_000L

/** The times that fit inside a stream [lengthMs] long. One that ends just past the end is cut to the end. */
public fun List<Segment>.fitting(lengthMs: Long): List<Segment> =
    filter { it.startMs >= 0 && it.endMs > it.startMs && it.startMs < lengthMs && it.endMs <= lengthMs + PAST_END_SLACK_MS }
        .map { it.copy(endMs = it.endMs.coerceAtMost(lengthMs)) }
