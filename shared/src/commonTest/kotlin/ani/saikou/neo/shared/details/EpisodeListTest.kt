package ani.saikou.neo.shared.details

import ani.saikou.neo.shared.catalogue.AirDate
import ani.saikou.neo.shared.catalogue.AniZipEpisode
import ani.saikou.neo.shared.catalogue.AniZipEpisodes
import ani.saikou.neo.shared.catalogue.AniZipExtra
import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.catalogue.AnimeDetails
import ani.saikou.neo.shared.catalogue.AnimeTitle
import ani.saikou.neo.shared.catalogue.EpisodeKind
import ani.saikou.neo.shared.catalogue.NextEpisode
import ani.saikou.neo.shared.home.WatchProgress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

class EpisodeListTest {
    private val rebirth = AniZipEpisode(1, "Rebirth", "A notebook falls.", "https://img.test/1.jpg", AirDate(2006, 10, 4), 23)
    private val aniZip = AniZipEpisodes(listOf(rebirth), listOf(AniZipExtra("Special", 25)))
    private val today = AirDate(2026, 10, 26)

    @Test
    fun theCountComesFromAniListAndAniZipFillsInWhatItKnows() {
        val list = episodeList(details(episodes = 37), aniZip, today)

        assertEquals(37, list.count)
        assertFalse(list.countSoFar)
        assertEquals(rebirth, list.episodes.first())
        assertEquals(37, list.episodes.last().number)
        assertNull(list.episodes.last().title)
    }

    @Test
    fun aShowStillAiringCountsTheEpisodesOutSoFar() {
        val list = episodeList(details(episodes = null, next = 5), aniZip, today)

        assertEquals(4, list.count)
        assertTrue(list.countSoFar)
    }

    @Test
    fun withoutAnyCountFromAniListAniZipsEpisodesCount() {
        assertEquals(1, episodeList(details(episodes = null), aniZip, today).count)
    }

    @Test
    fun withoutAniZipEpisodesAreJustNumbers() {
        val list = episodeList(details(episodes = 201), null, today)

        assertEquals(201, list.episodes.size)
        assertTrue(list.episodes.all { it.title == null && it.airDate == null })
    }

    // Steel Ball Run's first episode, out at 08:00 UTC on 25 Sep 2026.
    @Test
    fun withoutAniZipEpisodesTakeTheirDatesAndLengthFromAniList() {
        val list = episodeList(details(episodes = 11, schedule = mapOf(1 to 1790323200L), minutes = 23), null, today)

        assertEquals(AirDate(2026, 9, 25), list.episodes[0].airDate)
        assertEquals(23, list.episodes[0].minutes)
        assertNull(list.episodes[1].airDate)
    }

    @Test
    fun aniListsDatesAreTheDayOnTheViewersClock() {
        val show = details(episodes = 11, schedule = mapOf(1 to 1790323200L))
        val elevenHoursAhead = 11 * 3600
        val tenHoursBehind = -10 * 3600

        assertEquals(AirDate(2026, 9, 25), episodeList(show, null, today, zoneOffsetSeconds = elevenHoursAhead).episodes[0].airDate)
        assertEquals(AirDate(2026, 9, 24), episodeList(show, null, today, zoneOffsetSeconds = tenHoursBehind).episodes[0].airDate)
    }

    @Test
    fun aniZipsDetailsComeBeforeAniLists() {
        val list = episodeList(details(episodes = 37, minutes = 30), aniZip, today)

        assertEquals(rebirth, list.episodes[0])
    }

    // AniZip's dates can run days behind, so AniList's airing schedule gives the date where it has one (#599).
    @Test
    fun aniListsScheduleGivesTheDateOverAniZips() {
        val list = episodeList(details(episodes = 37, schedule = mapOf(1 to 1790323200L), minutes = 30), aniZip, today)

        assertEquals(rebirth.copy(airDate = AirDate(2026, 9, 25)), list.episodes[0])
    }

