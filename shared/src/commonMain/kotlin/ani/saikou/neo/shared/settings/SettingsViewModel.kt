package ani.saikou.neo.shared.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.saikou.neo.shared.playback.SkipChoice
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private val OffOn = listOf(false, true)

/** The settings the Settings screen lists, each with the values it can take, in the order they're offered. */
public enum class Setting(
    public val choices: List<Any>,
) {
    UNAIRED_ANIME(OffOn),
    UPCOMING_EPISODES(OffOn),
    HIDE_SPOILERS(OffOn),
    SUB_OR_DUB(SubOrDub.entries),
    CHINESE_ANIMATION(OffOn),
    SHORT_EPISODES(OffOn),
    UPDATE_ANILIST(UpdateAniList.entries),
    PRIVATE_MODE(OffOn),
    STILL_WATCHING(StillWatching.entries),
    SKIP_OPENINGS(SkipChoice.entries),
    SKIP_ENDINGS(SkipChoice.entries),
    NEXT_EPISODE(NextEpisode.entries),
    REWIND(Rewind.entries),
    AUDIO(AudioDefault.entries),
    SUBTITLES(SubtitlesDefault.entries),
    SUBTITLE_LANGUAGE(SubtitleLanguage.entries),
    QUALITY(QualityDefault.entries),
    CRASH_REPORTS(OffOn),
    SPOTLIGHT(SpotlightChoice.entries),
    OPEN_ON(StartScreen.entries),
    TITLE_ARTWORK(OffOn),
    MOVE_LESS(OffOn),
    CLOCK(ClockChoice.entries),
    WEEK_START(WeekStart.entries),
}

/** The value [setting] has now, one of its [Setting.choices]. */
public operator fun Settings.get(setting: Setting): Any =
    when (setting) {
        Setting.UNAIRED_ANIME -> showUnairedAnime
        Setting.UPCOMING_EPISODES -> showUpcomingEpisodes
        Setting.HIDE_SPOILERS -> hideSpoilers
        Setting.SUB_OR_DUB -> subOrDub
        Setting.CHINESE_ANIMATION -> schedule.chineseAnimation
        Setting.SHORT_EPISODES -> schedule.shortEpisodes
        Setting.UPDATE_ANILIST -> updateAniList
        Setting.PRIVATE_MODE -> privateMode
        Setting.STILL_WATCHING -> stillWatching
        Setting.SKIP_OPENINGS -> skipOpenings
        Setting.SKIP_ENDINGS -> skipEndings
        Setting.NEXT_EPISODE -> nextEpisode
        Setting.REWIND -> rewind
        Setting.AUDIO -> audio
        Setting.SUBTITLES -> subtitles
        Setting.SUBTITLE_LANGUAGE -> subtitleLanguage
        Setting.QUALITY -> quality
        Setting.CRASH_REPORTS -> crashReports
        Setting.SPOTLIGHT -> spotlight
        Setting.OPEN_ON -> openOn
        Setting.TITLE_ARTWORK -> titleArtwork
        Setting.MOVE_LESS -> moveLess
        Setting.CLOCK -> clock
        Setting.WEEK_START -> schedule.weekStart
    }

internal fun Settings.with(
    setting: Setting,
    value: Any,
): Settings =
    when (setting) {
        Setting.UNAIRED_ANIME -> copy(showUnairedAnime = value as Boolean)
        Setting.UPCOMING_EPISODES -> copy(showUpcomingEpisodes = value as Boolean)
        Setting.HIDE_SPOILERS -> copy(hideSpoilers = value as Boolean)
        Setting.SUB_OR_DUB -> copy(subOrDub = value as SubOrDub)
        Setting.CHINESE_ANIMATION -> copy(schedule = schedule.withChineseAnimation(value as Boolean))
        Setting.SHORT_EPISODES -> copy(schedule = schedule.withShortEpisodes(value as Boolean))
        Setting.UPDATE_ANILIST -> copy(updateAniList = value as UpdateAniList)
        Setting.PRIVATE_MODE -> copy(privateMode = value as Boolean)
        Setting.STILL_WATCHING -> copy(stillWatching = value as StillWatching)
        Setting.SKIP_OPENINGS -> copy(skipOpenings = value as SkipChoice)
        Setting.SKIP_ENDINGS -> copy(skipEndings = value as SkipChoice)
        Setting.NEXT_EPISODE -> copy(nextEpisode = value as NextEpisode)
        Setting.REWIND -> copy(rewind = value as Rewind)
        Setting.AUDIO -> copy(audio = value as AudioDefault)
        Setting.SUBTITLES -> copy(subtitles = value as SubtitlesDefault)
        Setting.SUBTITLE_LANGUAGE -> copy(subtitleLanguage = value as SubtitleLanguage)
        Setting.QUALITY -> copy(quality = value as QualityDefault)
        Setting.CRASH_REPORTS -> copy(crashReports = value as Boolean)
        Setting.SPOTLIGHT -> copy(spotlight = value as SpotlightChoice)
        Setting.OPEN_ON -> copy(openOn = value as StartScreen)
        Setting.TITLE_ARTWORK -> copy(titleArtwork = value as Boolean)
        Setting.MOVE_LESS -> copy(moveLess = value as Boolean)
        Setting.CLOCK -> copy(clock = value as ClockChoice)
        Setting.WEEK_START -> copy(schedule = schedule.copy(weekStart = value as WeekStart))
    }

/** The Settings screen's state: the saved settings, or null until they're read. */
public class SettingsViewModel(
    private val store: SettingsStore,
) : ViewModel() {
    public val state: StateFlow<Settings?> = store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Sets [setting] to [value], one of its [Setting.choices], as the viewer chose, and saves it. */
    public fun choose(
        setting: Setting,
        value: Any,
    ) {
        require(value in setting.choices) { "$value isn't a choice for $setting" }
        viewModelScope.launch { store.update { it.with(setting, value) } }
    }

    /** Ticks [item] of [list] when [on], else unticks it, and saves it. The last format or Home row stays ticked. */
    public fun tick(
        list: TickList,
        item: Any,
        on: Boolean,
    ) {
        require(item in list.items) { "$item isn't in $list" }
        viewModelScope.launch { store.update { it.withTick(list, item, on) } }
    }
}
