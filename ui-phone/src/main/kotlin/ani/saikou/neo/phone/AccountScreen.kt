package ani.saikou.neo.phone

import androidx.annotation.DrawableRes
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
import ani.saikou.neo.phone.theme.PhoneDimensions
import ani.saikou.neo.shared.account.AniListProfile

/** 6.1 Profile: the AniList profile, connections, About and Sign out, which asks first (6.2). A tab, so it has no Back. */
@Composable
internal fun AccountScreen(
    profile: AniListProfile,
    version: String,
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
    if (asking) {
        ConfirmSheet(
            R.drawable.icon_logout,
            title = stringResource(R.string.account_sign_out_title),
            // Paired TVs stay signed in (ADR 0040).
            body = stringResource(R.string.account_sign_out_body),
            keep = stringResource(R.string.account_sign_out_cancel),
            act = stringResource(R.string.account_sign_out),
            onDismiss = { asking = false },
            onAct = onSignOut,
        )
    }
    PhonePage(stringResource(R.string.account_title), onBack = null) {
        ProfileCard(profile.name, stringResource(R.string.account_signed_in_with), profile.avatarUrl)
        // Only in builds that can sign in to MyAnimeList (ADR 0082) or Discord (ADR 0045).
        if (onMyAnimeList != null || onDiscord != null) Connections(onMyAnimeList, onDiscord)
        About(profile, version, onOpen, crashReports, onCrashReports, onReportBug, updates, onUpdates)
        PhoneButton(onClick = { asking = true }, modifier = WIDE, look = ButtonLook.Danger) {
            ButtonLabel(R.string.account_sign_out, R.drawable.icon_logout)
        }
    }
}

/** Who the phone is signed in as, on AniList or Discord. */
@Composable
internal fun ProfileCard(
    name: String,
    body: String,
    avatarUrl: String?,
) {
    PhoneCard(outlined = false) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(PhoneDimensions.space4),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(name, avatarUrl, size = 60.dp, style = MaterialTheme.typography.titleLarge)
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleLarge)
                Text(body, style = MaterialTheme.typography.bodySmall, color = PhoneColors.textSecondary)
            }
        }
    }
}

/** 9.0 and 10.0 Connections: MyAnimeList and Discord each open their own page. */
@Composable
private fun Connections(
    onMyAnimeList: (() -> Unit)?,
    onDiscord: (() -> Unit)?,
) {
    TitledGroup(stringResource(R.string.account_connections)) {
        onMyAnimeList?.let { OpenRow(R.string.account_mal, stringResource(R.string.account_mal_body), it) }
        onDiscord?.let { OpenRow(R.string.account_discord, stringResource(R.string.account_discord_body), it) }
    }
}

/** A row that opens a page, or the browser with its [end]. */
@Composable
private fun OpenRow(
    @StringRes label: Int,
    body: String,
    onOpen: () -> Unit,
    @DrawableRes end: Int = R.drawable.icon_chevron_right,
) {
    PhoneRow(stringResource(label), Modifier.clickable(onClick = onOpen), help = body) { RowEnd(end) }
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
    TitledGroup(stringResource(R.string.account_about)) {
        // Only ever open AniList's own pages from a value the server sent.
        profile.siteUrl?.takeIf { it.startsWith("https://anilist.co/") }?.let { url ->
            val body = stringResource(R.string.account_profile_body)
            OpenRow(R.string.account_profile, body, { onOpen(url) }, end = R.drawable.icon_open_external)
        }
        // Only in builds that can send reports.
        onReportBug?.let { OpenRow(R.string.account_report_bug, stringResource(R.string.account_report_bug_body), it) }
        // Only in builds that check for updates (#642). It says when one is out.
        onUpdates?.let { OpenRow(R.string.account_updates, updates ?: stringResource(R.string.account_updates_up_to_date), it) }
        CrashReportsRow(crashReports, onCrashReports)
        PhoneRow(stringResource(R.string.account_version), help = version)
    }
}

/** Send crash reports, with its switch. Profile and Welcome both have it, so it can be turned off before signing in. */
@Composable
internal fun CrashReportsRow(
    on: Boolean,
    onChange: (Boolean) -> Unit,
) {
    PhoneRow(
        stringResource(R.string.account_crash_reports),
        Modifier.toggleable(value = on, role = Role.Switch, onValueChange = onChange),
        help = stringResource(R.string.account_crash_reports_body),
    ) { PhoneSwitch(on) }
}
