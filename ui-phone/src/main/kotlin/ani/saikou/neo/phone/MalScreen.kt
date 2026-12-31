package ani.saikou.neo.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ani.saikou.neo.phone.theme.PhoneColors
import ani.saikou.neo.shared.account.MalConnectState
import ani.saikou.neo.shared.account.MalProblem
import ani.saikou.neo.shared.account.MalTvRow

/** What Settings > MyAnimeList does. */
internal class MalActions(
    val back: () -> Unit = {},
    val openPicker: () -> Unit = {},
    val retry: () -> Unit = {},
    val dismiss: () -> Unit = {},
)

/**
 * 9.1 and 9.3 to 9.6 MyAnimeList: what it does, Connect to a TV, and Your TVs with who each is connected as. A connect
 * that didn't work shows a message at the top (ADR 0082).
 */
@Composable
internal fun MalScreen(
    state: MalConnectState,
    actions: MalActions,
) {
    PhonePage(stringResource(R.string.mal_title), actions.back) {
        state.problem?.let { MalMessage(it, actions) }
        Muted(stringResource(R.string.mal_body))
        PhoneButton(
            onClick = actions.openPicker,
            enabled = state.connecting == null,
            look = ButtonLook.Glass,
        ) { ButtonLabel(R.string.mal_connect) }
        TitledGroup(stringResource(R.string.mal_your_tvs), icons = true) {
            if (state.tvs.isEmpty()) {
                PhoneRow(stringResource(R.string.mal_no_tvs))
            } else {
                state.tvs.forEach { row -> MalTv(row.tv.name, connection(row, state.connecting)) }
            }
        }
    }
}

/** What a TV's row says: connecting, or who it's connected as, and whether it was out of reach. */
@Composable
private fun connection(
    row: MalTvRow,
    connecting: String?,
): String {
    if (connecting == row.tv.name) return stringResource(R.string.mal_connecting)
    val who = row.connectedAs?.let { stringResource(R.string.mal_connected_as, it) } ?: stringResource(R.string.mal_not_connected)
    return if (row.inReach == false) stringResource(R.string.mal_out_of_reach_suffix, who) else who
}

/**
 * 9.2 Connect to a TV: the TVs in reach, which a press connects, and the ones out of reach, greyed. While the phone is
 * still looking it says so.
 */
@Composable
internal fun MalPickerScreen(
    state: MalConnectState,
    onBack: () -> Unit,
    onPick: (tvId: String) -> Unit,
) {
    PhonePage(stringResource(R.string.mal_connect), onBack) {
        Muted(stringResource(R.string.mal_pick_body))
        val ready = state.tvs.filter { it.inReach == true }
        val away = state.tvs.filter { it.inReach == false }
        if (state.finding && ready.isEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Spinner()
                Muted(stringResource(R.string.mal_pick_looking))
            }
        }
        if (ready.isNotEmpty()) {
            TitledGroup(stringResource(R.string.mal_pick_ready), icons = true) {
                ready.forEach { row ->
                    val body = if (row.tv.signedIn) R.string.mal_pick_in_reach else R.string.mal_pick_in_reach_signed_out
                    MalTv(row.tv.name, stringResource(body), Modifier.clickable { onPick(row.tv.id) })
                }
            }
        }
        if (away.isNotEmpty()) {
            TitledGroup(stringResource(R.string.mal_pick_out_of_reach), icons = true) {
                away.forEach { row -> MalTv(row.tv.name, stringResource(R.string.mal_pick_away), Modifier.alpha(AWAY_ALPHA)) }
            }
        }
    }
}

@Composable
internal fun Muted(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun MalTv(
    name: String,
    body: String,
    modifier: Modifier = Modifier,
) {
    PhoneRow(name, modifier, help = body, icon = R.drawable.icon_tv)
}

/** 9.4 to 9.6: why the last connect didn't work, with Dismiss and, where trying again can help, Try again. */
@Composable
private fun MalMessage(
    problem: MalProblem,
    actions: MalActions,
) {
    val (title, body) =
        when (problem) {
            MalProblem.Cancelled -> {
                stringResource(R.string.mal_cancelled_title) to stringResource(R.string.mal_cancelled_body)
            }

            MalProblem.Expired -> {
                stringResource(R.string.mal_expired_title) to stringResource(R.string.mal_expired_body)
            }

            MalProblem.Failed -> {
                stringResource(R.string.mal_failed_title) to stringResource(R.string.mal_failed_body)
            }

            is MalProblem.OutOfReach -> {
                stringResource(R.string.mal_out_of_reach_title, problem.tvName) to stringResource(R.string.mal_out_of_reach_body)
            }

            is MalProblem.NotSignedIn -> {
                stringResource(R.string.mal_not_signed_in_title, problem.tvName) to stringResource(R.string.mal_not_signed_in_body)
            }

            is MalProblem.WrongFormat -> {
                updateText(problem.outdated)
            }
        }
    MessageCard(title, body) {
        PhoneButton(onClick = actions.dismiss, look = ButtonLook.Quiet) { ButtonLabel(R.string.mal_dismiss) }
        // Signing in again can't help a TV that isn't signed in to AniList or needs an update.
        if (problem !is MalProblem.NotSignedIn && problem !is MalProblem.WrongFormat) {
            PhoneButton(onClick = actions.retry, look = ButtonLook.Glass) { ButtonLabel(R.string.mal_try_again) }
        }
    }
}

/** A TV out of reach is greyed, as on 9.2. */
private const val AWAY_ALPHA = 0.5f
