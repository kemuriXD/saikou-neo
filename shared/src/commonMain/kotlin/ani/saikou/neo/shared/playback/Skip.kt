package ani.saikou.neo.shared.playback

// A time this far past the end of the stream is taken as the same cut, a little longer, and ends with the stream.
private const val PAST_END_SLACK_MS = 2_000L

/** The times that fit inside a stream [lengthMs] long. One that ends just past the end is cut to the end. */
public fun List<Segment>.fitting(lengthMs: Long): List<Segment> =
    filter { it.startMs >= 0 && it.endMs > it.startMs && it.startMs < lengthMs && it.endMs <= lengthMs + PAST_END_SLACK_MS }
        .map { it.copy(endMs = it.endMs.coerceAtMost(lengthMs)) }

/** How long Skip opening or Skip ending stays up, unless its part ends first. */
public const val SKIP_OFFER_SECONDS: Int = 8

/** What the player does when an opening or ending starts. The settings to pick it per part are #75's. */
public enum class SkipChoice {
    /** Offers to skip it, for a few seconds. */
    Ask,

    /** Jumps to its end without asking. */
    SkipOnItsOwn,

    /** Plays it, with nothing offered. */
    Never,
}

/** Skip opening or Skip ending, while it shows: OK jumps to [toMs]. It leaves in [secondsLeft]. */
public data class SkipOffer(
    val kind: SegmentKind,
    val toMs: Long,
    val secondsLeft: Int,
)

/** The opening or ending playing at [positionMs], if any. */
internal fun List<Segment>.skippableAt(positionMs: Long): Segment? =
    firstOrNull { (it.kind == SegmentKind.Opening || it.kind == SegmentKind.Ending) && positionMs >= it.startMs && positionMs < it.endMs }

/** AniSkip gives the times of videos within this much of the length asked, so a stream this close is the same cut. */
internal const val SAME_CUT_MS: Long = 20_000
