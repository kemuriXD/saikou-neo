package ani.saikou.neo.shared.playback

import kotlin.test.Test
import kotlin.test.assertEquals

class SkipTest {
    private val length = 1_420_000L

    @Test
    fun timesInsideTheStreamAreKept() {
        val times = listOf(Segment(SegmentKind.Opening, 28_000, 118_000), Segment(SegmentKind.Ending, 1_300_000, 1_390_000))

        assertEquals(times, times.fitting(length))
    }

    @Test
    fun timesPastTheEndOfTheStreamAreIgnored() {
        val times = listOf(Segment(SegmentKind.Ending, 1_400_000, 1_490_000), Segment(SegmentKind.Opening, 1_500_000, 1_590_000))

        assertEquals(emptyList<Segment>(), times.fitting(length))
    }

    @Test
    fun timesThatRunBackwardsOrBeforeTheStartAreIgnored() {
        val times = listOf(Segment(SegmentKind.Opening, 90_000, 30_000), Segment(SegmentKind.Opening, -5_000, 85_000))

        assertEquals(emptyList<Segment>(), times.fitting(length))
    }

    // An ending timed to a cut a second longer still ends with the stream.
    @Test
    fun anEndingJustPastTheEndEndsWithTheStream() {
        val times = listOf(Segment(SegmentKind.Ending, 1_330_000, 1_421_500))

        assertEquals(listOf(Segment(SegmentKind.Ending, 1_330_000, length)), times.fitting(length))
    }

    @Test
    fun anUnknownLengthKeepsNothing() {
        assertEquals(emptyList<Segment>(), listOf(Segment(SegmentKind.Opening, 0, 90_000)).fitting(0))
    }
}
