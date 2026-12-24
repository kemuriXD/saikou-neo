package ani.saikou.neo.shared.discord.status

import kotlin.test.Test
import kotlin.test.assertEquals

class DiscordNowPlayingTest {
    private val text =
        DiscordStatusText(
            "Saikou Neo",
            "logo",
            "Watching anime",
            { n, t -> "Episode $n of $t" },
            "View on AniList",
            "Watch on Saikou Neo",
            { episode, title -> "$episode · $title" },
        )
    private val episode5 = DiscordWatching("Frieren", 5, 28, "cover", 154587, positionMillis = 0, durationMillis = 1_440_000)

    private class Setup {
        var now = 1_000_000L
        var settings = DiscordStatusSettings()
        val sent = mutableListOf<String>()
        val shown = mutableListOf<DiscordActivity>()
    }

    private val s = Setup()
    private val player = Any()
    private val nowPlaying =
        DiscordNowPlaying(
            show = {
                s.sent += "show ${it.state}"
                s.shown += it
            },
            clear = { s.sent += "clear" },
            settings = { s.settings },
            text = text,
            nowMillis = { s.now },
        )

    // The player moved on [ms] in [ms] of real time, as it does while it plays.
    private fun played(ms: Long) = episode5.copy(positionMillis = ms).also { s.now += ms }

    @Test
    fun watchingShowsTheEpisode() {
        nowPlaying.watching(player, episode5)

        assertEquals(listOf("show Episode 5 of 28"), s.sent)
        assertEquals(discordActivity(episode5, DiscordStatusSettings(), text, 1_000_000), s.shown.single())
    }

    @Test
    fun theSameEpisodePlayingOnIsNotSentAgain() {
        nowPlaying.watching(player, episode5)

        nowPlaying.watching(player, played(5_000))
        nowPlaying.watching(player, played(60_000))

        assertEquals(listOf("show Episode 5 of 28"), s.sent)
    }

    @Test
    fun anotherEpisodeIsSentStraightAway() {
        nowPlaying.watching(player, episode5)

        nowPlaying.watching(player, episode5.copy(episode = 6))

        assertEquals(listOf("show Episode 5 of 28", "show Episode 6 of 28"), s.sent)
    }

    @Test
    fun aSeekMovesTheTimer() {
        nowPlaying.watching(player, episode5)
        s.now += 20_000

        nowPlaying.watching(player, episode5.copy(positionMillis = 600_000))

        assertEquals(2, s.shown.size)
        assertEquals(1_020_000L - 600_000, s.shown.last().startMillis)
    }

    @Test
    fun aSmallJumpLeavesTheTimer() {
        nowPlaying.watching(player, episode5)
        s.now += 20_000

        nowPlaying.watching(player, episode5.copy(positionMillis = 30_000))

        assertEquals(1, s.shown.size)
    }

    @Test
    fun theTimerMovesAtMostEveryFifteenSeconds() {
        nowPlaying.watching(player, episode5)
        s.now += 20_000
        nowPlaying.watching(player, episode5.copy(positionMillis = 300_000))
        s.now += 5_000

        // Too soon after the last one: it waits for a later check.
        nowPlaying.watching(player, episode5.copy(positionMillis = 900_000))
        s.now += 10_000
        nowPlaying.watching(player, episode5.copy(positionMillis = 910_000))

        assertEquals(listOf(1_000_000L, 1_020_000L - 300_000, 1_035_000L - 910_000), s.shown.map { it.startMillis })
    }

    @Test
    fun newSettingsAreSentStraightAway() {
        nowPlaying.watching(player, episode5)
        s.settings = DiscordStatusSettings(title = false)

        nowPlaying.watching(player, played(5_000))

        assertEquals("Watching anime", s.shown.last().details)
    }

    @Test
    fun theNamePickedOnThePhoneIsSentStraightAway() {
        nowPlaying.watching(player, episode5)
        assertEquals("Saikou Neo", s.shown.last().name)
        s.settings = DiscordStatusSettings(showAsName = true)

        nowPlaying.watching(player, played(5_000))

        assertEquals("Frieren", s.shown.last().name)
    }

    @Test
    fun nothingOnScreenClearsStraightAway() {
        nowPlaying.watching(player, episode5)

        nowPlaying.watching(player, null)

        assertEquals(listOf("show Episode 5 of 28", "clear"), s.sent)
    }

    @Test
    fun playingAgainAfterAClearShowsAgain() {
        nowPlaying.watching(player, episode5)
        nowPlaying.watching(player, null)

        nowPlaying.watching(player, episode5)

        assertEquals(listOf("show Episode 5 of 28", "clear", "show Episode 5 of 28"), s.sent)
    }

    @Test
    fun nothingWasShownSoNothingIsCleared() {
        nowPlaying.watching(player, null)

        assertEquals(emptyList(), s.sent)
    }

    @Test
    fun anOlderPlayerLeavingDoesNotClearTheNextEpisode() {
        val next = Any()
        nowPlaying.watching(player, episode5)
        nowPlaying.watching(next, episode5.copy(episode = 6))

        nowPlaying.watching(player, null)

        assertEquals(listOf("show Episode 5 of 28", "show Episode 6 of 28"), s.sent)
    }

    @Test
    fun theLengthOnceKnownShowsTheTimeLeft() {
        nowPlaying.watching(player, episode5.copy(durationMillis = null))

        nowPlaying.watching(player, played(5_000))

        assertEquals(listOf(null, 1_000_000L + 1_440_000), s.shown.map { it.endMillis })
    }
}
