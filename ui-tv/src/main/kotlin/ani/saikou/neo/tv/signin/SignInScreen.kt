package ani.saikou.neo.tv.signin

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ani.saikou.neo.shared.pairing.TvPairingNote
import ani.saikou.neo.shared.pairing.TvSignInState
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoIcons

/**
 * Sign in on the TV with a phone (#116, #840): what the TV shows at each [state]. [onNewCode] gets a new code, [onLeave] is
 * Not now and Cancel (Back does the same), and [onHome] is Go to Home once signed in. [onNetwork] opens the TV's network
 * settings. In first-run setup ([inSetup]), leaving goes on without signing in, and the button says so. Opened to pair a
 * phone, the [purpose] words it as pairing, and Done once paired goes back with [onLeave].
 */
@Composable
fun SignInScreen(
    state: TvSignInState,
    onNewCode: () -> Unit,
    onLeave: () -> Unit,
    onHome: () -> Unit,
    onNetwork: () -> Unit,
    inSetup: Boolean = false,
    purpose: SignInPurpose = SignInPurpose.SignIn,
) {
    val pairing = purpose == SignInPurpose.PairPhone
    val newCode: @Composable (Modifier) -> Unit = {
        NeoButton(stringResource(R.string.sign_in_new_code), onClick = onNewCode, modifier = it, icon = NeoIcons.Reset)
    }
    val cancel: @Composable (Modifier) -> Unit = { NeoButton(stringResource(R.string.sign_in_cancel), onClick = onLeave, modifier = it) }
    val notNow: @Composable () -> Unit = { NeoButton(stringResource(R.string.sign_in_not_now), onClick = onLeave) }
    // Each board's buttons are new, and the first takes focus: Get a new code, Cancel or Go to Home.
    key(state::class) {
        when (state) {
            TvSignInState.Starting, is TvSignInState.Waiting -> {
                val waiting = state as? TvSignInState.Waiting
                CodeBoard(
                    stringResource(if (pairing) R.string.sign_in_pair_title else R.string.sign_in_title),
                    steps(pairing),
                    waiting?.let { BoardCode(it.qrText, it.code, it.secondsLeft) },
                    note = { waiting?.note?.let { Note(it) } },
                ) {
                    newCode(it)
                    if (inSetup) NeoButton(stringResource(R.string.sign_in_without), onClick = onLeave) else notNow()
                }
            }

            TvSignInState.Connecting -> {
                StatusBoard(
                    stringResource(R.string.sign_in_connecting_title),
                    stringResource(R.string.sign_in_connecting_body),
                    above = { BoardTile(NeoIcons.Phone) },
                    below = { WorkingBar() },
                ) { cancel(it) }
            }

            // Only the phone has It matches: the account comes from there.
            is TvSignInState.CheckCode -> {
                CheckCodeBoard(
                    state.code,
                    stringResource(R.string.sign_in_check_body),
                    stringResource(R.string.sign_in_waiting_phone),
                ) { cancel(it) }
            }

            is TvSignInState.SignedIn -> {
                val name = state.profile.name
                StatusBoard(
                    if (pairing) stringResource(R.string.sign_in_pair_done_title) else stringResource(R.string.sign_in_done_title, name),
                    if (pairing) stringResource(R.string.sign_in_pair_done_body, name) else stringResource(R.string.sign_in_done_body),
                    above = { ProfileAvatar(state.profile, 88.dp, NeoTheme.typography.display) },
                ) {
                    if (pairing) {
                        // Paired from Paired phones, Done goes back there, where the new phone is listed.
                        NeoButton(stringResource(R.string.sign_in_pair_done), onClick = onLeave, modifier = it)
                    } else {
                        NeoButton(stringResource(R.string.sign_in_go_home), onClick = onHome, modifier = it, icon = NeoIcons.Home)
                    }
                }
            }

            is TvSignInState.Expired -> {
                StatusBoard(
                    stringResource(R.string.sign_in_expired_title),
                    stringResource(R.string.sign_in_expired_body),
                    above = { ProblemTile(NeoIcons.Waiting) },
                ) {
                    newCode(it)
                    notNow()
                }
            }

            TvSignInState.Stopped -> {
                StatusBoard(
                    stringResource(R.string.sign_in_stopped_title),
                    stringResource(R.string.sign_in_stopped_body),
                    above = { ProblemTile(NeoIcons.Warning) },
                ) {
                    newCode(it)
                    notNow()
                }
            }

            TvSignInState.NoNetwork -> {
                StatusBoard(
                    stringResource(R.string.sign_in_no_network_title),
                    stringResource(if (pairing) R.string.sign_in_pair_no_network_body else R.string.sign_in_no_network_body),
                    above = { ProblemTile(NeoIcons.WifiOff) },
                ) {
                    NeoButton(stringResource(R.string.sign_in_try_again), onClick = onNewCode, modifier = it, icon = NeoIcons.Reset)
                    NeoButton(stringResource(R.string.sign_in_network), onClick = onNetwork, icon = NeoIcons.Settings)
                }
            }
        }
    }
}

/** What to do on the phone, with its button named in bold. */
@Composable
private fun steps(pairing: Boolean): List<AnnotatedString> =
    listOf(
        AnnotatedString(stringResource(if (pairing) R.string.sign_in_pair_step_1 else R.string.sign_in_step_1)),
        withBold(R.string.sign_in_step_2, stringResource(R.string.sign_in_pair_a_tv)),
        AnnotatedString(stringResource(if (pairing) R.string.sign_in_pair_step_3 else R.string.sign_in_step_3)),
    )

/** [text] with [button] put into it in bold, as the phone has it. */
@Composable
internal fun withBold(
    @StringRes text: Int,
    button: String,
): AnnotatedString {
    val whole = stringResource(text, button)
    return buildAnnotatedString {
        append(whole)
        val at = whole.indexOf(button)
        if (at >= 0) addStyle(SpanStyle(fontWeight = FontWeight.Bold), at, at + button.length)
    }
}

/** Why the last phone left, under the code it can try again with (#414). */
@Composable
private fun Note(note: TvPairingNote) {
    val reason =
        when (note) {
            TvPairingNote.StoppedOnPhone -> R.string.sign_in_note_stopped
            TvPairingNote.CancelledOnPhone -> R.string.sign_in_note_cancelled
            TvPairingNote.AniListRefused -> R.string.sign_in_note_refused
            TvPairingNote.AniListUnreachable -> R.string.sign_in_note_unreachable
            TvPairingNote.LostConnection -> R.string.sign_in_note_lost
            TvPairingNote.TookTooLong -> R.string.sign_in_note_too_long
        }
    Note(stringResource(reason), stringResource(R.string.sign_in_note_same_code), lost = note == TvPairingNote.LostConnection)
}
