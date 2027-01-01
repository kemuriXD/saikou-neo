package ani.saikou.neo.shared.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import ani.saikou.neo.shared.catalogue.ShowFormat
import ani.saikou.neo.shared.home.HomeRow
import ani.saikou.neo.shared.library.LibraryChoice
import ani.saikou.neo.shared.library.LibraryFilter
import ani.saikou.neo.shared.library.LibraryList
import ani.saikou.neo.shared.library.LibrarySort
import ani.saikou.neo.shared.playback.SkipChoice
import ani.saikou.neo.shared.update.ReleaseChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toPath
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SettingsStoreTest {
    private val folder = createTempDirectory("settings").toFile()
    private val file = File(folder, "settings.preferences_pb")
    private val scopes = mutableListOf<CoroutineScope>()

    // Each store gets its own scope, so closing one lets another open the same file, as after a restart.
    private fun store(): Pair<SettingsStore, CoroutineScope> {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        scopes += scope
        return SettingsStore.at(file.absolutePath, scope) to scope
    }

    @AfterTest
    fun cleanUp() {
        scopes.forEach { it.cancel() }
        folder.deleteRecursively()
    }

    @Test
    fun aNewInstallHasNotDoneSetup() =
        runBlocking {
            val (store, _) = store()

            assertFalse(store.setupDone.first())
        }

    @Test
    fun anUpdateFromAnAlphaHasNotDoneSetup() =
        runBlocking {
            val (before, scope) = store()
            before.update { it.copy(subOrDub = SubOrDub.DUB) }
            scope.coroutineContext.job.cancelAndJoin()

            val (after, _) = store()

            assertFalse(after.setupDone.first())
        }

    @Test
    fun setupStaysDoneAfterARestartAndASettingsChange() =
        runBlocking {
            val (before, scope) = store()
            before.setSetupDone(true)
            before.update { it.copy(privateMode = true) }
            scope.coroutineContext.job.cancelAndJoin()

            val (after, _) = store()

            assertTrue(after.setupDone.first())
        }

    @Test
    fun aNewInstallHasTheDefaults() =
        runBlocking {
            val (store, _) = store()

            assertEquals(
                Settings(showUnairedAnime = false, showUpcomingEpisodes = true, privateMode = false, subOrDub = SubOrDub.BOTH),
                store.settings.first(),
            )
        }

    @Test
    fun aChangeIsKeptAfterARestart() =
        runBlocking {
            val (first, scope) = store()
            first.update { it.copy(showUnairedAnime = true, privateMode = true, subOrDub = SubOrDub.DUB) }
            // DataStore lets the file go once its scope ends.
            scope.coroutineContext.job.cancelAndJoin()

            val (second, _) = store()

            assertEquals(
                Settings(showUnairedAnime = true, showUpcomingEpisodes = true, privateMode = true, subOrDub = SubOrDub.DUB),
                second.settings.first(),
            )
        }

    @Test
    fun playbackSettingsStartAsThePlayerDidAndKeepTheirChoice() =
        runBlocking {
            val defaults = Settings()
            assertEquals(SkipChoice.Ask, defaults.skipOpenings)
            assertEquals(SkipChoice.Ask, defaults.skipEndings)
            assertEquals(NextEpisode.AFTER_10, defaults.nextEpisode)
            assertEquals(Rewind.S5, defaults.rewind)
            assertEquals(AudioDefault.SERVER, defaults.audio)
            assertEquals(SubtitlesDefault.ON, defaults.subtitles)
            assertEquals(SubtitleLanguage.SERVER, defaults.subtitleLanguage)
            assertEquals(QualityDefault.BEST, defaults.quality)
            val (first, scope) = store()
            val chosen =
                defaults.copy(
                    skipOpenings = SkipChoice.SkipOnItsOwn,
                    skipEndings = SkipChoice.Never,
                    nextEpisode = NextEpisode.OFF,
                    rewind = Rewind.S15,
                    audio = AudioDefault.JAPANESE,
                    subtitles = SubtitlesDefault.OFF,
                    subtitleLanguage = SubtitleLanguage.SPANISH,
                    quality = QualityDefault.P720,
                )
            first.update { chosen }
            scope.coroutineContext.job.cancelAndJoin()

            val (second, _) = store()

            assertEquals(chosen, second.settings.first())
        }

    @Test
    fun crashReportsAreOnForANewInstallAndKeepTheirChoice() =
        runBlocking {
            assertEquals(true, Settings().crashReports)
            val (first, scope) = store()
            assertEquals(true, first.settings.first().crashReports)
            first.update { it.copy(crashReports = false) }
            scope.coroutineContext.job.cancelAndJoin()

            val (second, _) = store()

            assertEquals(false, second.settings.first().crashReports)
        }

    @Test
    fun theUpdateChannelIsKeptAfterARestart() =
        runBlocking {
            val (first, scope) = store()
            assertNull(first.updateChannel())
            first.saveUpdateChannel(ReleaseChannel.BETA)
            scope.coroutineContext.job.cancelAndJoin()

            val (second, _) = store()

            assertEquals(ReleaseChannel.BETA, second.updateChannel())
        }

    @Test
    fun theLibraryListFilterAndSortAreKeptAfterARestart() =
        runBlocking {
            val (first, scope) = store()
            assertNull(first.libraryChoice())
            val chosen = LibraryChoice(LibraryList.PAUSED, LibraryFilter.NEW_EPISODE, LibrarySort.SCORE)
            first.saveLibraryChoice(chosen)
            scope.coroutineContext.job.cancelAndJoin()

            val (second, _) = store()

            assertEquals(chosen, second.libraryChoice())
        }

    @Test
    fun aLibraryChoiceThatIsNoLongerOneReadsAsTheDefault() =
        runBlocking {
            val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
            val dataStore = PreferenceDataStoreFactory.createWithPath(scope = scope) { file.absolutePath.toPath() }
            dataStore.edit {
                it[stringPreferencesKey("library_list")] = "FAVOURITES"
                it[stringPreferencesKey("library_filter")] = "AIRING"
                it[stringPreferencesKey("library_sort")] = "RANDOM"
            }
            scope.coroutineContext.job.cancelAndJoin()

            val (store, _) = store()

            assertEquals(LibraryChoice(LibraryList.WATCHING, LibraryFilter.AIRING, LibrarySort.LAST_WATCHED), store.libraryChoice())
        }

    @Test
    fun aNewInstallHasTheScheduleDefaults() =
        runBlocking {
            val (store, _) = store()

            assertEquals(
                ScheduleSettings(
                    rawEpisodes = true,
                    dubs = true,
                    formats = ShowFormat.entries.toSet(),
                    chineseAnimation = false,
                    shortEpisodes = true,
                ),
                store.settings.first().schedule,
            )
        }

    @Test
    fun everyScheduleSettingIsKeptAfterARestart() =
        runBlocking {
            val (first, scope) = store()
            val changed =
                ScheduleSettings(
                    rawEpisodes = false,
                    dubs = false,
                    formats = setOf(ShowFormat.TV, ShowFormat.MOVIE),
                    chineseAnimation = true,
                    shortEpisodes = false,
                )
            first.update { it.copy(schedule = changed) }
            scope.coroutineContext.job.cancelAndJoin()

            val (second, _) = store()

            assertEquals(Settings(schedule = changed), second.settings.first())
        }

    @Test
    fun theLastFormatStaysOn() {
        val tvOnly = ScheduleSettings(formats = setOf(ShowFormat.TV))

        assertEquals(tvOnly, tvOnly.withFormat(ShowFormat.TV, on = false))
        assertEquals(setOf(ShowFormat.TV, ShowFormat.OVA), tvOnly.withFormat(ShowFormat.OVA, on = true).formats)
        assertEquals(setOf(ShowFormat.OVA), tvOnly.withFormat(ShowFormat.OVA, on = true).withFormat(ShowFormat.TV, on = false).formats)
    }

    @Test
    fun noFormatsSavedReadsAsEveryFormat() =
        runBlocking {
            val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
            val dataStore = PreferenceDataStoreFactory.createWithPath(scope = scope) { file.absolutePath.toPath() }
            dataStore.edit { it[stringPreferencesKey("schedule_formats")] = "BOOK," }
            dataStore.data.first()
            scope.coroutineContext.job.cancelAndJoin()

            val (store, _) = store()

            assertEquals(
                ShowFormat.entries.toSet(),
                store.settings
                    .first()
                    .schedule.formats,
            )
        }

    @Test
    fun aNewInstallHasTheSubtitleDefaults() =
        runBlocking {
            val (store, _) = store()

            assertEquals(SubtitleSettings(), store.subtitles.first())
        }

    @Test
    fun everySubtitleSettingIsKeptAfterARestart() =
        runBlocking {
            val (first, scope) = store()
            first.updateSubtitles { everySubtitleSettingChanged }
            scope.coroutineContext.job.cancelAndJoin()

            val (second, _) = store()

            assertEquals(everySubtitleSettingChanged, second.subtitles.first())
        }

    @Test
    fun resettingSubtitlesLeavesOtherSettingsAlone() =
        runBlocking {
            val (store, _) = store()
            store.update { it.copy(showUnairedAnime = true) }
            store.updateSubtitles { everySubtitleSettingChanged }

            store.updateSubtitles { SubtitleSettings() }

            assertEquals(SubtitleSettings(), store.subtitles.first())
            assertEquals(Settings(showUnairedAnime = true), store.settings.first())
        }

    @Test
    fun aSubtitleValueThatCantBeReadIsItsDefault() =
        runBlocking {
            val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
            val dataStore = PreferenceDataStoreFactory.createWithPath(scope = scope) { file.absolutePath.toPath() }
            dataStore.edit {
                it[stringPreferencesKey("subtitle_size")] = "P999"
                it[stringPreferencesKey("subtitle_look")] = "mine:2"
                it[stringPreferencesKey("subtitle_position")] = "TOP"
                it[stringPreferencesKey("subtitle_mine_1")] = "PURPLE;P75;-;false"
            }
            dataStore.data.first()
            scope.coroutineContext.job.cancelAndJoin()

            val (store, _) = store()
            val subtitles = store.subtitles.first()

            assertEquals(SubtitleSize.P100, subtitles.size)
            // My look 2 doesn't exist, so Classic is in use.
            assertEquals(LookId.BuiltIn(BuiltInLook.CLASSIC), subtitles.look)
            assertEquals(SubtitlePosition.TOP, subtitles.position)
            assertEquals(LookStyle(textOpacity = Opacity.P75, bold = false), subtitles.myLooks[1])
        }

    // #565 removed Slow TV mode. A TV that had it saved drops it the next time a setting changes.
    @Test
    fun aSavedSlowTvModeIsDroppedOnTheNextChange() =
        runBlocking {
            val slowTv = booleanPreferencesKey("slow_tv")
            val oldScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
            val old = PreferenceDataStoreFactory.createWithPath(scope = oldScope) { file.absolutePath.toPath() }
            old.edit { it[slowTv] = true }
            oldScope.coroutineContext.job.cancelAndJoin()

            val (store, scope) = store()
            store.update { it.copy(showUnairedAnime = true) }
            scope.coroutineContext.job.cancelAndJoin()

            val readScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
            scopes += readScope
            val saved = PreferenceDataStoreFactory.createWithPath(scope = readScope) { file.absolutePath.toPath() }.data.first()
            assertNull(saved[slowTv])
        }

    @Test
    fun theAniListSettingsAreKeptAfterARestart() =
        runBlocking {
            val (first, scope) = store()
            assertEquals(UpdateAniList.ALWAYS, first.settings.first().updateAniList)
            first.update { it.copy(updateAniList = UpdateAniList.ASK, privateMode = true) }
            scope.coroutineContext.job.cancelAndJoin()

            val (second, _) = store()

            assertEquals(Settings(updateAniList = UpdateAniList.ASK, privateMode = true), second.settings.first())
        }

    @Test
    fun stillWatchingStartsAfterTwoAndIsKeptAfterARestart() =
        runBlocking {
            val (first, scope) = store()
            assertEquals(StillWatching.AFTER_2, first.settings.first().stillWatching)
            first.update { it.copy(stillWatching = StillWatching.NEVER) }
            scope.coroutineContext.job.cancelAndJoin()

            val (second, _) = store()

            assertEquals(Settings(stillWatching = StillWatching.NEVER), second.settings.first())
        }

    @Test
    fun aShowsAnswerIsKeptForItsUserAfterARestart() =
        runBlocking {
            val (first, scope) = store()
            assertNull(first.answer(userId = 1, animeId = 101))
            first.save(userId = 1, animeId = 101, update = true)
            first.save(userId = 1, animeId = 202, update = false)
            first.save(userId = 1, animeId = 202, update = true)
            first.save(userId = 2, animeId = 101, update = false)
            scope.coroutineContext.job.cancelAndJoin()

            val (second, _) = store()

            assertEquals(true, second.answer(userId = 1, animeId = 101))
            assertEquals(true, second.answer(userId = 1, animeId = 202))
            assertEquals(false, second.answer(userId = 2, animeId = 101))
            assertNull(second.answer(userId = 2, animeId = 202))
        }

    // #722: Details shows this TV's finished episodes for a show AniList doesn't hear about.
    @Test
    fun watchingGoesToAniListAlwaysOrForAShowAnsweredYes() =
        runBlocking {
            val (store, _) = store()
            assertTrue(store.sendsWatching(userId = 1, animeId = 101).first())

            store.update { it.copy(updateAniList = UpdateAniList.ASK) }
            assertFalse(store.sendsWatching(userId = 1, animeId = 101).first())
            store.save(userId = 1, animeId = 101, update = true)
            store.save(userId = 2, animeId = 101, update = false)
            assertTrue(store.sendsWatching(userId = 1, animeId = 101).first())
            assertFalse(store.sendsWatching(userId = 2, animeId = 101).first())

            store.update { it.copy(updateAniList = UpdateAniList.OFF) }
            assertFalse(store.sendsWatching(userId = 1, animeId = 101).first())
        }

    @Test
    fun eachSettingIsSavedOnItsOwn() =
        runBlocking {
            val (store, _) = store()

            store.update { it.copy(showUpcomingEpisodes = false) }

            assertEquals(Settings(showUpcomingEpisodes = false), store.settings.first())
        }

    @Test
    fun spoilersStayShownUntilTheyAreHidden() =
        runBlocking {
            val (store, _) = store()
            assertEquals(false, store.settings.first().hideSpoilers)

            store.update { it.copy(hideSpoilers = true) }

            assertEquals(Settings(hideSpoilers = true), store.settings.first())
        }

    private companion object {
        val mine = LookStyle(TextColour.CYAN, Opacity.P50, SubtitleFont.CASUAL, false, Edge.SUNKEN, EdgeThickness.THICK, EdgeColour.WHITE)

        // Every value away from its default, and a show title holding the separators.
        val everySubtitleSettingChanged =
            SubtitleSettings(
                look = LookId.Mine(2),
                size = SubtitleSize.P175,
                startFromTvTextSize = true,
                position = SubtitlePosition.RAISED,
                fineTunePercent = -3,
                styledSubtitles = StyledSubtitles.USE_MY_LOOK,
                mySizeOnStyled = false,
                changesWhileWatching = WhileWatching.THIS_SHOW_ONLY,
                hdrBrightness = HdrBrightness.P60,
                changedLooks =
                    mapOf(
                        BuiltInLook.BOXED to LookStyle(box = Box(BoxColour.WHITE, Opacity.P25), band = Band(BandColour.GREY, Opacity.P75)),
                    ),
                myLooks =
                    mapOf(
                        1 to mine,
                        2 to mine.copy(textColour = TextColour.RED, font = SubtitleFont.MONOSPACE),
                        3 to mine.copy(edge = Edge.RAISED, edgeThickness = EdgeThickness.THIN, edgeColour = EdgeColour.DARK_GREY),
                    ),
                shows =
                    mapOf(
                        21 to
                            ShowSubtitles("A show; with: separators", SubtitlePick(LookId.Mine(3), SubtitleSize.P60, SubtitlePosition.TOP)),
                        7 to
                            ShowSubtitles(
                                "Another",
                                SubtitlePick(LookId.BuiltIn(BuiltInLook.MATCH_TV), SubtitleSize.P200, SubtitlePosition.BOTTOM),
                            ),
                    ),
            )
    }

    @Test
    fun browsingSettingsStartAsHomeWasAndKeepTheirChoice() =
        runBlocking {
            val defaults = Settings()
            assertEquals(SpotlightChoice.CHANGES, defaults.spotlight)
            assertEquals(HomeRow.entries.toSet(), defaults.homeRows)
            assertEquals(StartScreen.HOME, defaults.openOn)
            assertEquals(true, defaults.titleArtwork)
            assertEquals(false, defaults.moveLess)
            val (first, scope) = store()
            assertEquals(defaults, first.settings.first())
            val chosen =
                defaults.copy(
                    spotlight = SpotlightChoice.STILL,
                    homeRows = setOf(HomeRow.TRENDING),
                    openOn = StartScreen.YOUR_LIST,
                    titleArtwork = false,
                    moveLess = true,
                )
            first.update { chosen }
            scope.coroutineContext.job.cancelAndJoin()

            val (second, _) = store()

            assertEquals(chosen, second.settings.first())
        }

    @Test
    fun theClockAndTheWeeksFirstDayStartAsTheyWereAndKeepTheirChoice() =
        runBlocking {
            assertEquals(ClockChoice.DEVICE, Settings().clock)
            assertEquals(WeekStart.MONDAY, Settings().schedule.weekStart)
            val (first, scope) = store()
            val chosen = Settings(clock = ClockChoice.HOURS_12, schedule = ScheduleSettings(weekStart = WeekStart.SUNDAY))
            first.update { chosen }
            scope.coroutineContext.job.cancelAndJoin()

            val (second, _) = store()

            assertEquals(chosen, second.settings.first())
        }
}
