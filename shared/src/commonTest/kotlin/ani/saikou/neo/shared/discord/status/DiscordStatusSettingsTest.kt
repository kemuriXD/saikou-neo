package ani.saikou.neo.shared.discord.status

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DiscordStatusSettingsTest {
    private val everything = DiscordStatusSettings()
    private val titleAndCoverHidden = DiscordStatusSettings(title = false, cover = false)

    private val text =
        DiscordStatusText(
            appName = "Saikou Neo",
            logoImage = "logo",
            watchingAnime = "Watching anime",
            episode = { number, total -> if (total == null) "Episode $number" else "Episode $number of $total" },
            viewOnAniList = "View on AniList",
            watchOnSaikouNeo = "Watch on Saikou Neo",
        )

    private val site = DiscordButton("Watch on Saikou Neo", "https://saikou.tv")

    private val watching =
        DiscordWatching(
            title = "A Long Show Name",
            episode = 5,
            episodes = 28,
            coverUrl = "https://img.example/cover.jpg",
            aniListId = 154587,
            positionMillis = 724_000,
            durationMillis = 1_450_000,
        )

    private val now = 10_000_000L

    @Test
    fun everythingIsShownUntilYouChangeIt() {
        assertTrue(everything.title && everything.cover && everything.episode && everything.progress && everything.aniListButton)
    }

    @Test
    fun theStatusIsNamedAfterTheAppUntilYouChangeIt() {
        assertFalse(everything.showAsName)
        assertFalse(everything.namesTheShow)
        assertEquals("Saikou Neo", discordActivity(watching, everything, text, now).name)
    }

    @Test
    fun settingsSurviveTheirMap() {
        val changed =
            DiscordStatusSettings(title = false, showAsName = true, cover = true, episode = false, progress = true, aniListButton = false)

        assertEquals(changed, DiscordStatusSettings.fromMap(changed.toMap()))
    }

    @Test
    fun settingsSavedBeforeTheNameOptionKeepTheAppName() {
        val saved = mapOf("title" to true, "cover" to true, "episode" to true, "progress" to true, "aniList" to true)

        assertFalse(DiscordStatusSettings.fromMap(saved).showAsName)
    }

    @Test
    fun namedAfterTheShowTheStatusIsTheShowsName() {
        val activity = discordActivity(watching, DiscordStatusSettings(showAsName = true), text, now)

        assertEquals("A Long Show Name", activity.name)
        assertEquals("A Long Show Name", activity.details)
    }

    @Test
    fun whileTheTitleIsHiddenTheStatusKeepsTheAppName() {
        val settings = DiscordStatusSettings(title = false, showAsName = true)

        val activity = discordActivity(watching, settings, text, now)

        assertEquals("Saikou Neo", activity.name)
        assertFalse(settings.namesTheShow)
        assertFalse(activity.toString().contains("A Long Show Name"))
    }

    @Test
    fun aMissingSettingKeepsItsDefaultAndAnUnknownOneIsIgnored() {
        val read = DiscordStatusSettings.fromMap(mapOf("title" to false, "sparkles" to false))

        assertEquals(DiscordStatusSettings(title = false), read)
    }

    @Test
    fun everythingShownNamesTheShowEpisodeCoverTimeAndAniList() {
        val activity = discordActivity(watching, everything, text, now)

        assertEquals("Saikou Neo", activity.name)
        assertEquals("A Long Show Name", activity.details)
        assertEquals("Episode 5 of 28", activity.state)
        assertEquals("https://img.example/cover.jpg", activity.largeImage)
        assertEquals("logo", activity.smallImage)
        assertEquals(now - 724_000, activity.startMillis)
        assertEquals(now - 724_000 + 1_450_000, activity.endMillis)
        assertEquals(listOf(site, DiscordButton("View on AniList", "https://anilist.co/anime/154587")), activity.buttons)
    }

    @Test
    fun titleAndCoverHiddenSaysWatchingAnimeWithTheLogo() {
        val activity = discordActivity(watching, titleAndCoverHidden, text, now)

        assertEquals("Watching anime", activity.details)
        assertEquals("logo", activity.largeImage)
        assertNull(activity.smallImage)
        assertFalse(activity.toString().contains("A Long Show Name"))
        assertFalse(activity.toString().contains("cover.jpg"))
    }

    @Test
    fun hidingTheTitleAlsoHidesTheAniListButtonThatWouldNameTheShow() {
        val activity = discordActivity(watching, DiscordStatusSettings(title = false, aniListButton = true), text, now)

        assertEquals(listOf(site), activity.buttons)
        assertFalse(DiscordStatusSettings(title = false).showsAniListButton)
        assertTrue(everything.showsAniListButton)
    }

    @Test
    fun theEpisodeAndProgressCanBeHidden() {
        val activity = discordActivity(watching, DiscordStatusSettings(episode = false, progress = false), text, now)

        assertNull(activity.state)
        assertNull(activity.startMillis)
        assertNull(activity.endMillis)
    }

    @Test
    fun whatIsNotKnownIsLeftOut() {
        val unknown = DiscordWatching(title = "Show", episode = 3)

        val activity = discordActivity(unknown, everything, text, now)

        assertEquals("Episode 3", activity.state)
        assertEquals("logo", activity.largeImage)
        assertNull(activity.smallImage)
        assertNull(activity.startMillis)
        assertNull(activity.endMillis)
        assertEquals(listOf(site), activity.buttons)
    }

    // #777: the site button is always there and goes first, as Discord shows two at most.
    @Test
    fun withTheAniListButtonOffOnlyTheSiteButtonShows() {
        val activity = discordActivity(watching, DiscordStatusSettings(aniListButton = false), text, now)

        assertEquals(listOf(site), activity.buttons)
    }

    // #777: hovering the cover names the show, or says Watching anime while the title is hidden, and the logo names the app.
    @Test
    fun theCoverAndLogoHaveHoverText() {
        val shown = discordActivity(watching, everything, text, now)
        assertEquals("A Long Show Name", shown.largeText)
        assertEquals("Saikou Neo", shown.smallText)

        val titleHidden = discordActivity(watching, DiscordStatusSettings(title = false), text, now)
        assertEquals("Watching anime", titleHidden.largeText)
        assertEquals("Saikou Neo", titleHidden.smallText)
        assertFalse(titleHidden.toString().contains("A Long Show Name"))
    }

    @Test
    fun theLogoInPlaceOfTheCoverNamesTheApp() {
        val activity = discordActivity(watching, DiscordStatusSettings(cover = false), text, now)

        assertEquals("logo", activity.largeImage)
        assertEquals("Saikou Neo", activity.largeText)
        assertNull(activity.smallText)
    }

    @Test
    fun aKnownPositionWithoutALengthCountsUpOnly() {
        val activity = discordActivity(watching.copy(durationMillis = null), everything, text, now)

        assertEquals(now - 724_000, activity.startMillis)
        assertNull(activity.endMillis)
    }
}
