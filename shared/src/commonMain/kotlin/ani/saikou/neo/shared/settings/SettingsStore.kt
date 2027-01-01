package ani.saikou.neo.shared.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import ani.saikou.neo.shared.account.ShowAnswers
import ani.saikou.neo.shared.catalogue.ShowFormat
import ani.saikou.neo.shared.home.HomeRow
import ani.saikou.neo.shared.library.LibraryChoice
import ani.saikou.neo.shared.library.LibraryChoices
import ani.saikou.neo.shared.sources.UpdateCheckTimes
import ani.saikou.neo.shared.update.ReleaseChannel
import ani.saikou.neo.shared.update.UpdateChannelChoice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import okio.Path.Companion.toPath

private val UnairedAnime = booleanPreferencesKey("show_unaired_anime")
private val UpcomingEpisodes = booleanPreferencesKey("show_upcoming_episodes")
private val HideSpoilers = booleanPreferencesKey("hide_spoilers")

// Slow TV mode, removed in #565. A change clears it from TVs that saved it.
private val SlowTv = booleanPreferencesKey("slow_tv")
private val SubOrDubKey = stringPreferencesKey("sub_or_dub")
private val ScheduleRaw = booleanPreferencesKey("schedule_raw_episodes")
private val ScheduleDubs = booleanPreferencesKey("schedule_dubs")
private val ScheduleFormats = stringPreferencesKey("schedule_formats")
private val ScheduleChinese = booleanPreferencesKey("schedule_chinese_animation")
private val ScheduleShort = booleanPreferencesKey("schedule_short_episodes")
private val UpdateAniListKey = stringPreferencesKey("update_anilist")
private val PrivateMode = booleanPreferencesKey("private_mode")
private val StillWatchingKey = stringPreferencesKey("still_watching")
private val CrashReportsKey = booleanPreferencesKey("crash_reports")
private val SourcesCheckedKey = longPreferencesKey("sources_checked_at")
private val UpdateChannelKey = stringPreferencesKey("update_channel")
private val SkipOpeningsKey = stringPreferencesKey("skip_openings")
private val SkipEndingsKey = stringPreferencesKey("skip_endings")
private val NextEpisodeKey = stringPreferencesKey("next_episode")
private val RewindKey = stringPreferencesKey("rewind_on_resume")
private val AudioKey = stringPreferencesKey("default_audio")
private val SubtitlesKey = stringPreferencesKey("default_subtitles")
private val SubtitleLanguageKey = stringPreferencesKey("subtitle_language")
private val QualityKey = stringPreferencesKey("default_quality")
private val SpotlightKey = stringPreferencesKey("home_spotlight")

// The rows turned off, so a row added in a later version starts out on.
private val HiddenHomeRows = stringSetPreferencesKey("home_rows_hidden")
private val OpenOnKey = stringPreferencesKey("open_on")
private val TitleArtwork = booleanPreferencesKey("title_artwork")
private val MoveLess = booleanPreferencesKey("move_less")
private val ClockKey = stringPreferencesKey("clock")
private val WeekStartKey = stringPreferencesKey("week_start")
private val LibraryListKey = stringPreferencesKey("library_list")
private val LibraryFilterKey = stringPreferencesKey("library_filter")
private val LibrarySortKey = stringPreferencesKey("library_sort")
private val SetupDoneKey = booleanPreferencesKey("setup_done")

// Each "user:show=yes" or "user:show=no", one per show and user.
private val ShowAnswersKey = stringSetPreferencesKey("anilist_show_answers")

/**
 * Keeps [Settings] in a file, so they're there after the app restarts. Only one store may have a file open at a time,
 * so the app makes one and shares it.
 */
