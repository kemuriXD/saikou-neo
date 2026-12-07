package ani.saikou.neo.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ani.saikou.neo.phone.theme.PhoneColors
import ani.saikou.neo.shared.discord.DiscordTvProblem
import ani.saikou.neo.shared.discord.DiscordTvRow
import ani.saikou.neo.shared.discord.DiscordTvsState

/** What Your TVs on Settings > Discord does. */
internal class DiscordTvActions(
    val openPicker: () -> Unit = {},
    val disconnect: (tvId: String) -> Unit = {},
    val retry: () -> Unit = {},
    val dismiss: () -> Unit = {},
    val dismissStillShowing: () -> Unit = {},
)

/**
 * 10.2: Connect to a TV and Your TVs, each saying whether it shows the status and whether it was in reach. Disconnect is
 * in a connected TV's menu, or a press on it, and asks first (10.5).
 */
@Composable
internal fun DiscordTvList(
    state: DiscordTvsState,
    actions: DiscordTvActions,
) {
    var asking by rememberSaveable { mutableStateOf<String?>(null) }
    state.tvs.firstOrNull { it.tv.id == asking && it.connected }?.let { row ->
        DisconnectTv(row.tv.name, onDismiss = { asking = null }) {
            asking = null
            actions.disconnect(row.tv.id)
        }
    }
    Muted(stringResource(R.string.discord_tvs_body))
    Button(
        onClick = actions.openPicker,
        enabled = state.busy == null,
        colors = ButtonDefaults.buttonColors(containerColor = PhoneColors.fillTonal, contentColor = PhoneColors.paper),
    ) { Text(stringResource(R.string.discord_tvs_connect)) }
    TvSection(stringResource(R.string.discord_tvs_your_tvs)) {
        if (state.tvs.isEmpty()) {
            Muted(stringResource(R.string.discord_tvs_none))
        } else {
            state.tvs.forEach { row -> YourTv(row, state.busy == row.tv.id) { asking = row.tv.id } }
        }
    }
}

@Composable
private fun YourTv(
    row: DiscordTvRow,
    busy: Boolean,
    onDisconnect: () -> Unit,
) {
    val shows =
        when {
            busy && row.connected -> stringResource(R.string.discord_tvs_disconnecting)
            busy -> stringResource(R.string.discord_tvs_connecting)
            row.connected -> stringResource(R.string.discord_tvs_showing)
            else -> stringResource(R.string.discord_tvs_not_connected)
        }
    val body = if (row.inReach == false && row.connected) stringResource(R.string.discord_tvs_out_of_reach_suffix, shows) else shows
    val canDisconnect = row.connected && !busy
    DiscordTv(
        row.tv.name,
        body,
        if (canDisconnect) Modifier.clickable(onClick = onDisconnect) else Modifier,
    ) {
        if (canDisconnect) TvMenu(row.tv.name, onDisconnect)
    }
}

/** The ⋮ on a connected TV, with Disconnect. */
@Composable
private fun TvMenu(
    name: String,
    onDisconnect: () -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.icon_more_vert), contentDescription = stringResource(R.string.discord_tvs_more, name))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = PhoneColors.surfaceRaised) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.discord_tvs_disconnect)) },
                onClick = {
                    open = false
                    onDisconnect()
                },
            )
        }
    }
}

/** 10.5 Disconnect a TV? */
@Composable
private fun DisconnectTv(
    name: String,
    onDismiss: () -> Unit,
    onDisconnect: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.discord_tvs_disconnect_title, name)) },
        text = { Text(stringResource(R.string.discord_tvs_disconnect_body)) },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.discord_tvs_cancel)) } },
        confirmButton = { TextButton(onClick = onDisconnect) { Text(stringResource(R.string.discord_tvs_disconnect)) } },
        containerColor = PhoneColors.surfaceRaised,
    )
}

/**
 * 10.3 Connect to a TV: the TVs not connected yet that are in reach, which a press connects, then the ones out of reach
 * and the ones to pair again, greyed. A send that didn't work shows at the top (10.12).
 */
