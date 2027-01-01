package ani.saikou.neo.tv.details

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertTopPositionInRootIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import ani.saikou.neo.shared.account.ListButtonState
import ani.saikou.neo.shared.account.ListStatus
import ani.saikou.neo.shared.account.ListedProgress
import ani.saikou.neo.shared.catalogue.AirDate
import ani.saikou.neo.shared.catalogue.AniZipEpisode
import ani.saikou.neo.shared.catalogue.AniZipEpisodes
import ani.saikou.neo.shared.catalogue.AniZipExtra
import ani.saikou.neo.shared.catalogue.EpisodeKind
import ani.saikou.neo.shared.catalogue.NextEpisode
import ani.saikou.neo.shared.catalogue.ShowCharacter
import ani.saikou.neo.shared.details.AniListWatched
import ani.saikou.neo.shared.details.DetailsSection
import ani.saikou.neo.shared.details.DetailsState
import ani.saikou.neo.shared.details.PlaysFrom
import ani.saikou.neo.shared.details.Ratings
import ani.saikou.neo.shared.details.episodeList
import ani.saikou.neo.shared.home.WatchProgress
import ani.saikou.neo.shared.playback.FoundServer
import ani.saikou.neo.shared.playback.PlayRequest
import ani.saikou.neo.shared.playback.PlayServer
import ani.saikou.neo.shared.playback.ServerEdition
import ani.saikou.neo.shared.playback.ServersState
import ani.saikou.neo.shared.playback.SourceAnswer
import ani.saikou.neo.shared.playback.SourceServers
import ani.saikou.neo.shared.settings.SubOrDub
import ani.saikou.neo.shared.sources.InstalledSource
import ani.saikou.neo.tv.NeoNavigation
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.home.HomeScreen
import ani.saikou.neo.tv.home.card
import ani.saikou.neo.tv.home.loaded
import ani.saikou.neo.tv.theme.NeoColors
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.SAVED_SIGN_TAG
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.time.Duration.Companion.minutes