    // AniList, the aired count and the Schedule have episode 10 out on 29 Nov and 11 on 6 Dec. AniZip is 5 days behind.
    @Test
    fun whereTheSourcesDisagreeTheDatesAndWhatsOutFollowAniList() {
        val schedule = mapOf(10 to 1795964400L, 11 to 1796569200L)
        val behind = airing(*Array(9) { AirDate(2026, 10, 1) }, AirDate(2026, 12, 4), AirDate(2026, 12, 11))
        val list = episodeList(details(episodes = 12, next = 11, schedule = schedule), behind, AirDate(2026, 12, 1))

        assertEquals(AirDate(2026, 11, 29), list.episodes[9].airDate)
        assertEquals(AirDate(2026, 12, 6), list.episodes[10].airDate)
        assertFalse(list.isUpcoming(10))
        assertTrue(list.isUpcoming(11))
        assertTrue(list.isUpcoming(12))
    }

    // Episode 10 is out by AniList's count though AniZip, with no schedule for it, dates it after today.
    @Test
    fun anEpisodeAniListHasOutIsNeverUpcoming() {
        val behind = airing(*Array(9) { AirDate(2026, 10, 1) }, AirDate(2026, 12, 4))
        val list = episodeList(details(episodes = 12, next = 11), behind, AirDate(2026, 12, 1))

        assertFalse(list.isUpcoming(10))
        assertTrue(list.isUpcoming(11))
    }

    @Test
    fun withoutAniListsNextEpisodeOnlyThoseAfterTodayAreUpcoming() {
        val list = episodeList(details(episodes = 3), airing(AirDate(2026, 10, 19), today, AirDate(2026, 11, 2)), today)

        assertFalse(list.isUpcoming(2))
        assertTrue(list.isUpcoming(3))
    }

    @Test
    fun aFilmAniZipDoesNotKnowShowsItsLengthAndReleaseFromAniList() {
        val film = details(episodes = 1, format = "MOVIE", minutes = 108, start = AirDate(2026, 1, 30))

        val list = episodeList(film, null, today)

        assertEquals(AniZipEpisode(1, null, null, null, AirDate(2026, 1, 30), 108), list.episodes.single())
    }

    @Test
    fun aFilmShowsItsExtras() {
        val list = episodeList(details(episodes = 1, format = "MOVIE"), aniZip, today)

        assertTrue(list.film)
        assertEquals(listOf(AniZipExtra("Special", 25)), list.extras)
    }

    // A series' specials are mostly interviews and recaps, so only films list them.
    @Test
    fun aSeriesLeavesItsSpecialsOut() {
        assertEquals(emptyList(), episodeList(details(episodes = 37), aniZip, today).extras)
    }

    @Test
    fun episodesAfterTodayHaveNotAired() {
        val list = episodeList(details(episodes = 12), airing(AirDate(2026, 10, 12), AirDate(2026, 10, 19), AirDate(2026, 11, 2)), today)

        assertEquals(12, list.count)
        assertEquals(11, list.aired)
    }

    @Test
    fun anEpisodeOutTodayHasAired() {
        assertEquals(2, episodeList(details(episodes = 2), airing(AirDate(2026, 10, 19), today), today).aired)
    }

    @Test
    fun episodesWithoutAnAirDateCountAsAired() {
        assertEquals(37, episodeList(details(episodes = 37), aniZip, today).aired)
        assertEquals(201, episodeList(details(episodes = 201), null, today).aired)
    }

    // AniZip may only know the first few episodes, so AniList's next episode marks where the unaired ones start.
    @Test
    fun aniListsNextEpisodeHasNotAiredNorHaveTheOnesAfterIt() {
        val list = episodeList(details(episodes = 12, next = 5), airing(AirDate(2026, 10, 5)), today)

        assertEquals(12, list.count)
        assertEquals(4, list.aired)
    }

    // AniZip dated episode 5 a day after AniList said it was out.
    @Test
    fun aniListsNextEpisodeOutweighsAniZipsDates() {
        val list = episodeList(details(episodes = null, next = 6), airing(*Array(5) { AirDate(2026, 10, 27) }), today)

        assertEquals(5, list.count)
        assertEquals(5, list.aired)
    }

