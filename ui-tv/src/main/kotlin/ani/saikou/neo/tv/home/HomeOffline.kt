package ani.saikou.neo.tv.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import ani.saikou.neo.shared.report.ReportCategory
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoButtonRow
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.NeoMessage
import ani.saikou.neo.tv.ui.ReportThisButton
import ani.saikou.neo.tv.ui.popularArt

private val MessageTop = 150.dp

/**
 * What Home shows when the TV isn't online: Try again, which has focus, calls [onRetry], and Network settings calls
 * [onNetworkSettings]. [onInView] is called with true while it's shown and false once it isn't.
 */
@Composable
internal fun HomeOffline(
    onRetry: () -> Unit,
    onNetworkSettings: () -> Unit,
    onInView: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val retry = remember { FocusRequester() }
    LaunchedEffect(Unit) { retry.requestFocus() }
    DisposableEffect(Unit) {
        onInView(true)
        onDispose { onInView(false) }
    }
    Box(modifier.fillMaxSize()) {
        AmbientBackdrop(popularArt())
        NeoMessage(
            NeoIcons.WifiOff,
            stringResource(R.string.home_offline_title),
            stringResource(R.string.home_offline_body),
            Modifier.padding(start = NeoTheme.dimensions.contentStart, top = MessageTop),
            tint = NeoTheme.colors.warning,
            note = stringResource(R.string.home_offline_retrying),
        ) {
            NeoButton(stringResource(R.string.try_again), onRetry, Modifier.focusRequester(retry), icon = NeoIcons.Reset)
            NeoButton(stringResource(R.string.home_offline_settings), onNetworkSettings, icon = NeoIcons.Wifi)
        }
    }
}