/** The overview, the main buttons and the episodes. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DetailsScreenTest : DetailsScreenTestBase() {
    // #319: a show AniList sent before, shown because it failed, says so at the top right.
    @Test
    fun aSavedShowSaysSo() {
        show(DetailsState.Loaded(details, saved = true))

        compose.onNodeWithTag(SAVED_SIGN_TAG).assertIsDisplayed()
        compose.onNodeWithText("Backup copy", useUnmergedTree = true).assertExists()
    }

    @Test
    fun aFreshShowHasNoSavedSign() {
        show(DetailsState.Loaded(details))

        compose.onNodeWithTag(SAVED_SIGN_TAG).assertDoesNotExist()
    }

    @Test
    fun theTopSaysWhatTheAnimeIs() {
        show(DetailsState.Loaded(details))

        compose.onNodeWithText("Show 7").assertExists()
        compose.onNodeWithTag(DETAILS_META_TAG).assertTextEquals("★ 8.5 · TV · Fall 2026 · 12 episodes · Airing")
        compose.onNodeWithTag(DETAILS_STORY_TAG).assert(hasText("Maomao returns to the pleasure district.", substring = true))
    }

    // A fact never breaks across two lines: the line runs on past the block instead.
    @Test
    fun theFactsAtTheTopStayOnOneLine() {
        val long = details.copy(card = details.card.copy(format = "TV_SHORT", episodes = 1_200), status = "NOT_YET_RELEASED")
        show(DetailsState.Loaded(long))

        val line = compose.onNodeWithTag(DETAILS_META_TAG).getUnclippedBoundsInRoot()
        assertTrue(line.bottom - line.top <= 20.dp)
    }

    @Test
    fun theTopHasRoomForTheNewestEpisodeYourPlaceAndWhatItPlaysOn() {
        val now = System.currentTimeMillis() / 1000
        val airing = details.copy(nextEpisode = NextEpisode(8, now + 5 * 86_400), airingAt = mapOf(7 to now - 86_400))
        val state =
            DetailsState.Loaded(
                airing,
                aniList = AniListWatched(1, 6),
                playsFrom = PlaysFrom("Demo source", "Server 1"),
            )
        compose.setContent { NeoTheme { DetailsScreen(state, list = ListButtonState.Shown(ListStatus.WATCHING, 12)) } }

        compose.onNodeWithText("Episode 7 out now").assertIsDisplayed()
        compose.onNodeWithText("Episode 8: ", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Watching · 6 of 12").assertIsDisplayed()
        compose.onNodeWithText("Demo source · Server 1").assertIsDisplayed()
    }

    // Signed out, never played and with nothing known about its episodes, there's nothing to say, so no empty boxes.
    @Test
    fun theTopLeavesOutTheTilesItHasNothingFor() {
        show(DetailsState.Loaded(details.copy(card = details.card.copy(episodes = null))))

        compose.onNodeWithTag(DETAILS_TILES_TAG).assertDoesNotExist()
        compose.onNodeWithTag(DETAILS_CHARACTERS_TAG).assertDoesNotExist()
    }

    @Test
    fun theTopShowsWhosInIt() {
        val characters = listOf(ShowCharacter(1, "Io", null, main = true), ShowCharacter(2, "The Boy", null, main = false))
        show(DetailsState.Loaded(details.copy(characters = characters)))

        compose.onNodeWithText("Characters").assertIsDisplayed()
        compose.onNodeWithText("Io").assertIsDisplayed()
        compose.onNodeWithText("Supporting").assertIsDisplayed()
    }

    @Test
    fun theOverviewHasASynopsisPreviewAndTheFacts() {
        val sourced = details.copy(source = "LIGHT_NOVEL", startDate = AirDate(2026, 10, 4))
        show(DetailsState.Loaded(sourced))

        compose.onNodeWithTag(DETAILS_OVERVIEW_TAB_TAG).assertIsSelected()
        press(Key.DirectionDown)
        compose.onNodeWithTag(DETAILS_SYNOPSIS_TAG).assertIsDisplayed()
        compose.onNodeWithTag(factTag(R.string.details_fact_studio)).assert(hasText("OLM"))
        compose.onNodeWithTag(factTag(R.string.details_fact_adapted)).assert(hasText("Light novel"))
        compose.onNodeWithTag(factTag(R.string.details_fact_started)).assert(hasText("October 4, 2026"))
        compose.onNodeWithTag(factTag(R.string.details_fact_length)).assert(hasText("24 min"))
        compose.onNodeWithText("Mystery").assertIsDisplayed()
        // AniList's score is there before the other sites answer.
        compose.onNodeWithTag(ratingTag("AniList"), useUnmergedTree = true).assertContentDescriptionEquals("AniList 8.5")
        // The editors' note waits for the reader.
        compose.onNodeWithText("Streamed early.").assertDoesNotExist()
    }

    // The heading and the text line up with everything else, and the box focus draws sits out from them.
    @Test
    fun theSynopsisHasAHeading() {
        show(DetailsState.Loaded(details))
        press(Key.DirectionDown)

        val heading = compose.onNodeWithText("About").assertLeftPositionInRootIsEqualTo(112.dp).getUnclippedBoundsInRoot()
        val synopsis = compose.onNodeWithTag(DETAILS_SYNOPSIS_TAG).getUnclippedBoundsInRoot()
        assertTrue(synopsis.left < heading.left)
        assertTrue(heading.bottom <= synopsis.top)
    }

    // #765: a preview cut where AniList's own "..." ends a line gets no second ellipsis. One cut mid-text still does.
    @Test
    fun aPreviewThatStopsOnAnEllipsisGetsNoOther() {
        show(DetailsState.Loaded(details.copy(description = "One...<br>Two...<br>Into traffic...<br>Four.")))
        assertFalse(previewLayout("Into traffic...").isLineEllipsized(2))
    }

    @Test
    fun aPreviewCutMidTextEndsInAnEllipsis() {
        show(DetailsState.Loaded(details.copy(description = "One.<br>Two.<br>Into traffic.<br>Four.")))
        assertEquals("One.\nTwo.\nInto traffic…", previewLayout("Into traffic").layoutInput.text.text)
    }

    @Test
    fun aLongSynopsisIsCutWhereItsThirdLineEnds() {
        val words = (1..120).joinToString(" ") { "word$it" }
        show(DetailsState.Loaded(details.copy(description = "One.<br>$words")))
        val shown = previewLayout("word1 ").layoutInput.text.text
        // Only what fits on the three lines, not the whole synopsis with an ellipsis on the end.
        assertFalse(shown, "word120" in shown)
        assertTrue(shown, shown.endsWith("…"))
    }

    @Test
    fun aPreviewCutBeforeAWordJoinedToAnEllipsisGetsOneEllipsis() {
        // AniList's "traffic...he" is one word, and too long to fit on the last line.
        val joined = "traffic...he" + "x".repeat(200)
        show(DetailsState.Loaded(details.copy(description = "One.<br>Two.<br>Into oncoming $joined")))
        val shown = previewLayout("Into oncoming").layoutInput.text.text
        assertFalse(shown, "...…" in shown)
        assertTrue(shown, shown.endsWith("…"))
    }

    private fun previewLayout(text: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        val laidOut =
            compose
                .onNode(hasText(text, substring = true) and hasAnyAncestor(hasTestTag(DETAILS_SYNOPSIS_TAG)), useUnmergedTree = true)
                .fetchSemanticsNode()
                .config[SemanticsActions.GetTextLayoutResult]
                .action!!
                .invoke(layouts)
        assertTrue(laidOut)
        return layouts.single()
    }

    @Test
    fun downMovesToTheSynopsisAndBringsTheOverviewUp() {
        show(DetailsState.Loaded(details))

        press(Key.DirectionDown)
        press(Key.DirectionDown)

        compose.onNodeWithTag(DETAILS_SYNOPSIS_TAG).assertIsFocused()
        compose.onNodeWithTag(DETAILS_OVERVIEW_TAB_TAG).assertTopPositionInRootIsEqualTo(84.dp)
        // A small header stays at the top.
        compose.onNodeWithTag(DETAILS_HEADER_TAG).assertTopPositionInRootIsEqualTo(25.dp).assertHeightIsEqualTo(46.dp)
        // The facts below the synopsis come into view with it.
        compose.onNodeWithText("OLM").assertIsDisplayed()
    }

    // Lifted, the tabs sit up and to the right of the synopsis. Sideways from a section never jumps up to them.
    @Test
    fun sidewaysFromTheSynopsisStaysOnIt() {
        show(DetailsState.Loaded(everything))
        press(Key.DirectionDown)
        press(Key.DirectionDown)

        press(Key.DirectionRight)
        compose.onNodeWithTag(DETAILS_SYNOPSIS_TAG).assertIsFocused()
        press(Key.DirectionLeft)
        compose.onNodeWithTag(DETAILS_SYNOPSIS_TAG).assertIsFocused()
    }

    // Down straight after moving to a tab never lands in the section it's leaving, which would then vanish.
    @Test
    fun quickDownAfterMovingTabsDoesNotLoseFocus() {
        show(DetailsState.Loaded(franchise))
        press(Key.DirectionDown)

        pressQuickly(listOf(Key.DirectionRight, Key.DirectionRight, Key.DirectionDown))
        compose.waitForIdle()

        compose.onNodeWithTag(detailsTabTag(DetailsSection.WATCH_ORDER)).assertIsSelected()
        assertTrue(focusedTag() in setOf(detailsTabTag(DetailsSection.WATCH_ORDER), watchOrderTag(9)))
    }

    // Down straight after the Episodes tab goes towards its episodes, not back to the Overview.
    @Test
    fun quickDownAfterTheEpisodesTabStaysWithTheEpisodes() {
        show(DetailsState.Loaded(details, episodes = episodeList(details, deathNote, today)))

        pressQuickly(listOf(Key.DirectionDown, Key.DirectionRight, Key.DirectionDown, Key.DirectionDown))
        compose.waitForIdle()

        compose.onNodeWithTag(detailsTabTag(DetailsSection.EPISODES)).assertIsSelected()
        compose.onNodeWithTag(DETAILS_SYNOPSIS_TAG).assertDoesNotExist()
    }

    @Test
    fun upBringsTheTopBack() {
        show(DetailsState.Loaded(details))

        press(Key.DirectionDown)
        press(Key.DirectionDown)
        press(Key.DirectionUp)
        // The tabs are part of the lifted page, so the way up to the top goes past them.
        compose.onNodeWithTag(DETAILS_OVERVIEW_TAB_TAG).assertIsFocused().assertTopPositionInRootIsEqualTo(84.dp)
        press(Key.DirectionUp)

        compose.onNodeWithTag(DETAILS_MAIN_BUTTON_TAG).assertIsFocused()
        compose.onNodeWithTag(DETAILS_OVERVIEW_TAB_TAG).assertTopPositionInRootIsEqualTo(318.dp)
        compose.onNodeWithTag(DETAILS_COMPACT_TITLE_TAG).assertDoesNotExist()
    }

    @Test
    fun theFocusedSynopsisCastsAShadowAroundItsBorderButNotInsideIt() {
        show(DetailsState.Loaded(details))
        press(Key.DirectionDown)
        press(Key.DirectionDown)

        // Robolectric doesn't always redraw the window on its own before a capture.
        compose.runOnUiThread {
            compose.activity.window.decorView
                .invalidate()
        }
        compose.waitForIdle()
        val screen = compose.onRoot().captureToImage().toPixelMap()
        val box = compose.onNodeWithTag(DETAILS_SYNOPSIS_TAG).getUnclippedBoundsInRoot()
        val density = compose.density.density

        fun brightness(y: Dp) = screen[(300 * density).toInt(), (y.value * density).toInt()].red
        // The page's shading only changes from left to right, so these are all over the same page colour.
        val page = brightness(box.top - 40.dp)
        assertEquals("inside, in the padding above the text", page, brightness(box.top + 7.dp), 0.01f)
        assertTrue("just outside the border", brightness(box.top - 6.dp) < page - 0.003f)
    }

    @Test
    fun selectingTheSynopsisOpensTheWholeOfIt() {
        show(DetailsState.Loaded(details))

        press(Key.DirectionDown)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)

        compose.onNodeWithTag(DETAILS_READER_TAG).assertIsFocused()
        // The preview stays underneath, so look for the story inside the reader.
        compose
            .onNode(
                hasText("One day, she senses an anomaly.") and
                    hasAnyAncestor(hasTestTag(DETAILS_READER_TAG)),
            ).assertExists()
        compose.onNodeWithText("Streamed early.").assertExists()
        compose.onNodeWithText("Source: Crunchyroll").assertExists()
    }

    @Test
    fun theNoteLabelSitsAGapAboveTheNote() {
        show(DetailsState.Loaded(details))

        press(Key.DirectionDown)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        compose.waitForIdle()

        val label = compose.onNodeWithText("Note").getUnclippedBoundsInRoot()
        val note = compose.onNodeWithText("Streamed early.").getUnclippedBoundsInRoot()
        assertEquals(4.dp, note.top - label.bottom)
        assertEquals(18.dp, label.bottom - label.top)
    }

    @Test
    fun backClosesTheReaderAndReturnsToTheSynopsis() {
        showFromHome(DetailsState.Loaded(details))

        press(Key.DirectionDown)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        back()

        compose.onNodeWithTag(DETAILS_READER_TAG).assertDoesNotExist()
        compose.onNodeWithTag(DETAILS_SYNOPSIS_TAG).assertIsFocused()
        // Focus turns the muted text paper. It once had focus but drew unfocused, as it missed the focus event.
        val preview = compose.onNodeWithTag(DETAILS_SYNOPSIS_TAG).captureToImage().toPixelMap()
        val paper = NeoColors().paper
        val brightest = (0 until preview.width).flatMap { x -> (0 until preview.height).map { y -> preview[x, y].red } }.max()
        assertEquals(paper.red, brightest, 0.02f)
    }

    @Test
    fun leavesOutWhatAniListDoesNotKnow() {
        val bare = card(7).copy(format = null, episodes = null, season = null, averageScore = null)
        show(DetailsState.Loaded(details.copy(card = bare, genres = emptyList(), studios = emptyList(), description = null)))

        compose.onNodeWithTag(DETAILS_META_TAG).assertTextEquals("2026 · Airing")
        compose.onNodeWithTag(DETAILS_STORY_TAG).assertDoesNotExist()
        compose.onNodeWithTag(DETAILS_SYNOPSIS_TAG).assertDoesNotExist()
        compose.onNodeWithTag(DETAILS_RATINGS_TAG).assertDoesNotExist()
    }

    @Test
    fun eachSiteShowsItsLogoAndItsRatingOutOfTen() {
        show(DetailsState.Loaded(details, ratings = Ratings(aniList = 84, mal = 86, imdb = 89)))

        compose.onNodeWithTag(ratingTag("AniList"), useUnmergedTree = true).assertContentDescriptionEquals("AniList 8.4")
        compose.onNodeWithTag(ratingTag("MyAnimeList"), useUnmergedTree = true).assertContentDescriptionEquals("MyAnimeList 8.6")
        compose.onNodeWithTag(ratingTag("IMDb"), useUnmergedTree = true).assertContentDescriptionEquals("IMDb 8.9")
        compose.onNodeWithTag(ratingTag("Rotten Tomatoes"), useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("Rotten Tomatoes").assertDoesNotExist()
    }

    @Test
    fun theBigScoreIsTheMiddleOne() {
        show(DetailsState.Loaded(details, ratings = Ratings(aniList = 84, mal = 89, imdb = 86, rottenTomatoes = 99)))

        compose.onNodeWithTag(DETAILS_META_TAG).assert(hasText("★ 8.6", substring = true))
    }

    @Test
    fun rottenTomatoesHasItsOwnNamedRowUnderScore() {
        show(DetailsState.Loaded(details, ratings = Ratings(aniList = 86, mal = 88, imdb = 86, rottenTomatoes = 96)))

        val tomatoes =
            compose
                .onNodeWithTag(ratingTag("Rotten Tomatoes"), useUnmergedTree = true)
                .assertContentDescriptionEquals("Rotten Tomatoes 9.6")
                .getUnclippedBoundsInRoot()
        val aniList = compose.onNodeWithTag(ratingTag("AniList"), useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue(tomatoes.top > aniList.bottom)
        compose.onNodeWithTag(DETAILS_TOMATOES_TAG).assert(hasAnyDescendant(hasText("Rotten Tomatoes")))
    }

    // Each logo has its score beside it, and the sites follow one another on the same line.
    @Test
    fun theSitesSitSideBySide() {
        show(DetailsState.Loaded(details, ratings = Ratings(aniList = 84, mal = 86, imdb = 89)))

        val aniList = compose.onNodeWithTag(ratingTag("AniList"), useUnmergedTree = true).getUnclippedBoundsInRoot()
        val imdb = compose.onNodeWithTag(ratingTag("IMDb"), useUnmergedTree = true).getUnclippedBoundsInRoot()
        val mal = compose.onNodeWithTag(ratingTag("MyAnimeList"), useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue(imdb.left > aniList.right)
        // Centred on one line, though MAL's letters are taller than AniList's mark.
        assertEquals(((aniList.top + aniList.bottom) / 2).value, ((mal.top + mal.bottom) / 2).value, 1f)
        // One line: the logo and its score beside it.
        assertTrue(imdb.bottom - imdb.top < 24.dp)
    }

    @Test
    fun theLayoutFollowsTheDesign() {
        show(DetailsState.Loaded(details))

        compose.onNodeWithTag(DETAILS_TITLE_TAG).assertLeftPositionInRootIsEqualTo(112.dp)
        compose.onNodeWithTag(DETAILS_OVERVIEW_TAB_TAG).assertTopPositionInRootIsEqualTo(318.dp)
        assertButtonsSitOverTheTabs()
    }

    @Test
    fun overviewIsTheCurrentTabBesideTheSidebar() {
        show(DetailsState.Loaded(details))

        compose
            .onNodeWithTag(DETAILS_OVERVIEW_TAB_TAG)
            .assertIsSelected()
            .assertHeightIsEqualTo(38.dp)
            .assertLeftPositionInRootIsEqualTo(112.dp)
    }

    // #761: the main button always names the episode it plays.
    @Test
    fun detailsOpensOnPlayWithoutProgress() {
        show(DetailsState.Loaded(details))

        compose.onNodeWithTag(DETAILS_MAIN_BUTTON_TAG).assertIsFocused().assertTextEquals("Play E1")
    }

    // AniList's place alone is the next episode from its start, never opened here, so it's Play (#608).
    @Test
    fun detailsOpensOnPlayForAnEpisodeNeverStarted() {
        show(DetailsState.Loaded(details, listed = ListedProgress(details.card.id, 3, 500, 24)))

        compose.onNodeWithTag(DETAILS_MAIN_BUTTON_TAG).assertIsFocused().assertTextEquals("Play E4")
    }

    // #761: an episode watched to the end here, as after a mark, plays the next one from its start.
    @Test
    fun detailsNamesTheNextEpisodeAfterOneWatchedToTheEnd() {
        show(DetailsState.Loaded(details, progress = WatchProgress(6, 24.minutes, 24.minutes, null)))

        compose.onNodeWithTag(DETAILS_MAIN_BUTTON_TAG).assertIsFocused().assertTextEquals("Play E7")
    }

    @Test
    fun detailsOpensOnResumeWithProgress() {
        show(DetailsState.Loaded(details, progress = WatchProgress(7, 12.minutes, 24.minutes, null)))

        compose.onNodeWithTag(DETAILS_MAIN_BUTTON_TAG).assertIsFocused().assertTextEquals("Resume E7 · 12:00")
    }

    @Test
    fun anEpisodePickedInThePlayerOpensItsStreamsAndBackFindsItInItsRange() {
        var fromPlayer by mutableStateOf<Int?>(null)
        val twoCours = details.copy(card = details.card.copy(episodes = 22))
        compose.setContent {
            NeoTheme {
                DetailsScreen(
                    DetailsState.Loaded(twoCours, episodes = episodeList(twoCours, null, today)),
                    streams = { episode, _, _ -> Text("Streams for $episode") },
                    openStreams = fromPlayer,
                    onStreamsOpened = { fromPlayer = null },
                )
            }
        }
        compose.waitForIdle()
        toTheEpisodes()
        // Past the ranges.
        press(Key.DirectionDown)
        compose.onNodeWithTag(episodeTag(1)).assertIsFocused()

        fromPlayer = 20
        compose.waitForIdle()
        compose.onNodeWithText("Streams for 20").assertExists()
        assertEquals(null, fromPlayer)

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithText("Streams for 20").assertDoesNotExist()
        compose.onNodeWithTag(episodeTag(20)).assertIsFocused()
    }

    @Test
    fun anEpisodePickedInThePlayerFocusesItsStreamsAndBackReturnsToIt() {
        var fromPlayer by mutableStateOf<Int?>(null)
        val state = DetailsState.Loaded(details, episodes = episodeList(details, null, today))
        val source = InstalledSource("com.example.demo", "Demo source", "1.0.0")
        val server = FoundServer("a", "Demo, Sub", ServerEdition.SUB, 24)
        compose.setContent {
            NeoTheme {
                NeoNavigation(
                    home = { openDetails, _ -> HomeScreen(loaded, onOpen = openDetails) },
                    seeMore = { _, _ -> },
                    details = { _, _, _, _, openPlayer ->
                        DetailsScreen(
                            state,
                            // The sources are known as the page opens, as they are coming back from the player.
                            streams = { episode, back, focus ->
                                StreamsPanel(
                                    ServersState(listOf(SourceServers(source, SourceAnswer.Found(listOf(server)))), SubOrDub.BOTH),
                                    episode,
                                    "Show 7",
                                    onPick = { _, _ -> openPlayer(PlayRequest(details, episode, null, emptyList(), picked = 0)) },
                                    onEdition = {},
                                    onRetry = {},
                                    actions = StreamsActions(onRetry = {}, onBack = back, onAddFromPhone = {}),
                                    focus = focus,
                                )
                            },
                            openStreams = fromPlayer,
                            onStreamsOpened = { fromPlayer = null },
                        )
                    },
                    player = { _, back, _ ->
                        val drawer = remember { FocusRequester() }
                        LaunchedEffect(Unit) { drawer.requestFocus() }
                        Button(
                            onClick = {
                                fromPlayer = 3
                                back()
                            },
                            modifier = Modifier.focusRequester(drawer),
                        ) { Text("Episode 3") }
                    },
                )
            }
        }
        press(Key.DirectionCenter)
        compose.waitForIdle()
        toTheEpisodes()
        compose.onNodeWithTag(episodeTag(1)).assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithTag(STREAMS_BEST_TAG).assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithText("Episode 3").assertIsFocused()

        press(Key.DirectionCenter)
        compose.waitForIdle()

        compose.onNodeWithText("Play episode 3 from").assertExists()
        compose.onNodeWithTag(STREAMS_BEST_TAG).assertIsFocused()
        back()
        compose.onNodeWithTag(episodeTag(3)).assertIsFocused()
    }

    private val demoSource = InstalledSource("com.example.demo", "Demo source", "1.0.0")
    private val subServer = FoundServer("a", "Demo, Sub", ServerEdition.SUB, 24)
    private val dubServer = FoundServer("b", "Demo, Dub", ServerEdition.DUB, 24)

    /**
     * Opens episode 1's servers from Details, plays the Dub server, and leaves the player after [whilePlaying] changes
     * what's underneath, as an episode that counts does.
     */
    private fun playTheDubServerAndLeave(whilePlaying: (MutableState<DetailsState.Loaded>, MutableState<List<FoundServer>>) -> Unit) {
        val state =
            mutableStateOf(DetailsState.Loaded(details, episodes = episodeList(details, null, today), aniList = AniListWatched(1, 0)))
        val servers = mutableStateOf(listOf(subServer, dubServer))
        compose.setContent {
            NeoTheme {
                NeoNavigation(
                    home = { openDetails, _ -> HomeScreen(loaded, onOpen = openDetails) },
                    seeMore = { _, _ -> },
                    details = { _, _, _, _, openPlayer ->
                        DetailsScreen(
                            state.value,
                            streams = { episode, back, focus ->
                                StreamsPanel(
                                    ServersState(listOf(SourceServers(demoSource, SourceAnswer.Found(servers.value))), SubOrDub.BOTH),
                                    episode,
                                    "Show 7",
                                    onPick = { _, _ -> openPlayer(PlayRequest(details, episode, null, emptyList(), picked = 0)) },
                                    onEdition = {},
                                    onRetry = {},
                                    actions = StreamsActions(onRetry = {}, onBack = back, onAddFromPhone = {}),
                                    focus = focus,
                                )
                            },
                        )
                    },
                    player = { _, back, _ ->
                        val leave = remember { FocusRequester() }
                        LaunchedEffect(Unit) { leave.requestFocus() }
                        Button(
                            onClick = {
                                whilePlaying(state, servers)
                                back()
                            },
                            modifier = Modifier.focusRequester(leave),
                        ) { Text("Leave") }
                    },
                )
            }
        }
        press(Key.DirectionCenter)
        compose.waitForIdle()
        toTheEpisodes()
        compose.onNodeWithTag(episodeTag(1)).assertIsFocused()
        press(Key.DirectionCenter)
        repeat(2) { press(Key.DirectionDown) }
        compose.onNodeWithTag(serverTag(demoSource.id, dubServer.id)).assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithText("Leave").assertIsFocused()
        press(Key.DirectionCenter)
        compose.waitForIdle()
    }

    // #464: the episodes stay composed under the servers, and the one picked used to take focus back from them.
    @Test
    fun leavingThePlayerFocusesTheServerPlayedEvenWhenTheEpisodeCounted() {
        playTheDubServerAndLeave { state, _ -> state.value = state.value.copy(aniList = AniListWatched(1, 1)) }

        compose.onNodeWithTag(serverTag(demoSource.id, dubServer.id)).assertIsFocused()
        press(Key.DirectionUp)
        compose.onNodeWithTag(serverTag(demoSource.id, subServer.id)).assertIsFocused()
    }

    @Test
    fun leavingThePlayerFocusesBestAvailableWhenTheServerPlayedIsGone() {
        playTheDubServerAndLeave { _, servers -> servers.value = listOf(subServer) }

        compose.onNodeWithTag(STREAMS_BEST_TAG).assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithTag(serverTag(demoSource.id, subServer.id)).assertIsFocused()
    }

    // #480: the list opened before this TV's place was read, on 1–12, and Resume E25 landed on the ranges instead.
    @Test
    fun theEpisodesTabOpensTheRangeWithTheNextEpisode() {
        val long = details.copy(card = details.card.copy(episodes = 64))
        var state by mutableStateOf(DetailsState.Loaded(long, episodes = episodeList(long, null, today)))
        compose.setContent { NeoTheme { DetailsScreen(state) } }
        compose.waitForIdle()
        toTheEpisodes()
        press(Key.DirectionDown)
        compose.onNodeWithTag(episodeTag(1)).assertIsFocused()
        back()

        state = state.copy(progress = WatchProgress(25, 2.minutes, 24.minutes, null))
        compose.waitForIdle()
        compose.onNodeWithTag(DETAILS_MAIN_BUTTON_TAG).assertIsFocused()
        // Down lands on the tab that's open, then the ranges, then the list.
        repeat(3) { press(Key.DirectionDown) }
        compose.waitForIdle()

        compose.onNodeWithTag(episodeTag(25)).assertIsFocused()
        compose.onNodeWithText("25–36").assertIsSelected()
    }

    // #481: Up next played on from episode 1 to episode 2. Back shows episode 2's servers, with the server played focused once
    // the source has answered, as MainActivity wires it.
    @Test
    fun backFromAPlayerThatMovedOnShowsTheServersOfTheEpisodePlaying() {
        var fromPlayer by mutableStateOf<Int?>(null)
        var played by mutableStateOf<Pair<Int, PlayServer>?>(null)
        var episode2 by mutableStateOf<SourceAnswer>(SourceAnswer.Looking)
        val state = DetailsState.Loaded(details, episodes = episodeList(details, null, today))
        compose.setContent {
            NeoTheme {
                NeoNavigation(
                    home = { openDetails, _ -> HomeScreen(loaded, onOpen = openDetails) },
                    seeMore = { _, _ -> },
                    details = { _, _, _, _, openPlayer ->
                        DetailsScreen(
                            state,
                            streams = { episode, back, focus ->
                                val answer = if (episode == 1) SourceAnswer.Found(listOf(subServer, dubServer)) else episode2
                                StreamsPanel(
                                    ServersState(listOf(SourceServers(demoSource, answer)), SubOrDub.BOTH),
                                    episode,
                                    "Show 7",
                                    onPick = { source, server ->
                                        openPlayer(PlayRequest(details, episode, null, listOf(PlayServer(source, server, 2)), picked = 0))
                                    },
                                    onEdition = {},
                                    onRetry = {},
                                    actions = StreamsActions(onRetry = {}, onBack = back, onAddFromPhone = {}),
                                    focus = focus,
                                    played = played?.takeIf { it.first == episode }?.second,
                                )
                            },
                            openStreams = fromPlayer,
                            onStreamsOpened = { fromPlayer = null },
                        )
                    },
                    player = { request, back, playNext ->
                        val next = remember { FocusRequester() }
                        LaunchedEffect(Unit) { next.requestFocus() }
                        Column {
                            Text("Playing E${request.episode}")
                            Button(
                                onClick = { playNext(request.copy(episode = request.episode + 1)) },
                                modifier = Modifier.focusRequester(next),
                            ) { Text("Next") }
                            Button(
                                onClick = {
                                    fromPlayer = request.episode
                                    played = request.episode to request.servers[request.picked]
                                    back()
                                },
                            ) { Text("Leave") }
                        }
                    },
                )
            }
        }
        press(Key.DirectionCenter)
        compose.waitForIdle()
        toTheEpisodes()
        compose.onNodeWithTag(episodeTag(1)).assertIsFocused()
        press(Key.DirectionCenter)
        repeat(2) { press(Key.DirectionDown) }
        compose.onNodeWithTag(serverTag(demoSource.id, dubServer.id)).assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithText("Next").assertIsFocused()
        press(Key.DirectionCenter)
        compose.waitForIdle()
        compose.onNodeWithText("Playing E2").assertExists()
        press(Key.DirectionDown)
        compose.onNodeWithText("Leave").assertIsFocused()
        press(Key.DirectionCenter)
        compose.waitForIdle()

        compose.onNodeWithText("Play episode 2 from").assertExists()
        compose.onNodeWithTag(sourceTag(demoSource.id)).assertIsFocused()
        episode2 = SourceAnswer.Found(listOf(subServer, dubServer))
        compose.waitForIdle()
        compose.onNodeWithTag(serverTag(demoSource.id, dubServer.id)).assertIsFocused()
    }

    @Test
    fun downFromTheMainButtonReachesTheTabs() {
        show(DetailsState.Loaded(details))

        press(Key.DirectionDown)

        compose.onNodeWithTag(DETAILS_OVERVIEW_TAB_TAG).assertIsFocused()
    }

    // #499: Resume and Play play the episode they name, and Details stays as it is underneath.
    @Test
    fun theMainButtonPlays() {
        var played = 0
        val state = DetailsState.Loaded(details, episodes = episodeList(details, deathNote, today))
        compose.setContent { NeoTheme { DetailsScreen(state, onPlay = { played++ }) } }

        press(Key.DirectionCenter)

        assertEquals(1, played)
        compose.onNodeWithTag(DETAILS_MAIN_BUTTON_TAG).assertIsFocused()
        compose.onNodeWithTag(DETAILS_OVERVIEW_TAB_TAG).assertIsSelected()
    }

    // Without a server to play on, the episode's servers open on the lifted page, and Back finds it in the list.
    @Test
    fun theMainButtonsEpisodeServersOpenOnTheLiftedPage() {
        var servers by mutableStateOf<Int?>(null)
        val progress = WatchProgress(9, 12.minutes, 24.minutes, null)
        val state = DetailsState.Loaded(details, episodes = episodeList(details, deathNote, today), progress = progress)
        compose.setContent {
            NeoTheme {
                DetailsScreen(
                    state,
                    streams = { episode, _, _ -> Text("Streams for $episode") },
                    openStreams = servers,
                    onStreamsOpened = { servers = null },
                    onPlay = { servers = 9 },
                )
            }
        }

        press(Key.DirectionCenter)
        compose.waitForIdle()

        compose.onNodeWithText("Streams for 9").assertIsDisplayed()
        back()
        compose.onNodeWithTag(episodeTag(9)).assertIsFocused()
    }

    @Test
    fun theEpisodesTabLiftsThePageOntoTheEpisodes() {
        show(DetailsState.Loaded(details, episodes = episodeList(details, deathNote, today)))

        toTheEpisodes()

        compose.onNodeWithTag(detailsTabTag(DetailsSection.EPISODES)).assertIsSelected()
        compose.onNodeWithTag(episodeTag(1)).assertIsFocused()
        compose.onNodeWithTag(detailsTabTag(DetailsSection.EPISODES)).assertTopPositionInRootIsEqualTo(84.dp)
    }

    @Test
    fun anEpisodeShowsItsTitleAndLengthWithItsDateAndSummaryBesideTheList() {
        showEpisodes(DetailsState.Loaded(details, episodes = episodeList(details, deathNote, today)))

        compose.onNodeWithTag(episodeTag(1)).assert(hasText("Rebirth") and hasText("Episode 1 · 23 min"))
        val preview = hasAnyAncestor(hasTestTag(EPISODE_PREVIEW_TAG))
        compose.onNode(hasText("Episode 1 · 23 min · October 4, 2006") and preview).assertExists()
        compose.onNode(hasText("A notebook falls from the sky.") and preview).assertExists()
        // AniZip doesn't know the second, so it has only its number.
        compose.onNodeWithTag(episodeTag(2)).assert(hasText("Episode 2"))
    }

    // Episode 1 is out, so it says Aired whatever its date. Only one that isn't out yet says Airs (#599).
    @Test
    fun onlyAnEpisodeNotOutYetSaysWhenItAirs() {
        val later = AirDate(2099, 12, 4)
        val dated = AniZipEpisodes(listOf(1, 2).map { AniZipEpisode(it, null, null, null, later, 23) }, emptyList())
        val list = episodeList(details, dated, today).copy(upcoming = setOf(2))
        showEpisodes(DetailsState.Loaded(details, episodes = list))

        compose.onNodeWithTag(episodeTag(1)).assert(hasText("Airs", substring = true).not())
        compose.onNodeWithTag(episodeTag(2)).assert(hasText("Airs December 4, 2099"))
    }

    @Test
    fun episodesSayWhichAreWatchedAndHowMuchIsLeft() {
        val progress = WatchProgress(3, 12.minutes, 24.minutes, null)
        showEpisodes(DetailsState.Loaded(details, episodes = episodeList(details, deathNote, today), progress = progress))

        // The list opens on the episode in progress, with the one before it watched.
        compose.onNodeWithTag(episodeTag(2)).assert(hasText("Watched", substring = true))
        compose.onNodeWithTag(episodeTag(3)).assert(hasText("12 min left", substring = true))
        compose
            .onNodeWithTag(episodeTag(4))
            .assert(!hasText("Watched", substring = true) and !hasText("12 min left", substring = true))
    }

    @Test
    fun theEpisodeInProgressSaysWhereThisTvSavedItsPosition() {
        val progress = WatchProgress(3, 12.minutes, 24.minutes, null)
        showEpisodes(DetailsState.Loaded(details, episodes = episodeList(details, deathNote, today), progress = progress))

        val saved = hasText("Position saved on this TV · 12:00", substring = true) and hasAnyAncestor(hasTestTag(EPISODE_PREVIEW_TAG))
        compose.onNode(saved).assertExists()
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        compose.waitForIdle()
        compose.onNode(saved).assertDoesNotExist()
    }

    @Test
    fun episodesNotStartedSayWhichAreFillerOrRecaps() {
        val progress = WatchProgress(3, 12.minutes, 24.minutes, null)
        val kinds = mapOf(2 to EpisodeKind.Filler, 3 to EpisodeKind.Filler, 4 to EpisodeKind.Recap, 5 to EpisodeKind.Filler)
        val episodes = episodeList(details, deathNote, today).copy(kinds = kinds)
        showEpisodes(DetailsState.Loaded(details, episodes = episodes, progress = progress))

        // How far this TV got comes first.
        compose.onNodeWithTag(episodeTag(2)).assert(hasText("Watched", substring = true) and !hasText("Filler", substring = true))
        compose.onNodeWithTag(episodeTag(3)).assert(hasText("12 min left", substring = true) and !hasText("Filler", substring = true))
        compose.onNodeWithTag(episodeTag(4)).assert(hasText("Recap", substring = true))
        compose.onNodeWithTag(episodeTag(5)).assert(hasText("Filler", substring = true))
        compose.onNodeWithTag(episodeTag(6)).assert(!hasText("Filler", substring = true) and !hasText("Recap", substring = true))
    }

    @Test
    fun theEpisodesTabLandsOnTheEpisodeInProgress() {
        val progress = WatchProgress(9, 12.minutes, 24.minutes, null)
        show(DetailsState.Loaded(details, episodes = episodeList(details, deathNote, today), progress = progress))

        toTheEpisodes()

        compose.onNodeWithTag(episodeTag(9)).assertIsFocused()
    }

    // ADR 0050: AniList has episode 7 watched, this TV stopped part way through episode 3.
    private val disagreeing =
        DetailsState.Loaded(
            details,
            episodes = episodeList(details, deathNote, today),
            progress = WatchProgress(3, 12.minutes, 24.minutes, null),
            listed = ListedProgress(details.card.id, 7, null, 24),
        )

    @Test
    fun resumeAsksWhereToPickUpWithAniListFirst() {
        show(disagreeing)

        press(Key.DirectionCenter)

        compose.onNodeWithTag(PICK_UP_ANILIST_TAG).assertIsFocused().assert(hasText("Start episode 8"))
        compose.onNodeWithTag(PICK_UP_ANILIST_TAG).assert(hasText("Episode 7 marked watched on AniList"))
        compose.onNodeWithTag(PICK_UP_THIS_TV_TAG).assert(hasText("Resume episode 3") and hasText("At 12:00"))
    }

    @Test
    fun backClosesTheQuestionWithNothingPicked() {
        var picked = 0
        compose.setContent {
            NeoTheme { DetailsScreen(disagreeing, onKeepAniList = { picked++ }, onKeepThisTv = { picked++ }) }
        }
        press(Key.DirectionCenter)

        back()

        compose.onNodeWithTag(PICK_UP_TAG).assertDoesNotExist()
        compose.onNodeWithTag(DETAILS_MAIN_BUTTON_TAG).assertIsFocused()
        assertEquals(0, picked)
    }

    // #499: the place picked plays once it's said which it was.
    @Test
    fun pickingThisTvSaysSoThenPlaysIt() {
        val calls = mutableListOf<String>()
        compose.setContent {
            NeoTheme { DetailsScreen(disagreeing, onKeepThisTv = { calls += "this TV" }, onPlay = { calls += "play" }) }
        }
        press(Key.DirectionCenter)

        press(Key.DirectionDown)
        press(Key.DirectionCenter)

        assertEquals(listOf("this TV", "play"), calls)
        compose.onNodeWithTag(PICK_UP_TAG).assertDoesNotExist()
    }

    @Test
    fun pickingAniListSaysSoThenPlaysIt() {
        val calls = mutableListOf<String>()
        compose.setContent {
            NeoTheme { DetailsScreen(disagreeing, onKeepAniList = { calls += "AniList" }, onPlay = { calls += "play" }) }
        }
        press(Key.DirectionCenter)

        press(Key.DirectionCenter)

        assertEquals(listOf("AniList", "play"), calls)
    }

    @Test
    fun aniListFurtherOnWithNothingPartWatchedHereDoesntAsk() {
        var played = 0
        val state = disagreeing.copy(progress = WatchProgress(3, 23.minutes, 24.minutes, null))
        compose.setContent { NeoTheme { DetailsScreen(state, onPlay = { played++ }) } }

        press(Key.DirectionCenter)
        compose.onNodeWithTag(PICK_UP_TAG).assertDoesNotExist()
        assertEquals(1, played)

        toTheEpisodes()
        // AniList keeps no position, so episode 8 isn't marked as begun on this TV.
        compose.onNodeWithTag(episodeTag(8)).assertIsFocused().assert(!hasText("Position saved on this TV", substring = true))
        compose.onNodeWithTag(episodeTag(7)).assert(hasText("Watched", substring = true))
    }

    @Test
    fun downIntoTheEpisodesLandsOnTheNextToWatchInItsRange() {
        val twoCours = details.copy(card = details.card.copy(episodes = 22))
        val progress = WatchProgress(15, 12.minutes, 24.minutes, null)
        showEpisodes(DetailsState.Loaded(twoCours, episodes = episodeList(twoCours, null, today), progress = progress))

        compose.onNodeWithText("1–12").assertExists()
        compose.onNodeWithText("13–22").assertExists()
        // Down to the ranges lands on the one with episode 15, then down again on the episode.
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        compose.onNodeWithTag(episodeTag(15)).assertIsFocused()
    }

    @Test
    fun withoutEpisodeDataTheRowsShowTheBackdropAndTheirNumber() {
        showEpisodes(DetailsState.Loaded(details, episodes = episodeList(details, null, today)))

        compose.onNode(hasTestTag(EPISODE_THUMB_TAG) and hasAnyAncestor(hasTestTag(episodeTag(1))), useUnmergedTree = true).assertExists()
        compose.onNodeWithTag(episodeTag(1)).assert(hasText("Episode 1"))
    }

    @Test
    fun aLongSeriesJumpsInRangesOfFifty() {
        val long = details.copy(card = details.card.copy(episodes = null), nextEpisode = NextEpisode(202, 0))
        showEpisodes(DetailsState.Loaded(long, episodes = episodeList(long, null, today)))

        compose.onNodeWithText("151–201").assertExists()
        // Down from the tabs lands on the first range; Right moves to the next and shows it.
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        compose.onNodeWithTag(episodeTag(51)).assertExists()
        compose.onNodeWithTag(episodeTag(1)).assertDoesNotExist()
        // Newest first opens on the last range, turned round.
        repeat(4) { press(Key.DirectionRight) }
        compose.onNodeWithTag(NEWEST_FIRST_TAG).assertIsFocused()
        press(Key.DirectionCenter)
        compose.waitForIdle()
        compose.onNodeWithTag(episodeTag(201)).assertExists()
        press(Key.DirectionDown)
        compose.onNodeWithTag(episodeTag(201)).assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithTag(episodeTag(200)).assertIsFocused()
    }

    // As with posters, the ranges run from the screen's edge and stop a margin short of the other, so focus can grow.
    @Test
    fun theRangesHaveRoomToGrowAtBothEnds() {
        val long = details.copy(card = details.card.copy(episodes = 1180))
        showEpisodes(DetailsState.Loaded(long, episodes = episodeList(long, null, today)))

        compose.onNodeWithTag(EPISODE_RANGES_TAG).assertLeftPositionInRootIsEqualTo(96.dp).assertWidthIsEqualTo(864.dp)
        // The chip, which holds its label, starts on the grid margin.
        compose.onNodeWithText("1–50").assertLeftPositionInRootIsEqualTo(112.dp)
    }

    // Moving along the ranges keeps the focused one inside the margins, and the last ends on the right margin.
    @Test
    fun theFocusedRangeStaysInsideTheMargins() {
        val long = details.copy(card = details.card.copy(episodes = 1180))
        showEpisodes(DetailsState.Loaded(long, episodes = episodeList(long, null, today)))
        press(Key.DirectionDown)

        repeat(10) { press(Key.DirectionRight) }
        compose.waitForIdle()
        val eleventh = compose.onNodeWithText("501–550").getUnclippedBoundsInRoot()
        assertTrue("the 11th range ends at ${eleventh.right}", eleventh.right <= 912.dp)

        repeat(13) { press(Key.DirectionRight) }
        compose.waitForIdle()
        compose.onNode(hasText("1151–1180") and isFocused()).assertExists()
        val last = compose.onNodeWithText("1151–1180").getUnclippedBoundsInRoot()
        assertEquals(912f, last.right.value, 0.5f)

        repeat(23) { press(Key.DirectionLeft) }
        compose.waitForIdle()
        compose.onNodeWithText("1–50").assertLeftPositionInRootIsEqualTo(112.dp)
    }

    // A range partly past a margin fades out across it, so none is cut off at the screen's edge.
    @Test
    fun rangesFadeOutBeforeTheScreensEdge() {
        val long = details.copy(card = details.card.copy(episodes = 1180))
        showEpisodes(DetailsState.Loaded(long, episodes = episodeList(long, null, today)))
        press(Key.DirectionDown)
        // The fade is linear, so a bright glyph 3 dp in still shows faintly.
        assertNothingDrawn(from = 958.dp, to = 959.dp)

        repeat(23) { press(Key.DirectionRight) }
        assertNothingDrawn(from = 0.dp, to = 2.dp)
    }

    // The fade mustn't cut off the focused range's growth and glow above and below the row.
    @Test
    fun theFocusedRangeCastsAShadowAboveAndBelowTheRow() {
        val long = details.copy(card = details.card.copy(episodes = 1180))
        showEpisodes(DetailsState.Loaded(long, episodes = episodeList(long, null, today)))
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        compose.mainClock.advanceTimeBy(1000)
        compose.runOnUiThread {
            compose.activity.window.decorView
                .invalidate()
        }
        compose.waitForIdle()
        val screen = compose.onRoot().captureToImage().toPixelMap()
        val density = compose.density.density
        val chip = compose.onNodeWithText("101–150").getUnclippedBoundsInRoot()
        val x = (((chip.left + chip.right) / 2).value * density).toInt()

        fun brightness(y: Dp) = screen[x, (y.value * density).toInt()].red
        // The page's shading only changes from left to right, and the shadow is gone 30 dp out.
        val page = brightness(chip.top - 30.dp)
        assertTrue("just above the row", brightness(chip.top - 3.dp) < page - 0.01f)
        assertTrue("just below the row", brightness(chip.bottom + 3.dp) < page - 0.01f)
    }

    /** Across the ranges' height, each column from [from] to [to] is the page's colour, as just above them. */
    private fun assertNothingDrawn(
        from: Dp,
        to: Dp,
    ) {
        compose.mainClock.advanceTimeBy(1000)
        compose.runOnUiThread {
            compose.activity.window.decorView
                .invalidate()
        }
        compose.waitForIdle()
        val screen = compose.onRoot().captureToImage().toPixelMap()
        val density = compose.density.density
        val chip = compose.onNodeWithTag(EPISODE_RANGES_TAG).getUnclippedBoundsInRoot()
        var x = from
        while (x <= to) {
            val column = (x.value * density).toInt()
            // The page's shading only changes from left to right.
            val page = screen[column, ((chip.top - 4.dp).value * density).toInt()]
            var y = chip.top
            while (y < chip.bottom) {
                val pixel = screen[column, (y.value * density).toInt()]
                assertEquals("red at $x, $y", page.red, pixel.red, 0.02f)
                assertEquals("green at $x, $y", page.green, pixel.green, 0.02f)
                y += 2.dp
            }
            x += 1.dp
        }
    }

    // Holding Right across a long series' ranges shouldn't rebuild the list for every range it passes.
    @Test
    fun aRangeShowsOnceFocusRestsOnIt() {
        val long = details.copy(card = details.card.copy(episodes = 201))
        showEpisodes(DetailsState.Loaded(long, episodes = episodeList(long, null, today)))
        press(Key.DirectionDown)
        compose.mainClock.autoAdvance = false

        press(Key.DirectionRight)
        press(Key.DirectionRight)
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithTag(episodeTag(1)).assertExists()

        compose.mainClock.advanceTimeBy(200)
        compose.onNodeWithTag(episodeTag(101)).assertExists()
        compose.onNodeWithTag(episodeTag(51)).assertDoesNotExist()
    }

    // Only the list waits for focus to rest. The range marked as shown moves with focus, so two never look chosen.
    @Test
    fun theChosenRangeMovesWithFocusAtOnce() {
        val long = details.copy(card = details.card.copy(episodes = 201))
        showEpisodes(DetailsState.Loaded(long, episodes = episodeList(long, null, today)))
        press(Key.DirectionDown)
        compose.mainClock.autoAdvance = false

        press(Key.DirectionRight)
        press(Key.DirectionRight)
        compose.waitForIdle()

        compose.onNodeWithText("101–150").assertIsSelected()
        compose.onNodeWithText("1–50").assertIsNotSelected()
    }

    // Down straight after moving goes into the range now chosen, not the one still showing.
    @Test
    fun downBeforeARangeShowsGoesIntoThatRange() {
        val long = details.copy(card = details.card.copy(episodes = 201))
        showEpisodes(DetailsState.Loaded(long, episodes = episodeList(long, null, today)))
        press(Key.DirectionDown)
        compose.mainClock.autoAdvance = false

        press(Key.DirectionRight)
        compose.waitForIdle()
        press(Key.DirectionDown)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()

        compose.onNodeWithTag(episodeTag(51)).assertIsFocused()
    }

    @Test
    fun aFilmListsItselfThenItsExtras() {
        val film = details.copy(card = details.card.copy(format = "MOVIE", episodes = 1))
        val aniZip =
            AniZipEpisodes(
                listOf(AniZipEpisode(1, "Complete Movie", null, null, AirDate(2001, 7, 20), 125)),
                listOf(AniZipExtra("Behind the microphone", 6)),
            )
        showEpisodes(DetailsState.Loaded(film, episodes = episodeList(film, aniZip, today)))

        compose.onNodeWithTag(episodeTag(1)).assert(hasText("Complete Movie") and hasText("2 h 5 min", substring = true))
        // In the row, and again beside it while it has focus.
        compose.onAllNodesWithText("Film · 2 h 5 min · Released July 20, 2001").assertCountEquals(2)
        compose.onNodeWithText("Extras").assertExists()
        compose.onNodeWithText("Behind the microphone").assertExists()
    }

    // #866: Back to the show in the player closes the servers it was opened from.
    @Test
    fun backToTheShowClosesTheServers() {
        var back by mutableStateOf(false)
        val opened = mutableStateOf<Int?>(null)
        val state = DetailsState.Loaded(details, episodes = episodeList(details, deathNote, today))
        compose.setContent {
            NeoTheme {
                DetailsScreen(
                    state,
                    streams = {
                        episode,
                        _,
                        focus,
                        ->
                        Button(onClick = {}, modifier = Modifier.focusRequester(focus)) { Text("Servers for $episode") }
                    },
                    openStreams = opened.value,
                    closeStreams = back,
                    onStreamsOpened = {
                        opened.value = null
                        back = false
                    },
                )
            }
        }
        opened.value = 2
        compose.waitForIdle()
        compose.onNodeWithText("Servers for 2").assertExists()

        back = true
        compose.waitForIdle()

        compose.onNodeWithText("Servers for 2").assertDoesNotExist()
        compose.onNodeWithTag(episodeTag(2)).assertIsFocused()
    }
}