    @Test
    fun aShowWithNothingLeftToAirHasAiredEveryEpisode() {
        val list = episodeList(details(episodes = 2), airing(AirDate(2006, 10, 4), AirDate(2006, 10, 11)), today)

        assertEquals(list.count, list.aired)
    }

    @Test
    fun upcomingEpisodesCanBeLeftOut() {
        val list = episodeList(details(episodes = 12, next = 5), airing(AirDate(2026, 10, 5)), today, showUpcoming = false)

        assertEquals(listOf(1, 2, 3, 4), list.episodes.map { it.number })
        // The line over the list still says how many there are and how many are out.
        assertEquals(12, list.count)
        assertEquals(4, list.aired)
    }

    @Test
    fun aShowWithNothingOutHasNoEpisodesTabWhenUpcomingOnesAreLeftOut() {
        val show = details(episodes = 12, next = 1)
        val list = episodeList(show, null, today, showUpcoming = false)

        assertEquals(emptyList(), list.episodes)
        assertFalse(DetailsSection.EPISODES in DetailsState.Loaded(show, episodes = list).sections)
    }

    @Test
    fun aShowOfUpTo100EpisodesSplitsIntoRangesOfTwelve() {
        assertEquals(emptyList(), episodeRanges(12))
        assertEquals(listOf(1..12, 13..22), episodeRanges(22))
        // A few left over join the last range.
        assertEquals(listOf(1..12, 13..26), episodeRanges(26))
        assertEquals(85..100, episodeRanges(100).last())
    }

    @Test
    fun longSeriesSplitIntoRangesOfFifty() {
        assertEquals(listOf(1..50, 51..100, 101..150, 151..201), episodeRanges(201))
        // Enough left over for a range of their own.
        assertEquals(listOf(1..50, 51..101), episodeRanges(101))
        assertEquals(listOf(1..50, 51..100, 101..125), episodeRanges(125))
    }

    @Test
    fun anEpisodeWatchedToTheEndIsWatched() = assertEquals(EpisodeMark.Watched, WatchProgress(7, 24.minutes, 24.minutes, null).markFor(7))

    @Test
    fun episodesBeforeTheOneInProgressAreWatched() {
        val progress = WatchProgress(7, 12.minutes, 24.minutes, null)

        assertEquals(EpisodeMark.Watched, progress.markFor(6))
        assertEquals(EpisodeMark.InProgress(progress), progress.markFor(7))
        assertNull(progress.markFor(8))
    }

    @Test
    fun theNextToWatchIsTheOneInProgressOrElseTheFirst() {
        val list = episodeList(details(episodes = 12), null, today)

        assertEquals(7, list.nextToWatch(WatchProgress(7, 12.minutes, 24.minutes, null)))
        assertEquals(1, list.nextToWatch(null))
        // One that isn't listed, such as an upcoming one left out, starts at the first.
        assertEquals(1, list.nextToWatch(WatchProgress(20, 12.minutes, 24.minutes, null)))
    }

    @Test
    fun anEpisodeWatchedToTheEndMovesTheNextToWatchOn() {
        val list = episodeList(details(episodes = 12), null, today)

        assertEquals(8, list.nextToWatch(WatchProgress(7, 24.minutes, 24.minutes, null)))
        // After the last, the show starts again from the first.
        assertEquals(1, list.nextToWatch(WatchProgress(12, 24.minutes, 24.minutes, null)))
    }

    @Test
    fun theDrawerSaysWhatsPlayingAheadOfAllElse() {
        val progress = WatchProgress(7, 12.minutes, 24.minutes, null)
        val list = episodeList(details(episodes = 12), null, today).copy(kinds = mapOf(5 to EpisodeKind.Filler))

        assertEquals(EpisodeLine.Playing, list.lineFor(5, playing = 5, progress))
        assertEquals(EpisodeLine.Playing, list.lineFor(7, playing = 7, progress))
    }