public class SettingsStore private constructor(
    private val dataStore: DataStore<Preferences>,
) : ShowAnswers,
    UpdateCheckTimes,
    UpdateChannelChoice,
    LibraryChoices {
    /** The settings now, and again each time one changes. A setting never changed reads as its default. */
    public val settings: Flow<Settings> =
        dataStore.data.map { it.toSettings() }

    /** Saves the settings [change] makes to the ones now. */
    public suspend fun update(change: (Settings) -> Settings) {
        dataStore.edit { saved ->
            val changed = change(saved.toSettings())
            saved[UnairedAnime] = changed.showUnairedAnime
            saved[UpcomingEpisodes] = changed.showUpcomingEpisodes
            saved[HideSpoilers] = changed.hideSpoilers
            saved.remove(SlowTv)
            saved[SubOrDubKey] = changed.subOrDub.name
            saved[ScheduleRaw] = changed.schedule.rawEpisodes
            saved[ScheduleDubs] = changed.schedule.dubs
            saved[ScheduleFormats] = changed.schedule.formats.joinToString(",") { it.name }
            saved[ScheduleChinese] = changed.schedule.chineseAnimation
            saved[ScheduleShort] = changed.schedule.shortEpisodes
            saved[UpdateAniListKey] = changed.updateAniList.name
            saved[PrivateMode] = changed.privateMode
            saved[StillWatchingKey] = changed.stillWatching.name
            saved[CrashReportsKey] = changed.crashReports
            saved[SkipOpeningsKey] = changed.skipOpenings.name
            saved[SkipEndingsKey] = changed.skipEndings.name
            saved[NextEpisodeKey] = changed.nextEpisode.name
            saved[RewindKey] = changed.rewind.name
            saved[AudioKey] = changed.audio.name
            saved[SubtitlesKey] = changed.subtitles.name
            saved[SubtitleLanguageKey] = changed.subtitleLanguage.name
            saved[QualityKey] = changed.quality.name
            saved[SpotlightKey] = changed.spotlight.name
            saved[HiddenHomeRows] = (HomeRow.entries - changed.homeRows).map { it.name }.toSet()
            saved[OpenOnKey] = changed.openOn.name
            saved[TitleArtwork] = changed.titleArtwork
            saved[MoveLess] = changed.moveLess
            saved[ClockKey] = changed.clock.name
            saved[WeekStartKey] = changed.schedule.weekStart.name
        }
    }

    /** Whether first-run setup was finished or skipped. A new install, or one updated from before setup, reads false. */
    public val setupDone: Flow<Boolean> =
        dataStore.data.map { it[SetupDoneKey] ?: false }

    public suspend fun setSetupDone(done: Boolean) {
        dataStore.edit { it[SetupDoneKey] = done }
    }

    override suspend fun answer(
        userId: Int,
        animeId: Int,
    ): Boolean? = dataStore.data.first().answer(userId, animeId)

    /** Whether finishing an episode of [animeId] here goes to [userId]'s AniList list, and again each time that changes. */
    public fun sendsWatching(
        userId: Int,
        animeId: Int,
    ): Flow<Boolean> = dataStore.data.map { it.toSettings().updateAniList.sends(it.answer(userId, animeId)) }.distinctUntilChanged()

    override suspend fun save(
        userId: Int,
        animeId: Int,
        update: Boolean,
    ) {
        val key = "$userId:$animeId="
        dataStore.edit { saved ->
            val others = saved[ShowAnswersKey].orEmpty().filterNot { it.startsWith(key) }
            saved[ShowAnswersKey] = others.toSet() + (key + if (update) YES else NO)
        }
    }

    override suspend fun lastChecked(): Long? = dataStore.data.first()[SourcesCheckedKey]

    override suspend fun checked(at: Long) {
        dataStore.edit { it[SourcesCheckedKey] = at }
    }

    override suspend fun updateChannel(): ReleaseChannel? =
        dataStore.data.first()[UpdateChannelKey]?.let { saved -> ReleaseChannel.entries.firstOrNull { it.name == saved } }

    override suspend fun saveUpdateChannel(channel: ReleaseChannel) {
        dataStore.edit { it[UpdateChannelKey] = channel.name }
    }

    override suspend fun libraryChoice(): LibraryChoice? {
        val saved = dataStore.data.first()
        if (LibraryListKey !in saved && LibraryFilterKey !in saved && LibrarySortKey !in saved) return null
        val defaults = LibraryChoice()
        return LibraryChoice(
            list = saved.read(LibraryListKey, defaults.list),
            filter = saved.read(LibraryFilterKey, defaults.filter),
            sort = saved.read(LibrarySortKey, defaults.sort),
        )
    }

    override suspend fun saveLibraryChoice(choice: LibraryChoice) {
        dataStore.edit {
            it[LibraryListKey] = choice.list.name
            it[LibraryFilterKey] = choice.filter.name
            it[LibrarySortKey] = choice.sort.name
        }
    }

    /** The subtitle settings now, and again each time one changes. They're kept apart from [settings]. */
    public val subtitles: Flow<SubtitleSettings> =
        dataStore.data.map { it.toSubtitleSettings() }

    /** Saves the subtitle settings [change] makes to the ones now. Changing them to [SubtitleSettings] resets them. */
    public suspend fun updateSubtitles(change: (SubtitleSettings) -> SubtitleSettings) {
        dataStore.edit { saved -> saved.putSubtitleSettings(change(saved.toSubtitleSettings())) }
    }

    public companion object {
        /** A store kept in the file at [path], which reads and writes in [scope] until that ends. */
        public fun at(
            path: String,
            scope: CoroutineScope,
        ): SettingsStore = SettingsStore(PreferenceDataStoreFactory.createWithPath(scope = scope) { path.toPath() })
    }
}