@Composable
internal fun DiscordPickerScreen(
    state: DiscordTvsState,
    onBack: () -> Unit,
    onPick: (tvId: String) -> Unit,
    actions: DiscordTvActions,
) {
    ConnectionPage(stringResource(R.string.discord_tvs_connect), onBack) {
        DiscordTvMessage(state.problem, actions)
        Muted(stringResource(R.string.discord_tvs_pick_body))
        val open = state.tvs.filterNot { it.connected }
        val again = open.filter { it.tv.needsPairing }
        val ready = open.filter { it.inReach == true && !it.tv.needsPairing }
        val away = open.filter { it.inReach == false && !it.tv.needsPairing }
        if (state.finding && ready.isEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Spinner()
                Muted(stringResource(R.string.discord_tvs_pick_looking))
            }
        }
        if (state.tvs.isEmpty()) Muted(stringResource(R.string.discord_tvs_none))
        if (state.tvs.isNotEmpty() && open.isEmpty()) Muted(stringResource(R.string.discord_tvs_pick_all_connected))
        if (ready.isNotEmpty()) {
            TvSection(stringResource(R.string.discord_tvs_pick_ready)) {
                ready.forEach { row ->
                    val busy = state.busy == row.tv.id
                    val body = if (busy) R.string.discord_tvs_connecting else R.string.discord_tvs_pick_in_reach
                    DiscordTv(row.tv.name, stringResource(body), Modifier.clickable(enabled = state.busy == null) { onPick(row.tv.id) })
                }
            }
        }
        if (away.isNotEmpty()) {
            TvSection(stringResource(R.string.discord_tvs_pick_out_of_reach)) {
                away.forEach { DiscordTv(it.tv.name, stringResource(R.string.discord_tvs_pick_away), Modifier.alpha(AWAY_ALPHA)) }
            }
        }
        if (again.isNotEmpty()) {
            TvSection(stringResource(R.string.discord_tvs_pick_pair_again)) {
                again.forEach {
                    DiscordTv(it.tv.name, stringResource(R.string.discord_tvs_pick_pair_again_body), Modifier.alpha(AWAY_ALPHA))
                }
            }
        }
    }
}

@Composable
private fun DiscordTv(
    name: String,
    body: String,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    ListItem(
        supportingContent = { Text(body) },
        leadingContent = { Icon(painterResource(R.drawable.icon_tv), contentDescription = null, Modifier.size(24.dp)) },
        trailingContent = trailing,
        colors = ListItemDefaults.colors(containerColor = PhoneColors.surface),
        modifier = modifier,
    ) {
        Text(name, style = MaterialTheme.typography.bodyLarge)
    }
}

/** 10.12, 10.13 and the rest: why the last connect or disconnect didn't work, with Dismiss and, where it can help, Try again. */
@Composable
internal fun DiscordTvMessage(
    problem: DiscordTvProblem?,
    actions: DiscordTvActions,
) {
    problem ?: return
    val (title, body) =
        when (problem) {
            DiscordTvProblem.Cancelled -> {
                stringResource(R.string.discord_cancelled_title) to stringResource(R.string.discord_cancelled_body)
            }

            DiscordTvProblem.Failed -> {
                stringResource(R.string.discord_tvs_failed_title) to stringResource(R.string.discord_tvs_failed_body)
            }

            is DiscordTvProblem.OutOfReach -> {
                stringResource(R.string.discord_tvs_out_of_reach_title, problem.tvName) to
                    stringResource(R.string.discord_tvs_out_of_reach_body)
            }

            is DiscordTvProblem.CouldntDisconnect -> {
                stringResource(R.string.discord_tvs_out_of_reach_title, problem.tvName) to
                    stringResource(R.string.discord_tvs_couldnt_disconnect_body)
            }

            is DiscordTvProblem.PairAgain -> {
                stringResource(R.string.discord_tvs_pair_again_title, problem.tvName) to
                    stringResource(R.string.discord_tvs_pair_again_body)
            }

            is DiscordTvProblem.WrongFormat -> {
                updateText(problem.outdated)
            }
        }
    // Trying again can't help a TV that needs pairing or an update first.
    val retry = actions.retry.takeIf { problem !is DiscordTvProblem.PairAgain && problem !is DiscordTvProblem.WrongFormat }
    Banner(title, body, actions.dismiss, retry)
}

/** 10.7: the TVs Sign out of Discord couldn't reach, which still show the status. */
@Composable
internal fun DiscordStillShowing(
    names: List<String>,
    onDismiss: () -> Unit,
) {
    if (names.isEmpty()) return
    val joined =
        if (names.size == 1) {
            names.single()
        } else {
            stringResource(R.string.discord_tvs_and, names.dropLast(1).joinToString(", "), names.last())
        }
    Banner(
        pluralStringResource(R.plurals.discord_tvs_still_showing_title, names.size, joined),
        pluralStringResource(R.plurals.discord_tvs_still_showing_body, names.size),
        onDismiss,
        retry = null,
    )
}

@Composable
private fun Banner(
    title: String,
    body: String,
    onDismiss: () -> Unit,
    retry: (() -> Unit)?,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(PhoneColors.surface, RoundedCornerShape(16.dp))
            .border(1.dp, PhoneColors.pink, RoundedCornerShape(16.dp))
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        Muted(body)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.discord_dismiss)) }
            if (retry != null) {
                Button(
                    onClick = retry,
                    colors = ButtonDefaults.buttonColors(containerColor = PhoneColors.fillTonal, contentColor = PhoneColors.paper),
                ) { Text(stringResource(R.string.discord_try_again)) }
            }
        }
    }
}

/** A TV out of reach or to pair again is greyed, as on 10.3. */
private const val AWAY_ALPHA = 0.5f
