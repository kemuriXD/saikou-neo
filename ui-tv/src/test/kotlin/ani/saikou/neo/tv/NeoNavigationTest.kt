package ani.saikou.neo.tv

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.assertTopPositionInRootIsEqualTo
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import ani.saikou.neo.shared.account.AniListProfile
import ani.saikou.neo.shared.catalogue.AnimeDetails
import ani.saikou.neo.shared.catalogue.AnimeSeason
import ani.saikou.neo.shared.crash.CrashContext
import ani.saikou.neo.shared.crash.CrashLogScrubber
import ani.saikou.neo.shared.crash.CrashReporter
import ani.saikou.neo.shared.crash.NoCrashReporter
import ani.saikou.neo.shared.discover.DiscoverRow
import ani.saikou.neo.shared.discover.DiscoverState
import ani.saikou.neo.shared.home.HomeRow
import ani.saikou.neo.shared.home.More
import ani.saikou.neo.shared.home.RowState
import ani.saikou.neo.shared.home.SeeMoreState
import ani.saikou.neo.shared.playback.FoundServer
import ani.saikou.neo.shared.playback.PlayRequest
import ani.saikou.neo.shared.playback.PlayServer
import ani.saikou.neo.shared.playback.ServerEdition
import ani.saikou.neo.shared.search.SearchGenre
import ani.saikou.neo.shared.search.SearchResults
import ani.saikou.neo.shared.search.SearchState
import ani.saikou.neo.shared.settings.Settings
import ani.saikou.neo.shared.sources.InstalledSource
import ani.saikou.neo.tv.discover.DiscoverScreen
import ani.saikou.neo.tv.home.HomeScreen
import ani.saikou.neo.tv.home.SPOTLIGHT_PLAY_TAG
import ani.saikou.neo.tv.home.SeeMoreScreen
import ani.saikou.neo.tv.home.card
import ani.saikou.neo.tv.home.homeCardTag
import ani.saikou.neo.tv.home.loaded
import ani.saikou.neo.tv.home.posterTag
import ani.saikou.neo.tv.home.seeMoreTag
import ani.saikou.neo.tv.search.SUGGESTION_TAG
import ani.saikou.neo.tv.search.SearchScreen
import ani.saikou.neo.tv.search.genreTag
import ani.saikou.neo.tv.search.keyTag
import ani.saikou.neo.tv.settings.FROM_PHONE_ENTRY_TAG
import ani.saikou.neo.tv.settings.SettingsCategory
import ani.saikou.neo.tv.settings.SettingsScreen
import ani.saikou.neo.tv.settings.settingsCategoryTag
import ani.saikou.neo.tv.signin.SignInPurpose
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.RAIL_SCRIM_TAG
import ani.saikou.neo.tv.ui.RAIL_TAG
import ani.saikou.neo.tv.ui.RailWidth
import ani.saikou.neo.tv.ui.Section
import ani.saikou.neo.tv.ui.SectionPlaceholder
import ani.saikou.neo.tv.ui.railTag
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private val playRequest =
    PlayRequest(
        AnimeDetails(card(0), null, null, 23, emptyList(), emptyList(), null),
        episode = 7,
        episodeTitle = null,
        servers =
            listOf(
                PlayServer(
                    InstalledSource("com.example.demo", "Demo source", "1.0.0"),
                    FoundServer("1", "Server 1", ServerEdition.SUB, 24),
                    1,
                ),
            ),
        picked = 0,
    )

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NeoNavigationTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val restoration = StateRestorationTester(compose)

    // What was on show each time Settings was about to open.
    private val beforeSettings = mutableListOf<Boolean>()

    private fun show(
        seeMoreState: SeeMoreState = SeeMoreState(List(24) { card(it) }, More.Done),
        searchState: SearchState = SearchState(),
        signedIn: Boolean = true,
        profile: AniListProfile? = null,
        actions: NavigationActions = NavigationActions(),
        startOn: Section = Section.HOME,
    ) = restoration.setContent {
        NeoTheme {
            NeoNavigation(
                home = { openDetails, openSeeMore ->
                    HomeScreen(loaded, onOpen = openDetails, onSeeMore = openSeeMore)
                },
                seeMore = { row, openDetails ->
                    SeeMoreScreen(row, seeMoreState, openDetails, onLoadMore = {}, onRetry = {})
                },
                details = { animeId, _, _, openSources, openPlayer ->
                    // Focused, as the streams page's Add a source is, so Settings opens with focus coming from it.
                    val add = remember { FocusRequester() }
                    LaunchedEffect(Unit) { add.requestFocus() }
                    Column {
                        Text("Details for $animeId")
                        Button(
                            onClick = openSources,
                            modifier = Modifier.focusRequester(add).testTag("open-sources"),
                        ) { Text("Add a source") }
                        Button(
                            onClick = { openPlayer(playRequest) },
                            modifier = Modifier.testTag("open-player"),
                        ) { Text("Play") }
                    }
                },
                sources = { SettingsScreen(Settings(), onChoose = { _, _ -> }, start = SettingsCategory.SOURCES) },
                search = { openDetails, openGenre ->
                    SearchScreen(
                        searchState,
                        onText = {},
                        onSearch = {},
                        onType = {},
                        onDelete = {},
                        onClear = {},
                        onRetry = {},
                        onOpen = openDetails,
                        onGenre = openGenre,
                        onFilter = {},
                        onRecent = {},
                    )
                },
                genre = { genre, order, _ -> Text("${order.name} ${genre.aniListName}") },
                discover = { openDetails, openSeeMore ->
                    DiscoverScreen(
                        DiscoverState(
                            mapOf(
                                DiscoverRow.Season(AnimeSeason.FALL, 2026) to RowState.Loaded(listOf(card(500))),
                                DiscoverRow.Genre(SearchGenre.ROMANCE) to RowState.Loaded(listOf(card(501))),
                            ),
                        ),
                        onOpen = openDetails,
                        onSeeMore = openSeeMore,
                    )
                },
                schedule = { openDetails ->
                    val open = remember { FocusRequester() }
                    LaunchedEffect(Unit) { open.requestFocus() }
                    Column(Modifier.padding(start = NeoTheme.dimensions.contentStart)) {
                        Button(onClick = { openDetails(42) }, modifier = Modifier.focusRequester(open)) { Text("Open from Schedule") }
                        Button(onClick = {}, modifier = Modifier.testTag("second-from-schedule")) { Text("Second from Schedule") }
                    }
                },
                player = { request, _, _ -> Text("Playing E${request.episode}") },
                signIn = { purpose, _, _ ->
                    Text(if (purpose == SignInPurpose.PairPhone) "Pair with your phone" else "Sign in with your phone")
                },
                signedIn = { signedIn },
                startOn = startOn,
                profile = profile,
                signedOutProfile = { openSignIn ->
                    val signIn = remember { FocusRequester() }
                    LaunchedEffect(Unit) { signIn.requestFocus() }
                    Button(onClick = openSignIn, modifier = Modifier.focusRequester(signIn)) { Text("Sign in with AniList") }
                },
                section = { section, _ ->
                    if (section == Section.SETTINGS) {
                        SettingsScreen(Settings(), onChoose = { _, _ -> })
                    } else {
                        SectionPlaceholder(section)
                    }
                },
                beforeSettings = { beforeSettings += compose.onAllNodesWithTag(RAIL_TAG).fetchSemanticsNodes().isNotEmpty() },
                actions = actions,
            )
        }
    }

    private fun press(
        key: Key,
        times: Int = 1,
    ) = repeat(times) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    /** From the spotlight's Play button into Trending. */
    private fun enterRows() = press(Key.DirectionDown)

    private fun back() {
        // Key input doesn't wait for the screen it opened, and Back is only handled once that screen is shown.
        compose.waitForIdle()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test
    fun backOnHomeStillLeavesTheApp() {
        show()

        back()

        compose.activityRule.scenario.onActivity { assertTrue(it.isFinishing) }
    }

    @Test
    fun backInTheRowsGoesToTheTopFirst() {
        show()
        enterRows()
        press(Key.DirectionDown)
        press(Key.DirectionRight, times = 3)

        // It left the app from any row (#365).
        back()

        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertIsFocused()
        compose.activityRule.scenario.onActivity { assertFalse(it.isFinishing) }
        back()
        compose.activityRule.scenario.onActivity { assertTrue(it.isFinishing) }
    }

    @Test
    fun backFromTheRailOverTheRowsClosesItFirst() {
        show()
        enterRows()
        press(Key.DirectionLeft)
        System.err.println(
            compose
                .onAllNodes(
                    androidx.compose.ui.test
                        .isFocused(),
                ).fetchSemanticsNodes()
                .map {
                    it.config.toString().take(300)
                },
        )
        back()
        System.err.println(
            compose
                .onAllNodes(
                    androidx.compose.ui.test
                        .isFocused(),
                ).fetchSemanticsNodes()
                .map {
                    it.config.toString().take(300)
                },
        )

        compose.onNodeWithTag(homeCardTag(HomeRow.TRENDING, 0)).assertIsFocused()
        compose.activityRule.scenario.onActivity { assertFalse(it.isFinishing) }
    }

    @Test
    fun aScrolledRowShowsNoCardUnderTheRail() {
        show()
        enterRows()
        press(Key.DirectionDown)

        // A cut-off card from a scrolled row sat under the rail's icons (#366).
        press(Key.DirectionRight, times = 4)

        val railEdge = with(compose.density) { RailWidth.toPx() }
        // Cards out of sight have no bounds.
        val cards =
            compose
                .onAllNodes(hasTestTagStartingWith(homeCardTag(HomeRow.THIS_SEASON, 0).dropLast(1)))
                .fetchSemanticsNodes()
                .filter { it.boundsInRoot.width > 0f }
        assertTrue(cards.isNotEmpty())
        cards.forEach { card -> assertTrue("A card reaches ${card.boundsInRoot.left}", card.boundsInRoot.left >= railEdge - 0.5f) }
    }

    @Test
    fun selectingACardOpensItsDetails() {
        show()

        enterRows()
        press(Key.DirectionRight, times = 5)
        press(Key.DirectionCenter)

        compose.onNodeWithText("Details for 5").assertExists()
    }

    @Test
    fun backFromTheSpotlightReturnsToPlay() {
        show()

        press(Key.DirectionCenter)
        compose.onNodeWithText("Details for 0").assertExists()
        back()

        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertIsFocused()
    }

    @Test
    fun backReturnsToTheCardYouOpened() {
        show()

        enterRows()
        press(Key.DirectionDown)
        press(Key.DirectionRight, times = 5)
        press(Key.DirectionCenter)
        back()

        compose.onNodeWithText("Details for 105").assertDoesNotExist()
        compose.onNodeWithTag(homeCardTag(HomeRow.THIS_SEASON, 5)).assertIsFocused()
    }

    // A TV remote has no back swipe, so Back fades between screens even when Android previews it.
    @Test
    fun aPreviewedBackDoesNotShrinkTheScreen() {
        show()

        press(Key.DirectionCenter)
        compose.waitForIdle()
        compose.runOnUiThread {
            val dispatcher = compose.activity.onBackPressedDispatcher
            dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
            dispatcher.dispatchOnBackProgressed(BackEventCompat(0f, 0f, 0.9f, BackEventCompat.EDGE_LEFT))
        }
        compose.waitForIdle()

        compose.onNodeWithText("Details for 0").assertLeftPositionInRootIsEqualTo(0.dp).assertTopPositionInRootIsEqualTo(0.dp)
    }

    @Test
    fun backReturnsToTheCardYouOpenedAfterTheAppIsRecreated() {
        show()

        enterRows()
        press(Key.DirectionDown)
        press(Key.DirectionRight, times = 5)
        press(Key.DirectionCenter)
        restoration.emulateSavedInstanceStateRestore()

        compose.onNodeWithText("Details for 105").assertExists()
        back()
        compose.onNodeWithTag(homeCardTag(HomeRow.THIS_SEASON, 5)).assertIsFocused()
    }

    // Pressing the remote's Home button stops the app without recreating it.
    @Test
    fun focusStaysOnTheCardWhenTheAppComesBackFromTheBackground() {
        show()

        enterRows()
        press(Key.DirectionRight, times = 3)
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()

        compose.onNodeWithTag(homeCardTag(HomeRow.TRENDING, 3)).assertIsFocused()
    }

    /** From Play to the end of Trending, and into its See more page. */
    private fun openTrendingSeeMore() {
        enterRows()
        press(Key.DirectionRight, times = 12)
        press(Key.DirectionCenter)
    }

    @Test
    fun seeMoreOpensTheRowsPageAndBackReturnsToTheButton() {
        show()

        openTrendingSeeMore()
        compose.onNodeWithTag(posterTag(0)).assertIsFocused()
        back()

        compose.onNodeWithTag(seeMoreTag(HomeRow.TRENDING)).assertIsFocused()
    }

    @Test
    fun backFromDetailsReturnsToTheSameShowOnSeeMore() {
        show()

        openTrendingSeeMore()
        press(Key.DirectionDown)
        press(Key.DirectionRight, times = 2)
        press(Key.DirectionCenter)
        compose.onNodeWithText("Details for 6").assertExists()
        back()

        compose.onNodeWithTag(posterTag(6)).assertIsFocused()
    }

    @Test
    fun seeMoreStaysOnTheBackStackAfterTheAppIsRecreated() {
        show()

        openTrendingSeeMore()
        press(Key.DirectionDown)
        press(Key.DirectionRight, times = 2)
        press(Key.DirectionCenter)
        restoration.emulateSavedInstanceStateRestore()

        compose.onNodeWithText("Details for 6").assertExists()
        back()
        compose.onNodeWithTag(posterTag(6)).assertIsFocused()
        back()
        compose.onNodeWithTag(seeMoreTag(HomeRow.TRENDING)).assertIsFocused()
    }

    @Test
    fun pressesWhileSeeMoreOpensDoNotMoveHomesFocus() {
        // Still loading, so See more has nothing to focus yet, while Home fades out with its button focused.
        show(SeeMoreState())

        enterRows()
        press(Key.DirectionRight, times = 12)
        compose.mainClock.autoAdvance = false
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.mainClock.advanceTimeBy(100)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        compose.mainClock.autoAdvance = true
        back()

        compose.onNodeWithTag(seeMoreTag(HomeRow.TRENDING)).assertIsFocused()
    }

    @Test
    fun leftFromPlayOpensTheRailOnHome() {
        show()

        press(Key.DirectionLeft)

        compose.onNodeWithTag(railTag(Section.HOME)).assertIsFocused().assertIsSelected()
        compose.onNodeWithTag(RAIL_SCRIM_TAG).assertExists()
    }

    @Test
    fun leftFromARowsFirstCardOpensTheRail() {
        show()

        enterRows()
        press(Key.DirectionLeft)

        compose.onNodeWithTag(railTag(Section.HOME)).assertIsFocused()
    }

    @Test
    fun rightClosesTheRailBackToWhereFocusWasNotTheNearestItem() {
        show()

        press(Key.DirectionLeft)
        press(Key.DirectionDown, times = 3)
        press(Key.DirectionRight)

        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertIsFocused()
        compose.onNodeWithTag(RAIL_SCRIM_TAG).assertDoesNotExist()
    }

    @Test
    fun backClosesTheRailBeforeLeavingTheApp() {
        show()

        press(Key.DirectionLeft)
        back()

        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertIsFocused()
        compose.activityRule.scenario.onActivity { assertFalse(it.isFinishing) }
    }

    /** From Play, left into the rail and along it to [section], and opens it. */
    private fun openSection(section: Section) {
        press(Key.DirectionLeft)
        val steps = section.ordinal - Section.HOME.ordinal
        press(if (steps < 0) Key.DirectionUp else Key.DirectionDown, times = kotlin.math.abs(steps))
        press(Key.DirectionCenter)
    }

    /** Opens the sidebar from the screen's first column and moves to [section] from [from]. */
    private fun choose(
        section: Section,
        from: Section,
    ) {
        press(Key.DirectionLeft)
        compose.onNodeWithTag(railTag(from)).assertIsFocused().assertIsSelected()
        val steps = section.ordinal - from.ordinal
        press(if (steps < 0) Key.DirectionUp else Key.DirectionDown, times = kotlin.math.abs(steps))
        press(Key.DirectionCenter)
    }

    @Test
    fun everySectionOpensTheSidebarOnItselfAndBackGoesHome() {
        show()

        listOf(Section.SEARCH, Section.DISCOVER, Section.SCHEDULE, Section.SETTINGS).forEach { section ->
            openSection(section)
            press(Key.DirectionLeft)
            compose.onNodeWithTag(railTag(section)).assertIsFocused().assertIsSelected()
            // The first Back closes the sidebar, the second leaves the section.
            back()
            compose.onNodeWithTag(RAIL_SCRIM_TAG).assertDoesNotExist()
            back()
            compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertIsFocused()
        }
    }

    @Test
    fun theSidebarGoesFromOneSectionToAnotherAndBackStillGoesHome() {
        show()
        openSection(Section.DISCOVER)

        choose(Section.SCHEDULE, from = Section.DISCOVER)
        compose.onNodeWithText("Open from Schedule").assertIsFocused()
        back()

        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertIsFocused()
    }

    @Test
    fun choosingHomeFromASectionGoesHome() {
        show()
        openSection(Section.DISCOVER)

        choose(Section.HOME, from = Section.DISCOVER)

        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertIsFocused()
        back()
        compose.activityRule.scenario.onActivity { assertTrue(it.isFinishing) }
    }

    @Test
    fun rightFromASectionsSidebarReturnsToWhatHadFocus() {
        show()
        openSection(Section.SCHEDULE)
        press(Key.DirectionDown)
        compose.onNodeWithTag("second-from-schedule").assertIsFocused()

        press(Key.DirectionLeft)
        press(Key.DirectionDown)
        press(Key.DirectionRight)

        compose.onNodeWithTag("second-from-schedule").assertIsFocused()
    }

    // Search puts focus on its field whenever it has none, which would take it from the sidebar.
    @Test
    fun searchLeavesFocusInTheSidebarAndGetsItsKeyBack() {
        show()
        openSection(Section.SEARCH)
        press(Key.DirectionDown, times = 3)
        compose.onNodeWithTag(keyTag('m')).assertIsFocused()

        press(Key.DirectionLeft)
        compose.onNodeWithTag(railTag(Section.SEARCH)).assertIsFocused()
        press(Key.DirectionRight)

        compose.onNodeWithTag(keyTag('m')).assertIsFocused()
    }

    @Test
    fun upAndDownOnAScreenNeverOpenTheSidebar() {
        show()
        openSection(Section.SCHEDULE)

        press(Key.DirectionUp, times = 2)
        compose.onNodeWithText("Open from Schedule").assertIsFocused()
        press(Key.DirectionDown, times = 3)
        compose.onNodeWithTag("second-from-schedule").assertIsFocused()
    }

    @Test
    fun theSidebarOnSeeMoreMarksHomeAndGoesBackToIt() {
        show()
        openTrendingSeeMore()

        choose(Section.HOME, from = Section.HOME)

        compose.onNodeWithTag(seeMoreTag(HomeRow.TRENDING)).assertIsFocused()
    }

    // A section that's still loading has nothing to focus, and the sidebar is the only way on.
    @Test
    fun theSidebarOpensFromAScreenWithNothingToFocus() {
        show(seeMoreState = SeeMoreState())
        openTrendingSeeMore()

        press(Key.DirectionLeft)

        compose.onNodeWithTag(railTag(Section.HOME)).assertIsFocused()
    }

    // Report a bug names the screen Settings opened over, so it's read while that screen is still on show.
    @Test
    fun theScreenBeforeSettingsIsKeptAsSettingsOpens() {
        show()

        assertEquals(emptyList<Boolean>(), beforeSettings)
        openSection(Section.SETTINGS)

        assertEquals(listOf(true), beforeSettings)
    }

    @Test
    fun scheduleOpensDetailsAndBackReturnsToIt() {
        show()

        openSection(Section.SCHEDULE)
        press(Key.DirectionCenter)
        compose.onNodeWithText("Details for 42").assertExists()

        back()
        compose.onNodeWithText("Open from Schedule").assertIsFocused()
    }

    // Profile is the way in to the AniList account: signing in until the TV is signed in, then the profile.
    @Test
    fun profileLeadsToSignInWhileSignedOut() {
        show(signedIn = false)

        openSection(Section.PROFILE)
        compose.onNodeWithText("Sign in with AniList").assertExists()
        press(Key.DirectionCenter)

        compose.onNodeWithText("Sign in with your phone").assertExists()
    }

    @Test
    fun pairAPhoneOpensPairingRatherThanSignIn() {
        val actions = NavigationActions()
        show(actions = actions)

        compose.runOnUiThread { actions.pairPhone() }
        compose.waitForIdle()

        compose.onNodeWithText("Pair with your phone").assertExists()
        compose.onNodeWithText("Sign in with your phone").assertDoesNotExist()
    }

    @Test
    fun profileOpensTheProfileOnceSignedIn() {
        show(signedIn = true)

        openSection(Section.PROFILE)

        compose.onNodeWithText("Sign in with AniList").assertDoesNotExist()
        compose.onNodeWithText("Coming in a future update.").assertExists()
    }

    @Test
    fun theRailShowsTheSignedInAniListAccount() {
        show(profile = AniListProfile(5412345, "Kemuri", "https://anilist.co/user/5412345", null))

        press(Key.DirectionLeft)
        press(Key.DirectionDown, times = Section.PROFILE.ordinal - Section.HOME.ordinal)

        compose.onNodeWithText("Kemuri", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Profile").assertDoesNotExist()
    }

    @Test
    fun backFromASectionReturnsToHome() {
        show()

        openSection(Section.DISCOVER)
        back()

        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertIsFocused()
    }

    @Test
    fun choosingHomeClosesTheRail() {
        show()

        openSection(Section.HOME)

        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertIsFocused()
        compose.onNodeWithTag(RAIL_SCRIM_TAG).assertDoesNotExist()
    }

    @Test
    fun aSectionStaysOpenAfterTheAppIsRecreated() {
        show()

        openSection(Section.SEARCH)
        restoration.emulateSavedInstanceStateRestore()

        compose.onNodeWithText("Search anime").assertExists()
        back()
        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertIsFocused()
    }

    @Test
    fun detailsCanOpenSourcesAndBackReturnsToIt() {
        show()

        press(Key.DirectionCenter)
        compose.onNodeWithTag("open-sources").assertIsFocused()
        press(Key.DirectionCenter)
        // It opens on Sources with adding one focused (#606).
        compose.onNodeWithTag(settingsCategoryTag(SettingsCategory.SOURCES)).assertIsSelected()
        compose.onNodeWithTag(FROM_PHONE_ENTRY_TAG).assertIsFocused()
        // Settings opened from Details keeps Details for Report a bug too.
        assertEquals(1, beforeSettings.size)
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag(settingsCategoryTag(SettingsCategory.SOURCES)).assertIsSelected()
        back()

        compose.onNodeWithText("Details for 0").assertExists()
    }

    @Test
    fun detailsOpensThePlayerAndBackReturnsToIt() {
        show()
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        compose.onNodeWithTag("open-player").assertIsFocused()

        press(Key.DirectionCenter)
        compose.onNodeWithText("Playing E7").assertExists()
        back()

        compose.onNodeWithText("Details for 0").assertExists()
        compose.onNodeWithText("Playing E7").assertDoesNotExist()
    }

    @Test
    fun crashReportsFollowTheScreenOnShow() {
        val screens = mutableListOf<String>()
        val reporter =
            object : CrashReporter by NoCrashReporter {
                override fun setKey(
                    key: String,
                    value: String,
                ) {
                    if (key == "screen") screens += value
                }
            }
        CrashContext.install(reporter, CrashLogScrubber())
        show()
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        compose.onNodeWithText("Playing E7").assertExists()
        back()

        assertEquals(listOf("home", "details", "player", "details"), screens)
    }

    @After
    fun resetCrashContext() = CrashContext.reset()

    // The stream and its links don't outlive the app, so it comes back on Details.
    @Test
    fun thePlayerIsNotRestoredAfterTheAppIsRecreated() {
        show()
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        compose.onNodeWithText("Playing E7").assertExists()

        restoration.emulateSavedInstanceStateRestore()

        compose.onNodeWithText("Details for 0").assertExists()
        compose.onNodeWithText("Playing E7").assertDoesNotExist()
    }

    // Search takes focus from the rail. Back has to find Home's Play, not open the rail again.
    @Test
    fun backFromSearchReturnsToPlay() {
        show()
        openSection(Section.SEARCH)
        back()
        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertIsFocused()
    }

    @Test
    fun backFromTheSuggestedShowReturnsToItsCard() {
        show(searchState = SearchState("naurto", SearchResults.Found("naurto", emptyList(), suggestion = card(7))))
        openSection(Section.SEARCH)

        press(Key.DirectionRight, times = 6)
        press(Key.DirectionCenter)

        compose.onNodeWithText("Details for 7").assertExists()
        back()
        compose.onNodeWithTag(SUGGESTION_TAG).assertIsFocused()
    }

    @Test
    fun aGenreFromSearchOpensItsPageAndBackReturnsToItsTile() {
        show()
        openSection(Section.SEARCH)

        press(Key.DirectionDown)
        press(Key.DirectionRight, times = 6)
        press(Key.DirectionCenter)

        compose.onNodeWithText("POPULAR Action").assertExists()
        back()
        compose.onNodeWithTag(genreTag(SearchGenre.ACTION)).assertIsFocused()
    }

    @Test
    fun seeMoreOnDiscoversSeasonOpensHomesPageForIt() {
        show()
        openSection(Section.DISCOVER)

        press(Key.DirectionRight)
        press(Key.DirectionCenter)

        compose.onNodeWithText("This season").assertExists()
        back()
        compose.onNode(hasText("See more") and isFocused()).assertExists()
    }

    // The page keeps the row's order, also once the app is recreated.
    @Test
    fun seeMoreOnAGenreOpensItTrending() {
        show()
        openSection(Section.DISCOVER)

        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)

        compose.onNodeWithText("TRENDING Romance").assertExists()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("TRENDING Romance").assertExists()

        back()
        press(Key.DirectionCenter)
        compose.onNodeWithText("TRENDING Romance").assertExists()
    }

    @Test
    fun rightFromTheRailReturnsToTheRowYouLeft() {
        show()

        enterRows()
        press(Key.DirectionDown)
        press(Key.DirectionLeft)
        compose.onNodeWithTag(railTag(Section.HOME)).assertIsFocused()
        press(Key.DirectionRight)

        compose.onNodeWithTag(homeCardTag(HomeRow.THIS_SEASON, 0)).assertIsFocused()
    }

    // Home's content starts clear of the closed rail, as in the design.
    @Test
    fun homeStartsClearOfTheRail() {
        show()

        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertLeftPositionInRootIsEqualTo(112.dp)
        enterRows()
        compose.onNodeWithTag(homeCardTag(HomeRow.TRENDING, 0)).assertLeftPositionInRootIsEqualTo(112.dp)
    }

    @Test
    fun detailsSitsBesideTheSidebar() {
        show()

        openTrendingSeeMore()
        compose.onNodeWithTag(RAIL_TAG).assertExists()
        press(Key.DirectionCenter)

        compose.onNodeWithText("Details for 0").assertExists()
        compose.onNodeWithTag(RAIL_TAG).assertExists()
    }

    // #860: Open the app on, in Settings.
    @Test
    fun theAppCanOpenOnAnotherSectionAndBackGoesHome() {
        show(startOn = Section.SCHEDULE)
        compose.waitForIdle()
        compose.onNodeWithText("Open from Schedule").assertIsFocused()

        back()

        compose.onNodeWithTag(SPOTLIGHT_PLAY_TAG).assertIsFocused()
    }
}

private fun hasTestTagStartingWith(prefix: String) =
    SemanticsMatcher("Test tag starts with $prefix") {
        it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(prefix) == true
    }
