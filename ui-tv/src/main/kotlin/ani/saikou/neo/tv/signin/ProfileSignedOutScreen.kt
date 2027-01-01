package ani.saikou.neo.tv.signin

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.home.SpotlightBackdrop
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.NeoMessage
import ani.saikou.neo.tv.ui.popularArt

// From the design (Figma "TV · Your list", "signed out").
private val MessageTop = 126.dp

/**
 * Your list while the TV is signed out (#116): what signing in brings, with [onSignIn], which has focus. Signed in,
 * Library opens instead (#74).
 */
@Composable
fun ProfileSignedOutScreen(onSignIn: () -> Unit) {
    val signIn = remember { FocusRequester() }
    LaunchedEffect(Unit) { signIn.requestFocus() }
    SpotlightBackdrop(popularArt(), moving = false)
    NeoMessage(
        NeoIcons.Profile,
        stringResource(R.string.profile_signed_out_title),
        stringResource(R.string.profile_signed_out_body),
        Modifier.padding(start = NeoTheme.dimensions.contentStart, top = MessageTop),
        note = stringResource(R.string.profile_signed_out_note),
        noteIcon = null,
    ) {
        NeoButton(
            stringResource(R.string.profile_signed_out_sign_in),
            onClick = onSignIn,
            modifier = Modifier.focusRequester(signIn),
            icon = NeoIcons.Qr,
        )
    }
}
