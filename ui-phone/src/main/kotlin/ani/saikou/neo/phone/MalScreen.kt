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
    ConnectionPage(stringResource(R.string.mal_title), actions.back) {
        state.problem?.let { MalMessage(it, actions) }
        Muted(stringResource(R.string.mal_body))
        Button(
            onClick = actions.openPicker,
            enabled = state.connecting == null,
            colors = ButtonDefaults.buttonColors(containerColor = PhoneColors.fillTonal, contentColor = PhoneColors.paper),
        ) { Text(stringResource(R.string.mal_connect)) }
        TvSection(stringResource(R.string.mal_your_tvs)) {
            if (state.tvs.isEmpty()) {
                Muted(stringResource(R.string.mal_no_tvs))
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
    ConnectionPage(stringResource(R.string.mal_connect), onBack) {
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
            TvSection(stringResource(R.string.mal_pick_ready)) {
                ready.forEach { row ->
                    val body = if (row.tv.signedIn) R.string.mal_pick_in_reach else R.string.mal_pick_in_reach_signed_out
                    MalTv(row.tv.name, stringResource(body), Modifier.clickable { onPick(row.tv.id) })
                }
            }
        }
        if (away.isNotEmpty()) {
            TvSection(stringResource(R.string.mal_pick_out_of_reach)) {
                away.forEach { row -> MalTv(row.tv.name, stringResource(R.string.mal_pick_away), Modifier.alpha(AWAY_ALPHA)) }
            }
        }
    }
}

/** A page under a large app bar with Back, its content 24 dp apart, as on Account. MyAnimeList and Discord use it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConnectionPage(
    title: String,
    onBack: () -> Unit,
    snackbars: SnackbarHostState? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    PhoneColumn {
        Scaffold(
            topBar = {
                LargeTopAppBar(
                    title = { Text(title) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(painterResource(R.drawable.icon_arrow_back), contentDescription = stringResource(R.string.account_back))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                )
            },
            snackbarHost = { snackbars?.let { SnackbarHost(it) } },
        ) { padding ->
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
                content = content,
            )
        }
    }
}

@Composable
internal fun Muted(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** A heading over a list of TVs, 2 dp apart inside 16 dp corners. MyAnimeList and Discord use it. */
@Composable
internal fun TvSection(
    title: String,
    rows: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.fillMaxWidth().semantics { heading() })
        Column(Modifier.clip(RoundedCornerShape(16.dp)), verticalArrangement = Arrangement.spacedBy(2.dp)) { rows() }
    }
}

@Composable
private fun MalTv(
    name: String,
    body: String,
    modifier: Modifier = Modifier,
) {
    ListItem(
        supportingContent = { Text(body) },
        leadingContent = { Icon(painterResource(R.drawable.icon_tv), contentDescription = null, Modifier.size(24.dp)) },
        colors = ListItemDefaults.colors(containerColor = PhoneColors.surface),
        modifier = modifier,
    ) {
        Text(name, style = MaterialTheme.typography.bodyLarge)
    }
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
            TextButton(onClick = actions.dismiss) { Text(stringResource(R.string.mal_dismiss)) }
            // Signing in again can't help a TV that isn't signed in to AniList or needs an update.
            if (problem !is MalProblem.NotSignedIn && problem !is MalProblem.WrongFormat) {
                Button(
                    onClick = actions.retry,
                    colors = ButtonDefaults.buttonColors(containerColor = PhoneColors.fillTonal, contentColor = PhoneColors.paper),
                ) { Text(stringResource(R.string.mal_try_again)) }
            }
        }
    }
}

/** A TV out of reach is greyed, as on 9.2. */
private const val AWAY_ALPHA = 0.5f
