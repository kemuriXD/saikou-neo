package ani.saikou.neo.shared.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.saikou.neo.shared.catalogue.AniListClient
import ani.saikou.neo.shared.catalogue.AniListResult
import ani.saikou.neo.shared.catalogue.ArtLibrary
import ani.saikou.neo.shared.catalogue.art
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The picture behind screens with no show of their own, such as setup, Settings and a page that didn't load: the
 * backdrop of the show that's trending most. It's looked up when the first of those screens shows, once while the app
 * runs. Offline, it's the saved list's.
 */
public class PopularArtViewModel(
    private val client: AniListClient,
    private val library: ArtLibrary,
) : ViewModel() {
    private val mutablePicture = MutableStateFlow<String?>(null)

    /** Null until it's found, and when nothing could be. */
    public val picture: StateFlow<String?> = mutablePicture.asStateFlow()

    private var looking: Job? = null

    /** Call when a screen that uses [picture] shows. It looks again if the last time found nothing. */
    public fun load() {
        if (picture.value != null || looking?.isActive == true) return
        looking =
            viewModelScope.launch {
                val shows = (client.trending() as? AniListResult.Success)?.value?.items.orEmpty()
                val show = shows.firstOrNull() ?: return@launch
                mutablePicture.value = library.art(show).backdrop ?: show.art
            }
    }
}
