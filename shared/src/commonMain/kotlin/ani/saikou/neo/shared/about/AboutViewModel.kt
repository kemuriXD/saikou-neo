package ani.saikou.neo.shared.about

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.saikou.neo.shared.update.AppRelease
import ani.saikou.neo.shared.update.AppReleases
import ani.saikou.neo.shared.update.ReleaseChannel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * This build and what it runs on: its [version] and [flavor], the day of the commit it was [built] from as an ISO 8601
 * date (null when that isn't known), and the [device] with its [android] version.
 */
public data class AboutBuild(
    val version: String,
    val flavor: String,
    val built: String?,
    val device: String,
    val android: String,
) {
    /** The build channel, or null for a build that isn't released. */
    val channel: ReleaseChannel? get() = ReleaseChannel.fromFlavor(flavor)
}

/** What's new in this version: reading it, its notes, that this version has none, or that GitHub couldn't be reached. */
public sealed interface WhatsNew {
    public data object Loading : WhatsNew

    public data class Shown(
        val publishedAt: String,
        val notes: List<TextBlock>,
    ) : WhatsNew

    public data object None : WhatsNew

    public data object Failed : WhatsNew
}

/** A page a phone opens from a code on the TV. */
public enum class AboutLink(
    public val url: String,
) {
    WEBSITE("https://saikou.tv"),
    GITHUB("https://github.com/kemuriXD/saikou-neo"),
    PRIVACY("https://saikou.tv/privacy"),
    ;

    /** The address as people read it. */
    public val address: String get() = url.removePrefix("https://")
}

/** Settings > About: this [build], and [whatsNew] while that page is open. */
public data class AboutState(
    val build: AboutBuild,
    val whatsNew: WhatsNew? = null,
)

/** Settings > About (#724). What's new reads this version's notes from [releases] the first time it's opened. */
public class AboutViewModel(
    build: AboutBuild,
    private val releases: AppReleases,
) : ViewModel() {
    private val mutableState = MutableStateFlow(AboutState(build))
    public val state: StateFlow<AboutState> = mutableState.asStateFlow()

    private var list: List<AppRelease>? = null
    private var loading: Job? = null

    public fun openWhatsNew() {
        loading?.cancel()
        mutableState.update { it.copy(whatsNew = WhatsNew.Loading) }
        loading =
            viewModelScope.launch {
                val read = list ?: releases.list()
                list = read
                mutableState.update { it.copy(whatsNew = it.build.whatsNewIn(read)) }
            }
    }

    public fun closeWhatsNew() {
        loading?.cancel()
        mutableState.update { it.copy(whatsNew = null) }
    }

    private fun AboutBuild.whatsNewIn(read: List<AppRelease>?): WhatsNew {
        if (read == null) return WhatsNew.Failed
        val release = read.releaseOf(version, channel) ?: return WhatsNew.None
        return noteBlocks(release.notes).ifEmpty { null }?.let { WhatsNew.Shown(release.publishedAt, it) } ?: WhatsNew.None
    }
}

/** A device's name from its [maker] and [model], naming the maker once. */
public fun deviceName(
    maker: String,
    model: String,
): String = if (maker.isEmpty() || model.startsWith(maker, ignoreCase = true)) model else "$maker $model"