private fun Preferences.answer(
    userId: Int,
    animeId: Int,
): Boolean? {
    val key = "$userId:$animeId="
    val kept = this[ShowAnswersKey]?.firstOrNull { it.startsWith(key) } ?: return null
    return kept.removePrefix(key) == YES
}

private fun Preferences.toSettings(): Settings {
    val defaults = Settings()
    return Settings(
        showUnairedAnime = this[UnairedAnime] ?: defaults.showUnairedAnime,
        showUpcomingEpisodes = this[UpcomingEpisodes] ?: defaults.showUpcomingEpisodes,
        hideSpoilers = this[HideSpoilers] ?: defaults.hideSpoilers,
        subOrDub = SubOrDub.entries.firstOrNull { it.name == this[SubOrDubKey] } ?: defaults.subOrDub,
        schedule = toScheduleSettings(),
        updateAniList = UpdateAniList.entries.firstOrNull { it.name == this[UpdateAniListKey] } ?: defaults.updateAniList,
        privateMode = this[PrivateMode] ?: defaults.privateMode,
        stillWatching = StillWatching.entries.firstOrNull { it.name == this[StillWatchingKey] } ?: defaults.stillWatching,
        crashReports = this[CrashReportsKey] ?: defaults.crashReports,
        skipOpenings = read(SkipOpeningsKey, defaults.skipOpenings),
        skipEndings = read(SkipEndingsKey, defaults.skipEndings),
        nextEpisode = read(NextEpisodeKey, defaults.nextEpisode),
        rewind = read(RewindKey, defaults.rewind),
        audio = read(AudioKey, defaults.audio),
        subtitles = read(SubtitlesKey, defaults.subtitles),
        subtitleLanguage = read(SubtitleLanguageKey, defaults.subtitleLanguage),
        quality = read(QualityKey, defaults.quality),
        spotlight = read(SpotlightKey, defaults.spotlight),
        // At least one row stays on, so none left means the default.
        homeRows =
            this[HiddenHomeRows]
                ?.let { hidden -> HomeRow.entries.filter { it.name !in hidden }.toSet() }
                ?.takeIf { it.isNotEmpty() }
                ?: defaults.homeRows,
        openOn = read(OpenOnKey, defaults.openOn),
        titleArtwork = this[TitleArtwork] ?: defaults.titleArtwork,
        moveLess = this[MoveLess] ?: defaults.moveLess,
        clock = read(ClockKey, defaults.clock),
    )
}

// The value saved by name under [key], or [default] when there's none or it's no longer a choice.
private inline fun <reified E : Enum<E>> Preferences.read(
    key: Preferences.Key<String>,
    default: E,
): E = enumValues<E>().firstOrNull { it.name == this[key] } ?: default

private const val YES = "yes"
private const val NO = "no"

private fun Preferences.toScheduleSettings(): ScheduleSettings {
    val defaults = ScheduleSettings()
    val formats = this[ScheduleFormats]?.split(",")?.mapNotNull { name -> ShowFormat.entries.firstOrNull { it.name == name } }?.toSet()
    return ScheduleSettings(
        rawEpisodes = this[ScheduleRaw] ?: defaults.rawEpisodes,
        dubs = this[ScheduleDubs] ?: defaults.dubs,
        // At least one format stays on, so none read means the default.
        formats = formats?.takeIf { it.isNotEmpty() } ?: defaults.formats,
        chineseAnimation = this[ScheduleChinese] ?: defaults.chineseAnimation,
        shortEpisodes = this[ScheduleShort] ?: defaults.shortEpisodes,
        weekStart = read(WeekStartKey, defaults.weekStart),
    )
}
