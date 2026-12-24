package ani.saikou.neo.shared.about

import ani.saikou.neo.shared.update.AppRelease
import ani.saikou.neo.shared.update.ReleaseChannel
import ani.saikou.neo.shared.update.ReleaseVersion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WhatsNewTest {
    @Test
    fun aBuildShowsTheReleaseOfItsOwnChannel() {
        val releases = listOf(release("v0.9.0-beta", ReleaseChannel.BETA), release("v0.9.0-alpha", ReleaseChannel.ALPHA))

        assertEquals("v0.9.0-alpha", releases.releaseOf("0.9.0", ReleaseChannel.ALPHA)?.tag)
    }

    @Test
    fun aPreviewWithoutItsOwnReleaseShowsTheOtherPreviewOfThatVersion() {
        val releases = listOf(release("v0.9.0-beta", ReleaseChannel.BETA), release("v0.9.0", ReleaseChannel.STABLE))

        assertEquals("v0.9.0-beta", releases.releaseOf("0.9.0", ReleaseChannel.ALPHA)?.tag)
    }

    @Test
    fun stableNeverShowsAPreviewsNotes() {
        assertNull(listOf(release("v0.9.0-beta", ReleaseChannel.BETA)).releaseOf("0.9.0", ReleaseChannel.STABLE))
    }

    @Test
    fun anotherVersionsNotesNeverShow() {
        assertNull(listOf(release("v0.8.0-alpha", ReleaseChannel.ALPHA, minor = 8)).releaseOf("0.9.0", ReleaseChannel.ALPHA))
    }

    @Test
    fun notesReadAsHeadingsAndChangesWithoutTheirLinks() {
        val notes =
            """
            ### TV
            * [09b75e0](https://github.com/o/r/commit/09b75e0684): First-run setup on the TV ([#712](https://github.com/o/r/pull/712))

            ### Shared
            * [0502f72](https://github.com/o/r/commit/0502f72b3d): Keep [list](https://x) changes through an outage

            Built from commit 13e18ccb0a (version code 9).
            """.trimIndent()

        assertEquals(
            listOf(
                TextBlock.Heading("TV"),
                TextBlock.Bullet("First-run setup on the TV"),
                TextBlock.Heading("TV and phone"),
                TextBlock.Bullet("Keep list changes through an outage"),
            ),
            noteBlocks(notes),
        )
    }

    @Test
    fun notesWrittenByHandKeepTheirText() {
        assertEquals(listOf(TextBlock.Paragraph("First beta."), TextBlock.Bullet("Faster")), noteBlocks("First beta.\r\n\r\n- Faster"))
    }

    @Test
    fun theDeviceIsNamedByItsMakerOnce() {
        assertEquals("Amazon AFTKA", deviceName("Amazon", "AFTKA"))
        assertEquals("Google TV Streamer", deviceName("Google", "Google TV Streamer"))
        assertEquals("NVIDIA SHIELD", deviceName("nvidia", "NVIDIA SHIELD"))
        assertEquals("Unknown", deviceName("", "Unknown"))
    }

    private fun release(
        tag: String,
        channel: ReleaseChannel,
        minor: Int = 9,
    ) = AppRelease(tag, channel, ReleaseVersion(0, minor, 0), "https://x/a.apk", 1, null, "", "")
}
