package ani.saikou.neo.tv.ui

import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalWithComputedDefaultOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ani.saikou.neo.shared.home.PopularArtViewModel
import kotlinx.coroutines.flow.StateFlow

/** A popular show's [picture], looked up once [onShow] is called. See [PopularArtViewModel]. */
class PopularArt(
    val picture: StateFlow<String?>,
    val onShow: () -> Unit = {},
)

/** The activity, which has the picture for every screen to share. */
interface PopularArtHost {
    val popularArt: PopularArt
}

/** What [popularArt] shows. The activity gives it. */
val LocalPopularArt =
    compositionLocalWithComputedDefaultOf {
        generateSequence(LocalContext.currentValue) { (it as? ContextWrapper)?.baseContext }
            .firstNotNullOfOrNull { (it as? PopularArtHost)?.popularArt }
    }

/** The picture to put behind a screen with no show of its own, or null until it's found. */
@Composable
internal fun popularArt(): String? {
    val art = LocalPopularArt.current ?: return null
    LaunchedEffect(art) { art.onShow() }
    val picture by art.picture.collectAsStateWithLifecycle()
    return picture
}
