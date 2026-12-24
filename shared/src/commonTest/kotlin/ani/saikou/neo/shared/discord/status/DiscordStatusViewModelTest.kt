package ani.saikou.neo.shared.discord.status

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okio.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DiscordStatusViewModelTest {
    private val main = StandardTestDispatcher()

    private class MemoryStore(
        var saved: PhoneDiscordSettings,
    ) : DiscordSettingsStore {
        override fun read() = saved

        override fun save(settings: PhoneDiscordSettings) {
            saved = settings
        }
    }

    private val sample =
        DiscordWatching(
            title = "Sample Show",
            episode = 5,
            episodes = 28,
            coverUrl = "cover",
            aniListId = 154587,
            positionMillis = 724_000,
            durationMillis = 1_450_000,
        )

    private val text =
        DiscordStatusText(
            appName = "Saikou Neo",
            logoImage = "logo",
            watchingAnime = "Watching anime",
            episode = { number, total -> "Episode $number of $total" },
            viewOnAniList = "View on AniList",
            watchOnSaikouNeo = "Watch on Saikou Neo",
            episodeTitled = { episode, title -> "$episode · $title" },
        )

    private val names = mapOf(LIVING_ROOM to "Living room TV", DEN to "Den Fire TV", BEDROOM to "Bedroom TV")
    private val outOfReach = mutableSetOf<String>()
    private val sent = mutableMapOf<String, DiscordStatusSettings>()
    private var gate: CompletableDeferred<Unit>? = null
    private val store = MemoryStore(PhoneDiscordSettings(tvs = mapOf(LIVING_ROOM to null, DEN to null)))

    @BeforeTest
    fun useTestMain() = Dispatchers.setMain(main)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private fun TestScope.model(): DiscordStatusViewModel {
        val sync =
            DiscordSettingsSync(store, main) { tvId, settings ->
                gate?.await()
                if (tvId in outOfReach) throw IOException("Out of reach")
                sent[tvId] = settings
                true
            }
        return DiscordStatusViewModel(sync, sample, text, tvNames = { names }, now = { NOW })
    }

    @Test
    fun thePreviewShowsEverythingAtFirst() =
        runTest(main) {
            val model = model()

            val preview = model.state.value.preview
            assertEquals("Sample Show", preview.details)
            assertEquals("Episode 5 of 28", preview.state)
            assertEquals("cover", preview.largeImage)
            assertEquals(NOW - 724_000, preview.startMillis)
            assertEquals(listOf("Watch on Saikou Neo", "View on AniList"), preview.buttons.map { it.label })
            assertEquals(NOW, model.state.value.previewNowMillis)
        }

    @Test
    fun eachSwitchChangesThePreviewStraightAway() {
        val model = runTestModel()

        model.choose(DiscordStatusOption.Title, false)
        assertEquals("Watching anime", model.state.value.preview.details)
        model.choose(DiscordStatusOption.Cover, false)
        assertEquals("logo", model.state.value.preview.largeImage)
        model.choose(DiscordStatusOption.Episode, false)
        assertNull(model.state.value.preview.state)
        model.choose(DiscordStatusOption.Progress, false)
        assertNull(model.state.value.preview.startMillis)
    }

    @Test
    fun theAniListButtonGoesWithItsSwitch() {
        val model = runTestModel()

        model.choose(DiscordStatusOption.AniListButton, false)

        assertEquals(
            listOf("Watch on Saikou Neo"),
            model.state.value.preview.buttons
                .map { it.label },
        )
        assertFalse(model.state.value.settings.aniListButton)
    }

    @Test
    fun theNameSwitchNamesThePreviewAfterTheShow() {
        val model = runTestModel()
        assertEquals("Saikou Neo", model.state.value.preview.name)

        model.choose(DiscordStatusOption.ShowAsName, true)
        assertEquals("Sample Show", model.state.value.preview.name)
        assertTrue(model.state.value.settings.showAsName)

        model.choose(DiscordStatusOption.Title, false)
        assertEquals("Saikou Neo", model.state.value.preview.name)
    }

    @Test
    fun hidingTheTitleHidesTheButtonAndShowingItBringsItBack() {
        val model = runTestModel()

        model.choose(DiscordStatusOption.Title, false)
        assertEquals(
            listOf("Watch on Saikou Neo"),
            model.state.value.preview.buttons
                .map { it.label },
        )
        model.choose(DiscordStatusOption.Title, true)

        assertEquals(2, model.state.value.preview.buttons.size)
    }

    @Test
    fun aChangeGoesToEveryConnectedTv() =
        runTest(main) {
            val model = model()
            advanceUntilIdle()

            model.choose(DiscordStatusOption.Cover, false)
            advanceUntilIdle()

            val hidden = DiscordStatusSettings(cover = false)
            assertEquals(mapOf(LIVING_ROOM to hidden, DEN to hidden), sent)
            assertEquals(hidden, store.saved.settings)
        }

    @Test
    fun quickChangesAllReachTheTvs() =
        runTest(main) {
            val model = model()
            advanceUntilIdle()

            model.choose(DiscordStatusOption.Title, false)
            model.choose(DiscordStatusOption.Cover, false)
            model.choose(DiscordStatusOption.Episode, false)
            advanceUntilIdle()

            val latest = DiscordStatusSettings(title = false, cover = false, episode = false)
            assertEquals(latest, store.saved.settings)
            assertEquals(latest, sent[LIVING_ROOM])
        }

    // #778
    @Test
    fun theMemberListEpisodeTitleAndLinksEachTurnOnInThePreviewAndReachTheTv() =
        runTest(main) {
            val model = model()
            advanceUntilIdle()

            model.choose(DiscordStatusOption.TitleInMemberList, true)
            model.choose(DiscordStatusOption.EpisodeTitle, true)
            model.choose(DiscordStatusOption.Links, true)
            advanceUntilIdle()

            val chosen = DiscordStatusSettings(titleInMemberList = true, episodeTitle = true, links = true)
            assertEquals(chosen, model.state.value.settings)
            assertEquals("Sample Show", model.state.value.preview.memberListName)
            assertEquals(chosen, sent[LIVING_ROOM])
        }

    @Test
    fun yourTvsListsOnlyConnectedTvsByName() =
        runTest(main) {
            val model = model()
            advanceUntilIdle()

            assertEquals(
                listOf(LIVING_ROOM, DEN),
                model.state.value.tvs
                    .map { it.id },
            )
            assertEquals(
                listOf("Living room TV", "Den Fire TV"),
                model.state.value.tvs
                    .map { it.name },
            )
        }

    @Test
    fun aConnectedTvThatIsNoLongerPairedIsLeftOut() =
        runTest(main) {
            store.saved = store.saved.copy(tvs = store.saved.tvs + ("gone" to null))
            val model = model()
            advanceUntilIdle()

            assertEquals(
                listOf(LIVING_ROOM, DEN),
                model.state.value.tvs
                    .map { it.id },
            )
        }

    @Test
    fun eachTvSaysWhetherItHasTheLatestSettings() =
        runTest(main) {
            outOfReach += DEN
            val model = model()
            advanceUntilIdle()

            assertEquals(
                listOf(TvSettingsSync.UpToDate, TvSettingsSync.Behind),
                model.state.value.tvs
                    .map { it.sync },
            )
        }

    @Test
    fun aTvGettingTheSettingsSaysSo() =
        runTest(main) {
            val model = model()
            advanceUntilIdle()
            gate = CompletableDeferred()

            model.choose(DiscordStatusOption.Progress, false)
            runCurrent()

            assertEquals(
                listOf(TvSettingsSync.Sending, TvSettingsSync.Sending),
                model.state.value.tvs
                    .map { it.sync },
            )
            gate?.complete(Unit)
            advanceUntilIdle()
            assertEquals(
                listOf(TvSettingsSync.UpToDate, TvSettingsSync.UpToDate),
                model.state.value.tvs
                    .map { it.sync },
            )
        }

    @Test
    fun openingAgainCatchesUpATvThatWasBehind() =
        runTest(main) {
            outOfReach += DEN
            val model = model()
            advanceUntilIdle()
            outOfReach.clear()

            model.refresh()
            advanceUntilIdle()

            assertEquals(
                listOf(TvSettingsSync.UpToDate, TvSettingsSync.UpToDate),
                model.state.value.tvs
                    .map { it.sync },
            )
        }

    private fun runTestModel(): DiscordStatusViewModel {
        lateinit var model: DiscordStatusViewModel
        runTest(main) {
            model = model()
            advanceUntilIdle()
        }
        return model
    }

    private companion object {
        const val LIVING_ROOM = "tv-1"
        const val DEN = "tv-2"
        const val BEDROOM = "tv-3"
        const val NOW = 1_800_000_000_000L
    }
}
