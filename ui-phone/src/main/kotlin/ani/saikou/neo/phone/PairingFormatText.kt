package ani.saikou.neo.phone

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import ani.saikou.neo.phone.theme.PhoneColors
import ani.saikou.neo.shared.pairing.OutdatedSide

/** The heading and help when the phone and TV speak different pairing formats: which one to update (#611). */
@Composable
internal fun updateText(outdated: OutdatedSide): Pair<String, String> =
    when (outdated) {
        OutdatedSide.Phone -> stringResource(R.string.update_phone) to stringResource(R.string.update_phone_body)
        OutdatedSide.Tv -> stringResource(R.string.update_tv) to stringResource(R.string.update_tv_body)
    }

/** The status for pairing or sending when the [outdated] side needs an update first. */
@Composable
internal fun WrongFormatStatus(
    modifier: Modifier,
    outdated: OutdatedSide,
) {
    val (title, body) = updateText(outdated)
    Status(modifier, title, body) { Badge(R.drawable.icon_warning, PhoneColors.error, PhoneColors.surfaceRaised) }
}
