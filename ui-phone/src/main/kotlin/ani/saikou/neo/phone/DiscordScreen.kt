package ani.saikou.neo.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ani.saikou.neo.phone.theme.PhoneColors
import ani.saikou.neo.shared.discord.DiscordPhoneState
import ani.saikou.neo.shared.discord.DiscordProblem
import ani.saikou.neo.shared.discord.DiscordProfile

/** What Settings > Discord does. */
internal class DiscordActions(
    val back: () -> Unit = {},
    val connect: () -> Unit = {},
    val retry: () -> Unit = {},
    val dismiss: () -> Unit = {},
    val signOut: () -> Unit = {},
)

/** What else Settings > Discord shows, each in its own place: Your TVs (#433) after the profile, and their messages at the top. */
internal class DiscordSlots(
    val signedInTop: @Composable () -> Unit = {},
    val signedOutTop: @Composable () -> Unit = {},
    val tvs: @Composable () -> Unit = {},
)

/**
 * 10.1 Discord, not signed in, with 10.10 and 10.11 at the top when the last sign-in didn't work; and 10.2 signed in,
 * with who the phone is signed in as and Sign out of Discord, which asks first (10.6) (ADR 0045).
 */
@Composable
internal fun DiscordScreen(
    state: DiscordPhoneState,
    actions: DiscordActions,
    slots: DiscordSlots = DiscordSlots(),
    snackbars: SnackbarHostState? = null,
    status: (@Composable () -> Unit)? = null,
) {
    var asking by rememberSaveable { mutableStateOf(false) }
    if (asking && state.profile != null) {
        SignOutOfDiscord(onDismiss = { asking = false }) {
            asking = false
            actions.signOut()
        }
    }
    ConnectionPage(stringResource(R.string.discord_title), actions.back, snackbars) {
        val profile = state.profile
        when {
            state.loading -> {}

            profile != null -> {
                slots.signedInTop()
                SignedIn(profile, slots.tvs, status) { asking = true }
            }

            else -> {
                slots.signedOutTop()
                SignedOut(state, actions)
            }
        }
    }
}

@Composable
private fun SignedOut(
    state: DiscordPhoneState,
    actions: DiscordActions,
) {
    state.problem?.let { DiscordMessage(it, actions) }
    Muted(stringResource(R.string.discord_body))
    Button(
        onClick = actions.connect,
        enabled = !state.finishing,
        colors = ButtonDefaults.buttonColors(containerColor = PhoneColors.fillTonal, contentColor = PhoneColors.paper),
        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
    ) {
        Icon(painterResource(R.drawable.icon_open_external), contentDescription = null, Modifier.size(20.dp))
        Spacer(Modifier.size(8.dp))
        Text(stringResource(R.string.discord_connect))
    }
    Muted(stringResource(R.string.discord_privacy))
}

/** 10.2: the Discord profile, as Account shows AniList's, then [tvs], Your status, and Sign out of Discord. */
@Composable
private fun SignedIn(
    profile: DiscordProfile,
    tvs: @Composable () -> Unit,
    status: (@Composable () -> Unit)?,
    onSignOut: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(PhoneColors.surface, RoundedCornerShape(16.dp))
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(profile.displayName, profile.avatarUrl, size = 56.dp, style = MaterialTheme.typography.titleLarge)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(profile.displayName, style = MaterialTheme.typography.titleLarge)
            Muted(stringResource(R.string.discord_signed_in_as, profile.username))
        }
    }
    tvs()
    status?.invoke()
    OutlinedButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth().height(56.dp)) {
        Icon(painterResource(R.drawable.icon_logout), contentDescription = null, Modifier.size(20.dp))
        Spacer(Modifier.size(8.dp))
        Text(stringResource(R.string.discord_sign_out), style = MaterialTheme.typography.labelLarge)
    }
}

/** 10.10 and 10.11: why the sign-in didn't work, with Dismiss and Try again. */
@Composable
private fun DiscordMessage(
    problem: DiscordProblem,
    actions: DiscordActions,
) {
    val (title, body) =
        when (problem) {
            DiscordProblem.Cancelled -> R.string.discord_cancelled_title to R.string.discord_cancelled_body
            DiscordProblem.Failed -> R.string.discord_failed_title to R.string.discord_failed_body
        }
    Column(
        Modifier
            .fillMaxWidth()
            .background(PhoneColors.surface, RoundedCornerShape(16.dp))
            .border(1.dp, PhoneColors.pink, RoundedCornerShape(16.dp))
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        Muted(stringResource(body))
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            TextButton(onClick = actions.dismiss) { Text(stringResource(R.string.discord_dismiss)) }
            Button(
                onClick = actions.retry,
                colors = ButtonDefaults.buttonColors(containerColor = PhoneColors.fillTonal, contentColor = PhoneColors.paper),
            ) { Text(stringResource(R.string.discord_try_again)) }
        }
    }
}

/** 10.6 Sign out of Discord? */
@Composable
private fun SignOutOfDiscord(
    onDismiss: () -> Unit,
    onSignOut: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.discord_sign_out_title)) },
        text = { Text(stringResource(R.string.discord_sign_out_body)) },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.discord_sign_out_cancel)) } },
        confirmButton = { TextButton(onClick = onSignOut) { Text(stringResource(R.string.discord_sign_out_confirm)) } },
        containerColor = PhoneColors.surfaceRaised,
    )
}
