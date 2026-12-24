package ani.saikou.neo.phone

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextDecoration
import ani.saikou.neo.phone.theme.PhoneTheme
import ani.saikou.neo.shared.discord.DiscordProfile
import ani.saikou.neo.shared.discord.status.DiscordStatusOption
import ani.saikou.neo.shared.discord.status.DiscordStatusPage
import ani.saikou.neo.shared.discord.status.DiscordStatusSettings
import ani.saikou.neo.shared.discord.status.DiscordStatusText
import ani.saikou.neo.shared.discord.status.DiscordStatusTv
import ani.saikou.neo.shared.discord.status.DiscordWatching
import ani.saikou.neo.shared.discord.status.TvSettingsSync
import ani.saikou.neo.shared.discord.status.discordActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// The design's phone frames are 412 × 917 dp.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h917dp")
class DiscordStatusScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val kemuri = DiscordProfile("80351110224678912", "kemuri", "Kemuri", "https://cdn.discordapp.com/embed/avatars/0.png")
    private val sample =
        DiscordWatching(
            "Frieren: Beyond Journey’s End",
            SAMPLE_EPISODE,
            SAMPLE_EPISODES,
            SAMPLE_COVER,
            154587,
            SAMPLE_POSITION_MILLIS,
            SAMPLE_DURATION_MILLIS,
            "Phantoms of the Dead",
        )
    private val text =
        DiscordStatusText(
            "Saikou Neo",
            PREVIEW_LOGO,
            "Watching anime",
            { n, t -> "Episode $n of $t" },
            "View on AniList",
            "Watch on Saikou Neo",
            { episode, title -> "$episode · $title" },
        )
    private val tvs =
        listOf(
            DiscordStatusTv("tv-1", "Living room TV", TvSettingsSync.UpToDate),
            DiscordStatusTv("tv-2", "Den Fire TV", TvSettingsSync.Behind),
        )

    private fun page(settings: DiscordStatusSettings = DiscordStatusSettings()) =
        DiscordStatusPage(settings, discordActivity(sample, settings, text, NOW), NOW, tvs)

    private fun show(
        page: DiscordStatusPage,
        onChoose: (DiscordStatusOption, Boolean) -> Unit = { _, _ -> },
    ) = compose.setContent { PhoneTheme { DiscordStatusScreen(page, kemuri, onBack = {}, onChoose = onChoose) } }

    @Test
    fun thePreviewIsYourProfileWithTheSampleEpisode() {
        show(page())

        compose.onNodeWithText("Kemuri").assertIsDisplayed()
        compose.onNodeWithText("kemuri").assertIsDisplayed()
        compose.onAllNodesWithText("Watching Saikou Neo").assertCountEquals(2)
        compose.onNodeWithText("In the member list").assertIsDisplayed()
        compose.onNodeWithText("Frieren: Beyond Journey’s End").assertIsDisplayed()
        compose.onNodeWithText("12:04").assertIsDisplayed()
        compose.onNodeWithText("24:10").assertIsDisplayed()
        compose.onNodeWithText("View on AniList").assertIsDisplayed()
    }

    // #777: the site button always shows, first, with the AniList one under it while that's on.
    @Test
    fun thePreviewShowsTheSiteButtonFirstThenAniList() {
        show(page())

        val site = compose.onNodeWithText("Watch on Saikou Neo").assertIsDisplayed().getUnclippedBoundsInRoot()
        val aniList = compose.onNodeWithText("View on AniList").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(site.top < aniList.top)
    }

    @Test
    fun withTheAniListButtonOffOnlyTheSiteButtonShows() {
        show(page(DiscordStatusSettings(aniListButton = false)))

        compose.onNodeWithText("Watch on Saikou Neo").assertIsDisplayed()
        compose.onNodeWithText("View on AniList").assertDoesNotExist()
    }

    // #777: the preview draws a sample poster for the cover, and its images carry the status's hover text.
    @Test
    fun withTheCoverOnThePreviewShowsASamplePosterNamedLikeTheHoverText() {
        show(page())

        compose.onNodeWithTag(SAMPLE_POSTER_TAG, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Frieren: Beyond Journey’s End", useUnmergedTree = true).assertExists()
        compose.onNodeWithContentDescription("Saikou Neo", useUnmergedTree = true).assertExists()
    }

    @Test
    fun withTheCoverOffThePreviewShowsTheLogo() {
        show(page(DiscordStatusSettings(cover = false)))

        compose.onNodeWithTag(SAMPLE_POSTER_TAG, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Saikou Neo", useUnmergedTree = true).assertExists()
    }

    @Test
    fun withTheTitleHiddenThePosterSaysWatchingAnime() {
        show(page(DiscordStatusSettings(title = false)))

        compose.onNodeWithTag(SAMPLE_POSTER_TAG, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Watching anime", useUnmergedTree = true).assertExists()
    }

    @Test
    fun withTheTitleHiddenTheAniListSwitchIsOffAndSaysWhy() {
        show(page(DiscordStatusSettings(title = false, cover = false)))

        compose.onNodeWithText("Watching anime").assertIsDisplayed()
        compose.onNodeWithText("View on AniList").assertDoesNotExist()
        compose.onNodeWithText("Show an AniList button").performScrollTo()
        // The other switches that would name the show say the same, for the same reason.
        compose.onAllNodesWithText("Off while the title is hidden").assertCountEquals(5)
        compose.onAllNodesWithText("Off while the title is hidden")[3].assertIsDisplayed()
        compose.onNodeWithText("Show an AniList button").assertIsNotEnabled()
    }

    @Test
    fun eachSwitchSaysWhichOptionItChanges() {
        val chosen = mutableListOf<Pair<DiscordStatusOption, Boolean>>()
        show(page()) { option, on -> chosen += option to on }

        listOf(
            "Show the title",
            "Name your status after the show",
            "Show the title in the member list",
            "Show the cover",
            "Show the episode",
            "Show the episode’s title",
            "Show progress",
            "Show an AniList button",
            "Link the title and cover",
        ).forEach {
            compose.onNodeWithText(it).performScrollTo().performClick()
        }

        // These start off, so the first press turns them on. The rest start on.
        val startOff =
            setOf(
                DiscordStatusOption.ShowAsName,
                DiscordStatusOption.TitleInMemberList,
                DiscordStatusOption.EpisodeTitle,
                DiscordStatusOption.Links,
            )
        assertEquals(DiscordStatusOption.entries.map { it to (it in startOff) }, chosen)
    }

    @Test
    fun theSwitchesFollowTheSettings() {
        show(page(DiscordStatusSettings(cover = false)))

        compose.onNodeWithText("Show the title").assertIsOn()
        compose.onNodeWithText("Name your status after the show").performScrollTo().assertIsOff()
        compose.onNodeWithText("Show the cover").performScrollTo().assertIsOff()
    }

    @Test
    fun namedAfterTheShowThePreviewSaysWatchingTheShow() {
        show(page(DiscordStatusSettings(showAsName = true)))

        // In the card's heading and in the member list.
        compose.onAllNodesWithText("Watching Frieren: Beyond Journey’s End").assertCountEquals(2)
        compose.onNodeWithText("Watching Saikou Neo").assertDoesNotExist()
        compose
            .onNodeWithText("Show the title in the member list")
            .performScrollTo()
            .assertIsOn()
            .assertIsNotEnabled()
        compose.onNodeWithText("Name your status after the show").performScrollTo().assertIsOn()
        compose.onNodeWithText("Watching Frieren: Beyond Journey’s End, in place of Watching Saikou Neo").assertIsDisplayed()
    }

    @Test
    fun withTheTitleHiddenTheNameSwitchIsOffAndTheAppNameStays() {
        show(page(DiscordStatusSettings(title = false, showAsName = true)))

        compose.onAllNodesWithText("Watching Saikou Neo").assertCountEquals(2)
        compose
            .onNodeWithText("Name your status after the show")
            .performScrollTo()
            .assertIsOff()
            .assertIsNotEnabled()
    }

    // #778
    @Test
    fun theMemberListNamesTheShowWhileTheCardKeepsTheAppName() {
        show(page(DiscordStatusSettings(titleInMemberList = true)))

        compose.onNodeWithText("Watching Saikou Neo").assertIsDisplayed()
        compose.onNodeWithText("Watching Frieren: Beyond Journey’s End").assertIsDisplayed()
        compose.onNodeWithText("Show the title in the member list").performScrollTo().assertIsOn()
    }

    @Test
    fun thePreviewShowsTheEpisodesTitleWhenItsOn() {
        show(page(DiscordStatusSettings(episodeTitle = true)))

        compose.onNodeWithText("Episode 5 of 28 · Phantoms of the Dead").assertIsDisplayed()
        compose.onNodeWithText("Show the episode’s title").performScrollTo().assertIsOn()
    }

    @Test
    fun withTheEpisodeHiddenItsTitleSwitchIsOffAndSaysWhy() {
        show(page(DiscordStatusSettings(episode = false, episodeTitle = true)))

        compose
            .onNodeWithText("Show the episode’s title")
            .performScrollTo()
            .assertIsOff()
            .assertIsNotEnabled()
        compose.onNodeWithText("Off while the episode is hidden").assertIsDisplayed()
    }

    @Test
    fun theTitleIsUnderlinedInThePreviewOnlyWhileItsALink() {
        var page by mutableStateOf(page())
        compose.setContent { PhoneTheme { DiscordStatusScreen(page, kemuri, onBack = {}, onChoose = { _, _ -> }) } }
        assertEquals(TextDecoration.None, titleDecoration())

        page = page(DiscordStatusSettings(links = true))

        assertEquals(TextDecoration.Underline, titleDecoration())
    }

    private fun titleDecoration(): TextDecoration {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("Frieren: Beyond Journey’s End").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { read ->
            assertTrue(read(layouts))
        }
        return layouts
            .single()
            .layoutInput.style.textDecoration ?: TextDecoration.None
    }

    @Test
    fun yourTvsSayWhichHaveTheLatestSettings() {
        show(page())

        compose.onNodeWithText("Up to date").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Out of reach · Updates when it’s back in reach").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun yourStatusSumsUpWhatsShownAndOpensThePage() {
        var opened = 0
        compose.setContent { PhoneTheme { YourDiscordStatus(DiscordStatusSettings(title = false, progress = false)) { opened++ } } }

        compose.onNodeWithText("Cover and episode").assertIsDisplayed()
        compose.onNodeWithText("What your status shows").performClick()

        assertEquals(1, opened)
    }

    @Test
    fun everythingShownListsAllFive() {
        compose.setContent { PhoneTheme { YourDiscordStatus(DiscordStatusSettings()) {} } }

        compose.onNodeWithText("Title, cover, episode, progress and an AniList button").assertIsDisplayed()
    }

    @Test
    fun clockShowsMinutesAndSeconds() {
        assertEquals("12:04", clock(724_000))
        assertEquals("0:00", clock(-5))
    }

    private companion object {
        const val NOW = 1_800_000_000_000L
    }
}
