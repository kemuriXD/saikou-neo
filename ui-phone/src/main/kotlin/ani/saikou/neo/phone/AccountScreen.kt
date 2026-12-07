package ani.saikou.neo.phone

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ani.saikou.neo.phone.theme.PhoneColors
import ani.saikou.neo.shared.account.AniListProfile

/**
 * 6.1 Account: the AniList profile, About and Sign out, which asks first (6.2). On a tablet the whole page, app bar
 * too, sits in the centred column, so Back stays next to what it closes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AccountScreen(
    profile: AniListProfile,
    version: String,
    onBack: () -> Unit,
    onOpen: (url: String) -> Unit,
    onSignOut: () -> Unit = {},
    crashReports: Boolean = true,
    onCrashReports: (Boolean) -> Unit = {},
    onReportBug: (() -> Unit)? = null,
    updates: String? = null,
    onUpdates: (() -> Unit)? = null,
    onMyAnimeList: (() -> Unit)? = null,
    onDiscord: (() -> Unit)? = null,
) {
    var asking by rememberSaveable { mutableStateOf(false) }
    if (asking) SignOutDialog(onDismiss = { asking = false }, onSignOut = onSignOut)
    PhoneColumn {
        Scaffold(
            topBar = {
                LargeTopAppBar(
                    title = { Text(stringResource(R.string.account_title)) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(painterResource(R.drawable.icon_arrow_back), contentDescription = stringResource(R.string.account_back))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                )
            },
        ) { padding ->
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Profile(profile)
                // Only in builds that can sign in to MyAnimeList (ADR 0082) or Discord (ADR 0045).
                if (onMyAnimeList != null || onDiscord != null) Connections(onMyAnimeList, onDiscord)
                About(profile, version, onOpen, crashReports, onCrashReports, onReportBug, updates, onUpdates)
                OutlinedButton(onClick = { asking = true }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                    Icon(painterResource(R.drawable.icon_logout), contentDescription = null, Modifier.size(20.dp))
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.account_sign_out), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun Profile(profile: AniListProfile) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(PhoneColors.surface, RoundedCornerShape(16.dp))
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(profile.name, profile.avatarUrl, size = 56.dp, style = MaterialTheme.typography.titleLarge)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(profile.name, style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.account_signed_in_with),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 9.0 and 10.0 Connections: MyAnimeList and Discord each open their own page. */
@Composable
private fun Connections(
    onMyAnimeList: (() -> Unit)?,
    onDiscord: (() -> Unit)?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.account_connections),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.fillMaxWidth().semantics { heading() },
        )
        Column(Modifier.clip(RoundedCornerShape(16.dp)), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            onMyAnimeList?.let { ConnectionRow(R.string.account_mal, R.string.account_mal_body, it) }
            onDiscord?.let { ConnectionRow(R.string.account_discord, R.string.account_discord_body, it) }
        }
    }
}

@Composable
private fun ConnectionRow(
    @StringRes label: Int,
    @StringRes body: Int,
    onOpen: () -> Unit,
) {
    AboutRow(
        label = stringResource(label),
        body = stringResource(body),
        modifier = Modifier.clickable(onClick = onOpen),
        trailing = {
            Icon(painterResource(R.drawable.icon_chevron_right), contentDescription = null, Modifier.size(24.dp))
        },
    )
}

@Composable
private fun About(
    profile: AniListProfile,
    version: String,
    onOpen: (url: String) -> Unit,
    crashReports: Boolean,
    onCrashReports: (Boolean) -> Unit,
    onReportBug: (() -> Unit)?,
    updates: String?,
    onUpdates: (() -> Unit)?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(R.string.account_about),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.fillMaxWidth().semantics { heading() },
        )
        Column(Modifier.clip(RoundedCornerShape(16.dp)), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            // Only ever open AniList's own pages from a value the server sent.
            profile.siteUrl?.takeIf { it.startsWith("https://anilist.co/") }?.let { url ->
                AboutRow(
                    label = stringResource(R.string.account_profile),
                    body = stringResource(R.string.account_profile_body),
                    modifier = Modifier.clickable { onOpen(url) },
                    trailing = {
                        Icon(painterResource(R.drawable.icon_open_external), contentDescription = null, Modifier.size(24.dp))
                    },
                )
            }
            // Only in builds that can send reports.
            onReportBug?.let { report ->
                AboutRow(
                    label = stringResource(R.string.account_report_bug),
                    body = stringResource(R.string.account_report_bug_body),
                    modifier = Modifier.clickable(onClick = report),
                    trailing = {
                        Icon(painterResource(R.drawable.icon_chevron_right), contentDescription = null, Modifier.size(24.dp))
                    },
                )
            }
            // Only in builds that check for updates (#642). It says when one is out.
            onUpdates?.let { open ->
                AboutRow(
                    label = stringResource(R.string.account_updates),
                    body = updates ?: stringResource(R.string.account_updates_up_to_date),
                    modifier = Modifier.clickable(onClick = open),
                    trailing = {
                        Icon(painterResource(R.drawable.icon_chevron_right), contentDescription = null, Modifier.size(24.dp))
                    },
                )
            }
            CrashReportsRow(crashReports, onCrashReports)
            AboutRow(label = stringResource(R.string.account_version), body = version)
        }
    }
}

/** Send crash reports, with its switch. Account and Welcome both have it, so it can be turned off before signing in. */
@Composable
internal fun CrashReportsRow(
    on: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    AboutRow(
        label = stringResource(R.string.account_crash_reports),
        body = stringResource(R.string.account_crash_reports_body),
        modifier = modifier.toggleable(value = on, role = Role.Switch, onValueChange = onChange),
        trailing = { Switch(checked = on, onCheckedChange = null) },
    )
}

/** A two-line list row on surface, 4 dp corners inside the list's 16 dp ones. */
@Composable
private fun AboutRow(
    label: String,
    body: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    shape: RoundedCornerShape = RoundedCornerShape(4.dp),
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .background(PhoneColors.surface, shape)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing?.invoke()
    }
}

/** 6.2 Sign out on this phone? Paired TVs stay signed in (ADR 0040). */
@Composable
private fun SignOutDialog(
    onDismiss: () -> Unit,
    onSignOut: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.account_sign_out_title)) },
        text = { Text(stringResource(R.string.account_sign_out_body)) },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.account_sign_out_cancel)) } },
        confirmButton = { TextButton(onClick = onSignOut) { Text(stringResource(R.string.account_sign_out)) } },
        containerColor = PhoneColors.surfaceRaised,
    )
}
