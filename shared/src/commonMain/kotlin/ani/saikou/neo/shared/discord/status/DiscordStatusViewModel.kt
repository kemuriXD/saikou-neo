package ani.saikou.neo.shared.discord.status

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.saikou.neo.shared.log.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock

/** One of the switches under What it shows. */
public enum class DiscordStatusOption {
    Title,

    /** The status named after the show rather than the app. */
    ShowAsName,
    TitleInMemberList,
    Cover,
    Episode,
    EpisodeTitle,
    Progress,
    AniListButton,

    /** The title and cover open the show on AniList. */
    Links,
}

/** Whether a TV has the phone's latest status settings. */
public enum class TvSettingsSync {
    UpToDate,

    /** The phone is sending them now. */
    Sending,

    /** It's out of reach, or didn't keep them. It gets them the next time the phone reaches it. */
    Behind,
}

/** A TV connected to Discord, under Your TVs. */
public data class DiscordStatusTv(
    val id: String,
    val name: String,
    val sync: TvSettingsSync,
)

/**
 * The Discord status page (10.8, 10.9). [preview] is the status a sample episode would show with [settings], at
 * [previewNowMillis], so the page can draw how far into the episode it is.
 */
public data class DiscordStatusPage(
    val settings: DiscordStatusSettings,
    val preview: DiscordActivity,
    val previewNowMillis: Long,
    val tvs: List<DiscordStatusTv> = emptyList(),
)

/**
 * Choose what your Discord status shows (ADR 0045). Each switch changes the preview at once and goes to every TV
 * connected to Discord through [sync]. [tvNames] gives Your TVs' names by ID, in the order to list them; a connected TV
 * that isn't one of them any more is left out.
 */
public class DiscordStatusViewModel(
    private val sync: DiscordSettingsSync,
    private val sample: DiscordWatching,
    private val text: DiscordStatusText,
    private val tvNames: suspend () -> Map<String, String>,
    now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : ViewModel() {
    private val previewNow = now()
    private var names = emptyMap<String, String>()
    private var sending = 0

    // One change at a time, each sending whatever is newest, so quick switches all land in order.
    private val changes = Mutex()

    private val mutableState = MutableStateFlow(stateFor(sync.state.value.settings))
    public val state: StateFlow<DiscordStatusPage> = mutableState.asStateFlow()

    init {
        viewModelScope.launch { sync.state.collect { publish() } }
        refresh()
    }

    /** Reads Your TVs again and sends the latest settings to any TV that doesn't have them. */
    public fun refresh() {
        viewModelScope.launch {
            names =
                try {
                    tvNames()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    AppLog.i(TAG, "Couldn't read Your TVs")
                    names
                }
            publish()
            whileSending { sync.catchUp() }
        }
    }

    /** Turns [option] [on] or off. */
    public fun choose(
        option: DiscordStatusOption,
        on: Boolean,
    ) {
        val now = mutableState.value.settings
        val next =
            when (option) {
                DiscordStatusOption.Title -> now.copy(title = on)
                DiscordStatusOption.ShowAsName -> now.copy(showAsName = on)
                DiscordStatusOption.TitleInMemberList -> now.copy(titleInMemberList = on)
                DiscordStatusOption.EpisodeTitle -> now.copy(episodeTitle = on)
                DiscordStatusOption.Links -> now.copy(links = on)
                DiscordStatusOption.Cover -> now.copy(cover = on)
                DiscordStatusOption.Episode -> now.copy(episode = on)
                DiscordStatusOption.Progress -> now.copy(progress = on)
                DiscordStatusOption.AniListButton -> now.copy(aniListButton = on)
            }
        if (next == now) return
        mutableState.value = stateFor(next)
        viewModelScope.launch {
            whileSending { changes.withLock { sync.change(mutableState.value.settings) } }
        }
    }

    private suspend fun whileSending(send: suspend () -> Unit) {
        sending++
        publish()
        try {
            send()
        } finally {
            sending--
            publish()
        }
    }

    private fun publish() {
        mutableState.value = stateFor(mutableState.value.settings)
    }

    private fun stateFor(settings: DiscordStatusSettings): DiscordStatusPage {
        val synced = sync.state.value
        val tvs =
            names
                .filterKeys { it in synced.tvs }
                .map { (id, name) ->
                    val status =
                        when {
                            synced.tvs[id] == settings -> TvSettingsSync.UpToDate
                            sending > 0 -> TvSettingsSync.Sending
                            else -> TvSettingsSync.Behind
                        }
                    DiscordStatusTv(id, name, status)
                }
        return DiscordStatusPage(settings, discordActivity(sample, settings, text, previewNow), previewNow, tvs)
    }

    private companion object {
        const val TAG = "DiscordStatus"
    }
}