    @Test
    fun theDrawerMarksEpisodesAsTheListDoes() {
        val progress = WatchProgress(7, 12.minutes, 24.minutes, null)
        val kinds = mapOf(5 to EpisodeKind.Filler, 8 to EpisodeKind.Filler, 9 to EpisodeKind.Recap)
        val list = episodeList(details(episodes = 12), null, today).copy(kinds = kinds)

        // Filler that's been watched says so, as it does in the list.
        assertEquals(EpisodeLine.Marked(EpisodeMark.Watched), list.lineFor(5, playing = 10, progress))
        assertEquals(EpisodeLine.Marked(EpisodeMark.InProgress(progress)), list.lineFor(7, playing = 10, progress))
        assertEquals(EpisodeLine.Kind(EpisodeKind.Filler), list.lineFor(8, playing = 10, progress))
        assertEquals(EpisodeLine.Kind(EpisodeKind.Recap), list.lineFor(9, playing = 10, progress))
        assertEquals(EpisodeLine.Plain, list.lineFor(11, playing = 10, progress))
        assertEquals(EpisodeLine.Plain, list.lineFor(11, playing = 10, progress = null))
    }

    @Test
    fun aShowWithOneEpisodeHasNothingToSwitchTo() {
        assertTrue(episodeList(details(episodes = 2), null, today).canSwitch)
        assertFalse(episodeList(details(episodes = 1), null, today).canSwitch)
        assertFalse(episodeList(details(episodes = 1, format = "MOVIE"), null, today).canSwitch)
    }

    @Test
    fun episodesHaveATabWhenThereAreAny() {
        assertTrue(DetailsSection.EPISODES in DetailsState.Loaded(details(episodes = 12)).sections)
        assertFalse(DetailsSection.EPISODES in DetailsState.Loaded(details(episodes = null)).sections)
    }

    private fun airing(vararg dates: AirDate) =
        AniZipEpisodes(dates.mapIndexed { index, date -> AniZipEpisode(index + 1, null, null, null, date, 24) }, emptyList())

    @Test
    fun aShowInSeveralSeasonsGetsOneGroupForEach() {
        val list = seasonal(1 to 1, 2 to 1, 3 to 2, 4 to 2, 5 to 3)

        assertEquals(
            listOf(EpisodeGroup(1..2, season = 1), EpisodeGroup(3..4, season = 2), EpisodeGroup(5..5, season = 3)),
            episodeGroups(list),
        )
    }

    @Test
    fun anEpisodeWithNoSeasonJoinsTheOneBeforeIt() {
        val list = seasonal(1 to 1, 2 to null, 3 to 2, 4 to 0)

        assertEquals(listOf(EpisodeGroup(1..2, season = 1), EpisodeGroup(3..4, season = 2)), episodeGroups(list))
    }

    @Test
    fun aShowInOneSeasonKeepsItsRanges() {
        val list = seasonal(*Array(22) { it + 1 to 1 })

        assertEquals(listOf(EpisodeGroup(1..12, season = null), EpisodeGroup(13..22, season = null)), episodeGroups(list))
    }

    @Test
    fun aShortShowInOneSeasonHasNoGroups() {
        assertEquals(emptyList(), episodeGroups(seasonal(1 to 1, 2 to 1)))
    }

    private fun seasonal(vararg seasons: Pair<Int, Int?>): EpisodeList {
        val episodes = seasons.map { (number, season) -> AniZipEpisode(number, null, null, null, null, null, season) }
        return EpisodeList(episodes.size, false, false, episodes, emptyList())
    }

    private fun details(
        episodes: Int?,
        next: Int? = null,
        format: String = "TV",
        schedule: Map<Int, Long> = emptyMap(),
        minutes: Int? = null,
        start: AirDate? = null,
    ) = AnimeDetails(
        card = AnimeCard(1535, AnimeTitle("Death Note", null, null), null, null, null, format, episodes, null, null, null),
        description = null,
        status = null,
        episodeMinutes = minutes,
        genres = emptyList(),
        studios = emptyList(),
        nextEpisode = next?.let { NextEpisode(it, 0) },
        startDate = start,
        airingAt = schedule,
    )
}
