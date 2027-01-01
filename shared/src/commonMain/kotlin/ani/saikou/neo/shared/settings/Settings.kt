package ani.saikou.neo.shared.settings

import ani.saikou.neo.shared.catalogue.ShowFormat
import ani.saikou.neo.shared.home.HomeRow
import ani.saikou.neo.shared.playback.SkipChoice

/** What the viewer chose in Settings. A new install starts with these defaults. */
public data class Settings(
    /** Rows and search show anime before their first episode is out. */
    val showUnairedAnime: Boolean = false,
    /** Episode lists include the episodes that haven't aired yet. */
    val showUpcomingEpisodes: Boolean = true,
    /** Which servers the server list shows: Sub ones, Dub ones or both. */
    val subOrDub: SubOrDub = SubOrDub.BOTH,
    /** Which shows Schedule leaves out. */
    val schedule: ScheduleSettings = ScheduleSettings(),
    /** What watching on this TV does to the signed-in user's AniList progress (ADR 0053). */
    val updateAniList: UpdateAniList = UpdateAniList.ALWAYS,
    /** Nothing goes to AniList from this TV while it's on, whatever [updateAniList] says. */
    val privateMode: Boolean = false,
    /** How many episodes play on with no button pressed before Up next asks if you're still watching (ADR 0055). */
    val stillWatching: StillWatching = StillWatching.AFTER_2,
    /** Details blurs the stills and hides the titles of episodes not watched yet (ADR 0081). */
    val hideSpoilers: Boolean = false,
    /** Crash reports and a short log trail go to the developers. */
    val crashReports: Boolean = true,
    /** What the player does as an opening starts. */
    val skipOpenings: SkipChoice = SkipChoice.Ask,
    /** What the player does as an ending starts, when there's no next episode for Up next to offer. */
    val skipEndings: SkipChoice = SkipChoice.Ask,
    /** How Up next goes on to the next episode. */
    val nextEpisode: NextEpisode = NextEpisode.AFTER_10,
    /** How far resuming goes back from where the episode stopped. */
    val rewind: Rewind = Rewind.S5,
    /** The audio an episode starts with. */
    val audio: AudioDefault = AudioDefault.SERVER,
    /** Whether an episode starts with subtitles on. */
    val subtitles: SubtitlesDefault = SubtitlesDefault.ON,
    /** The subtitle language an episode starts on when its server has it. */
    val subtitleLanguage: SubtitleLanguage = SubtitleLanguage.SERVER,
    /** The quality an episode starts at. */
    val quality: QualityDefault = QualityDefault.BEST,
    /** What the featured shows at the top of Home do. */
    val spotlight: SpotlightChoice = SpotlightChoice.CHANGES,
    /** The rows Home lists. At least one stays on. */
    val homeRows: Set<HomeRow> = HomeRow.entries.toSet(),
    /** The screen the app opens on. */
    val openOn: StartScreen = StartScreen.HOME,
    /** Shows a show's logo as its title, where it has one, rather than the title in words. */
    val titleArtwork: Boolean = true,
    /** Leaves out the slow zoom on artwork and the larger slides. */
    val moveLess: Boolean = false,
    /** How the app writes the time of day. */
    val clock: ClockChoice = ClockChoice.DEVICE,
)

/** Times follow the TV's own setting, or are always 12-hour or 24-hour. */
public enum class ClockChoice { DEVICE, HOURS_12, HOURS_24 }

/** The day Schedule's week starts on. */
public enum class WeekStart { MONDAY, SUNDAY }

/** The spotlight moves on by itself, stays on a show until the viewer moves it, or isn't there. */
public enum class SpotlightChoice { CHANGES, STILL, OFF }

/** The screens the app can open on. Back from any but Home goes to Home. */
public enum class StartScreen { HOME, DISCOVER, SCHEDULE, YOUR_LIST }

/** Up next asks after this many [episodes] in a row with no button pressed, or never. */
public enum class StillWatching(
    public val episodes: Int?,
) {
    AFTER_2(2),
    AFTER_3(3),
    AFTER_5(5),
    NEVER(null),
}

/** Whether finishing an episode here moves AniList: always, once the show's been answered yes, or never. */
public enum class UpdateAniList { ALWAYS, ASK, OFF }

/** Whether finishing an episode here goes to AniList, given the show's [answer] to Ask for each show (ADR 0053). */
public fun UpdateAniList.sends(answer: Boolean?): Boolean =
    when (this) {
        UpdateAniList.ALWAYS -> true
        UpdateAniList.ASK -> answer == true
        UpdateAniList.OFF -> false
    }

/**
 * Which shows Schedule lists, and the day its week starts on. Filtering uses the week already loaded, so changing what's
 * shown asks for nothing new.
 */
public data class ScheduleSettings(
    /** Episodes with only a raw release this week. Sub episodes always show. */
    val rawEpisodes: Boolean = true,
    /** Dub rows, and the dub time on an episode's row. */
    val dubs: Boolean = true,
    /** The formats shown. At least one stays on, and a show with no format listed always shows. */
    val formats: Set<ShowFormat> = ShowFormat.entries.toSet(),
    /** Chinese animation. */
    val chineseAnimation: Boolean = false,
    /** Episodes under [SHORT_EPISODE_MINUTES] minutes. */
    val shortEpisodes: Boolean = true,
    /** The first day shown. A change loads the week again, as it can need days from the week beside it. */
    val weekStart: WeekStart = WeekStart.MONDAY,
) {
    /**
     * These settings with [format] turned [on] or off. Turning off the last format left on changes nothing. TV shorts
     * are all under [SHORT_EPISODE_MINUTES], so ticking TV short turns short episodes on too.
     */
    public fun withFormat(
        format: ShowFormat,
        on: Boolean,
    ): ScheduleSettings {
        val changed = if (on) formats + format else formats - format
        if (changed.isEmpty()) return this
        return copy(formats = changed, shortEpisodes = shortEpisodes || (on && format == ShowFormat.TV_SHORT))
    }

    /** Donghua are nearly all raw only, so turning them on turns raw episodes on too. */
    public fun withChineseAnimation(on: Boolean): ScheduleSettings = copy(chineseAnimation = on, rawEpisodes = rawEpisodes || on)

    /** Without raw episodes hardly any donghua are left, so turning raw off turns donghua off too. */
    public fun withRawEpisodes(on: Boolean): ScheduleSettings = copy(rawEpisodes = on, chineseAnimation = chineseAnimation && on)

    /** Turning short episodes off unticks TV short, unless it's the only format ticked. */
    public fun withShortEpisodes(on: Boolean): ScheduleSettings =
        if (on) copy(shortEpisodes = true) else copy(shortEpisodes = false).withFormat(ShowFormat.TV_SHORT, false)

    public companion object {
        /** An episode shorter than this is a short episode. */
        public const val SHORT_EPISODE_MINUTES: Int = 15
    }
}

/** Which servers to show for an episode, by whether they're subtitled or dubbed. HardSub servers count as Sub. */
public enum class SubOrDub { SUB, DUB, BOTH }
