package ani.saikou.neo.phone

import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import ani.saikou.neo.phone.theme.PhoneColors
import ani.saikou.neo.shared.account.AniListProfile
import ani.saikou.neo.shared.pairing.MAX_TV_NAME
import ani.saikou.neo.shared.pairing.OutdatedSide
import ani.saikou.neo.shared.pairing.PairedTv
import ani.saikou.neo.shared.pairing.ReportFromTv
import ani.saikou.neo.shared.update.AppRelease
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 2.1 Home with no TVs yet: Pair your first TV, with Scan the TV code and Type the code instead, and an empty Your
 * TVs. Once a TV is paired, 2.2: Your TVs lists each one, and Pair a TV opens the scanner. Reports sent from a TV
 * show above as Waiting for you, to finish here or dismiss (#255). A newer build of the app shows above them all (#642).
 * Each TV in [reachable] shows as in reach now, and one that needs pairing again says so (#428).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeScreen(
    profile: AniListProfile,
    onAccount: () -> Unit,
    tvs: List<PairedTv> = emptyList(),
    reachable: Set<String> = emptySet(),
    outdated: Map<String, OutdatedSide> = emptyMap(),
    onScan: () -> Unit = {},
    onType: () -> Unit = {},
    onRemoveTv: (PairedTv) -> Unit = {},
    onRenameTv: (PairedTv, String) -> Unit = { _, _ -> },
    onSendSource: (PairedTv) -> Unit = {},
    onSendSourceToAnyTv: () -> Unit = {},
    waiting: List<ReportFromTv> = emptyList(),
    onFinishReport: (ReportFromTv) -> Unit = {},
    onDismissReport: (ReportFromTv) -> Unit = {},
    update: AppRelease? = null,
    onOpenUpdate: () -> Unit = {},
) {
    // 2.3 the options sheet and 2.4 the confirm dialog, by TV ID; 2.5 the snackbar once one is removed.
    var optionsFor by rememberSaveable { mutableStateOf<String?>(null) }
    var renameFor by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmFor by rememberSaveable { mutableStateOf<String?>(null) }
    var removed by remember { mutableStateOf<String?>(null) }
    val snackbars = remember { SnackbarHostState() }
    val removedMessage = removed?.let { stringResource(R.string.home_removed, it) }
    LaunchedEffect(removedMessage) {
        if (removedMessage != null) {
            snackbars.showSnackbar(removedMessage)
            removed = null
        }
    }

    tvs.find { it.id == optionsFor }?.let { tv ->
        TvOptions(
            tv,
            inReach = tv.id in reachable,
            outdated = outdated[tv.id],
            onDismiss = { optionsFor = null },
            onPairAgain = {
                optionsFor = null
                onScan()
            },
            onSend = {
                optionsFor = null
                onSendSource(tv)
            },
            onRename = {
                optionsFor = null
                renameFor = tv.id
            },
        ) {
            optionsFor = null
            confirmFor = tv.id
        }
    }
    tvs.find { it.id == renameFor }?.let { tv ->
        RenameTvDialog(tv, onDismiss = { renameFor = null }) { name ->
            renameFor = null
            onRenameTv(tv, name)
        }
    }
    tvs.find { it.id == confirmFor }?.let { tv ->
        RemoveTvDialog(tv, onDismiss = { confirmFor = null }) {
            confirmFor = null
            onRemoveTv(tv)
            removed = tv.name
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbars) },
        floatingActionButton = {
            if (tvs.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = onScan,
                    icon = { Icon(painterResource(R.drawable.icon_add), contentDescription = null, Modifier.size(24.dp)) },
                    text = { Text(stringResource(R.string.home_pair_tv), style = MaterialTheme.typography.titleMedium) },
                    containerColor = PhoneColors.pink,
                    contentColor = PhoneColors.ink,
                )
            }
        },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    Image(
                        painterResource(R.drawable.saikou_neo_mark),
                        contentDescription = null,
                        Modifier.padding(start = 16.dp, end = 8.dp).testTag(PHONE_LOGO_TAG).size(24.dp),
                    )
                },
                title = { Wordmark() },
                actions = {
                    val account = stringResource(R.string.home_account)
                    IconButton(
                        onClick = onAccount,
                        modifier =
                            Modifier.padding(end = 4.dp).clearAndSetSemantics {
                                contentDescription = account
                                role =
                                    Role.Button
                            },
                    ) {
                        Avatar(profile.name, profile.avatarUrl, size = 32.dp, style = MaterialTheme.typography.labelLarge)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { padding ->
        PhoneColumn(Modifier.padding(padding)) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                update?.let { UpdateReady(it, onOpenUpdate) }
                if (waiting.isNotEmpty()) WaitingForYou(waiting, onFinishReport, onDismissReport)
                if (tvs.isEmpty()) PairFirstTv(onScan, onType)
                YourTvs(tvs, reachable, outdated) { optionsFor = it.id }
                if (tvs.isEmpty()) SendSourceToAnyTv(onSendSourceToAnyTv)
            }
        }
    }
}

/** "Saikou Neo", with Neo in pink, as on the splash, and the channel after it in test builds, as the TV says it (#741). */
@Composable
private fun Wordmark() {
    val saikou = stringResource(R.string.home_title_saikou)
    val neo = stringResource(R.string.home_title_neo)
    val channel = stringResource(R.string.home_title_channel)
    Text(
        buildAnnotatedString {
            append(saikou)
            append(' ')
            withStyle(SpanStyle(color = PhoneColors.pink)) { append(neo) }
            if (channel.isNotEmpty()) append(" $channel")
        },
        style = MaterialTheme.typography.titleLarge,
    )
}

/** With no TVs yet, Send a source goes to whichever TV shows its code, as TV setup asks (#753). */
@Composable
private fun SendSourceToAnyTv(onSend: () -> Unit) {
    ListItem(
        supportingContent = { Text(stringResource(R.string.home_send_source_any_body)) },
        leadingContent = { Icon(painterResource(R.drawable.icon_send), contentDescription = null, Modifier.size(24.dp)) },
        colors = ListItemDefaults.colors(containerColor = PhoneColors.surface),
        modifier = Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onSend),
    ) {
        Text(stringResource(R.string.home_send_source), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun PairFirstTv(
    onScan: () -> Unit,
    onType: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(PhoneColors.surface, RoundedCornerShape(16.dp))
            .padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(painterResource(R.drawable.icon_tv), contentDescription = null, Modifier.size(32.dp), tint = PhoneColors.pink)
        Text(
            stringResource(R.string.home_pair_first),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Step(1, R.string.home_step_one)
            Step(2, R.string.home_step_two)
        }
        Column(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Button(onClick = onScan, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Icon(painterResource(R.drawable.icon_qr_scan), contentDescription = null, Modifier.size(24.dp))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.home_scan), style = MaterialTheme.typography.titleMedium)
            }
            TextButton(onClick = onType, modifier = Modifier.height(48.dp)) {
                Icon(painterResource(R.drawable.icon_keyboard), contentDescription = null, Modifier.size(20.dp))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.home_type), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun Step(
    number: Int,
    @StringRes text: Int,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(24.dp).background(PhoneColors.fillTonal, CircleShape), contentAlignment = Alignment.Center) {
            Text(number.toString(), style = MaterialTheme.typography.labelMedium)
        }
        Text(
            stringResource(text),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

/** 8.1 A newer build is out: See update opens Updates. */
@Composable
private fun UpdateReady(
    release: AppRelease,
    onOpen: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(PhoneColors.surface, RoundedCornerShape(16.dp))
            .border(1.dp, PhoneColors.pink, RoundedCornerShape(16.dp))
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.icon_download), contentDescription = null, Modifier.size(24.dp), tint = PhoneColors.pink)
            Text(
                stringResource(R.string.phone_update_ready, releaseName(release)),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
        }
        Text(
            stringResource(if (release.channel.isPreview) R.string.phone_update_ready_body else R.string.phone_update_ready_body_stable),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Button(
                onClick = onOpen,
                colors = ButtonDefaults.buttonColors(containerColor = PhoneColors.fillTonal, contentColor = PhoneColors.paper),
            ) { Text(stringResource(R.string.phone_update_see)) }
        }
    }
}

@Composable
private fun WaitingForYou(
    reports: List<ReportFromTv>,
    onFinish: (ReportFromTv) -> Unit,
    onDismiss: (ReportFromTv) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(R.string.home_waiting),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.fillMaxWidth().semantics { heading() },
        )
        reports.forEach { report ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(PhoneColors.surface, RoundedCornerShape(16.dp))
                    .border(1.dp, PhoneColors.pink, RoundedCornerShape(16.dp))
                    .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painterResource(R.drawable.icon_bug_report),
                        contentDescription = null,
                        Modifier.size(24.dp),
                        tint = PhoneColors.pink,
                    )
                    Text(
                        stringResource(R.string.home_waiting_title, report.code, report.tvName),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                Text(
                    stringResource(R.string.home_waiting_body, ago(report.sentAtEpochSeconds)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    TextButton(onClick = { onDismiss(report) }) { Text(stringResource(R.string.home_waiting_dismiss)) }
                    Button(
                        onClick = { onFinish(report) },
                        colors = ButtonDefaults.buttonColors(containerColor = PhoneColors.fillTonal, contentColor = PhoneColors.paper),
                    ) { Text(stringResource(R.string.home_waiting_finish)) }
                }
            }
        }
    }
}

@Composable
private fun YourTvs(
    tvs: List<PairedTv>,
    reachable: Set<String>,
    outdated: Map<String, OutdatedSide>,
    onOptions: (PairedTv) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(R.string.home_your_tvs),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.fillMaxWidth().semantics { heading() },
        )
        if (tvs.isNotEmpty()) {
            Column(Modifier.clip(RoundedCornerShape(16.dp)), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                tvs.forEach { tv -> TvRow(tv, tv.id in reachable, outdated[tv.id]) { onOptions(tv) } }
            }
            return@Column
        }
        Text(
            stringResource(R.string.home_no_tvs),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .border(1.dp, PhoneColors.line, RoundedCornerShape(16.dp))
                    .padding(16.dp),
        )
    }
}

/**
 * A TV on another pairing format says which side to update (#611), since pairing again can't fix that. Otherwise, that
 * [tv] has to pair again (#428), or whether it's signed in, as it said when the phone last reached it, and then that
 * it's [inReach] now or the day it was paired.
 */
@Composable
private fun tvState(
    tv: PairedTv,
    inReach: Boolean,
    outdated: OutdatedSide?,
): String =
    when {
        outdated == OutdatedSide.Phone -> {
            stringResource(R.string.update_phone)
        }

        outdated == OutdatedSide.Tv -> {
            stringResource(R.string.update_tv)
        }

        tv.needsPairing -> {
            stringResource(R.string.home_tv_pair_again)
        }

        inReach -> {
            stringResource(if (tv.signedIn) R.string.home_tv_in_reach else R.string.home_tv_signed_out_in_reach)
        }

        else -> {
            stringResource(
                if (tv.signedIn) R.string.home_tv_paired else R.string.home_tv_signed_out,
                pairedDay(tv.pairedAtEpochSeconds),
            )
        }
    }

/** A paired TV: its name and [tvState]. The row and its menu open its options. */
@Composable
private fun TvRow(
    tv: PairedTv,
    inReach: Boolean,
    outdated: OutdatedSide?,
    onOptions: () -> Unit,
) {
    // Pairing again is the fix only when the formats match.
    val pairAgain = tv.needsPairing && outdated == null
    ListItem(
        supportingContent = { Text(tvState(tv, inReach, outdated), color = if (pairAgain) PhoneColors.pink else Color.Unspecified) },
        leadingContent = { Icon(painterResource(R.drawable.icon_tv), contentDescription = null, Modifier.size(24.dp)) },
        trailingContent = {
            IconButton(onClick = onOptions) {
                Icon(
                    painterResource(R.drawable.icon_more_vert),
                    contentDescription = stringResource(R.string.home_tv_options, tv.name),
                    Modifier.size(24.dp),
                )
            }
        },
        colors = ListItemDefaults.colors(containerColor = PhoneColors.surface),
        modifier = Modifier.clickable(onClick = onOptions),
    ) {
        Text(tv.name, style = MaterialTheme.typography.bodyLarge)
    }
}

/**
 * 2.3 A TV's options: the TV, its state, Pair again when it needs to (#428), Send a source and Remove this TV. It doesn't name the account, since the phone may
 * have signed in as someone else since.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TvOptions(
    tv: PairedTv,
    inReach: Boolean,
    outdated: OutdatedSide?,
    onDismiss: () -> Unit,
    onPairAgain: () -> Unit,
    onSend: () -> Unit,
    onRename: () -> Unit,
    onRemove: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = PhoneColors.surfaceRaised) {
        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.icon_tv), contentDescription = null, Modifier.size(24.dp), tint = PhoneColors.pink)
                Column {
                    Text(tv.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                    Text(
                        tvState(tv, inReach, outdated),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider(color = PhoneColors.line)
            // Pairing again can't fix a TV on another pairing format, so it's offered only when the formats match.
            if (tv.needsPairing && outdated == null) {
                ListItem(
                    supportingContent = { Text(stringResource(R.string.home_pair_again_body)) },
                    leadingContent = { Icon(painterResource(R.drawable.icon_qr_scan), contentDescription = null, Modifier.size(24.dp)) },
                    colors = ListItemDefaults.colors(containerColor = PhoneColors.surfaceRaised),
                    modifier = Modifier.clickable(onClick = onPairAgain).padding(horizontal = 8.dp),
                ) {
                    Text(stringResource(R.string.home_pair_again), style = MaterialTheme.typography.bodyLarge)
                }
            }
            ListItem(
                supportingContent = { Text(stringResource(R.string.home_send_source_body)) },
                leadingContent = { Icon(painterResource(R.drawable.icon_send), contentDescription = null, Modifier.size(24.dp)) },
                colors = ListItemDefaults.colors(containerColor = PhoneColors.surfaceRaised),
                modifier = Modifier.clickable(onClick = onSend).padding(horizontal = 8.dp),
            ) {
                Text(stringResource(R.string.home_send_source), style = MaterialTheme.typography.bodyLarge)
            }
            ListItem(
                supportingContent = { Text(stringResource(R.string.home_rename_tv_body)) },
                leadingContent = { Icon(painterResource(R.drawable.icon_edit), contentDescription = null, Modifier.size(24.dp)) },
                colors = ListItemDefaults.colors(containerColor = PhoneColors.surfaceRaised),
                modifier = Modifier.clickable(onClick = onRename).padding(horizontal = 8.dp),
            ) {
                Text(stringResource(R.string.home_rename_tv), style = MaterialTheme.typography.bodyLarge)
            }
            ListItem(
                supportingContent = { Text(stringResource(R.string.home_remove_tv_body)) },
                leadingContent = { Icon(painterResource(R.drawable.icon_delete), contentDescription = null, Modifier.size(24.dp)) },
                colors = ListItemDefaults.colors(containerColor = PhoneColors.surfaceRaised),
                modifier = Modifier.clickable(onClick = onRemove).padding(horizontal = 8.dp),
            ) {
                Text(stringResource(R.string.home_remove_tv), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

/** Rename this TV (#742): a name of your own, kept on this phone. Save stays off while the name is blank. */
@Composable
private fun RenameTvDialog(
    tv: PairedTv,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var name by rememberSaveable(tv.id) { mutableStateOf(tv.name) }
    val canSave = name.isNotBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(R.drawable.icon_edit), contentDescription = null, Modifier.size(24.dp)) },
        title = { Text(stringResource(R.string.home_rename_title), textAlign = TextAlign.Center) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(MAX_TV_NAME) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.home_rename_label)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (canSave) onSave(name) }),
            )
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.home_rename_cancel)) } },
        confirmButton = {
            TextButton(onClick = { onSave(name) }, enabled = canSave) { Text(stringResource(R.string.home_rename_confirm)) }
        },
        containerColor = PhoneColors.surfaceRaised,
    )
}

/** 2.4 Remove a TV? It only leaves Your TVs; the TV signs out in its own Settings (ADR 0040). */
@Composable
private fun RemoveTvDialog(
    tv: PairedTv,
    onDismiss: () -> Unit,
    onRemove: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(R.drawable.icon_delete), contentDescription = null, Modifier.size(24.dp)) },
        title = { Text(stringResource(R.string.home_remove_title, tv.name), textAlign = TextAlign.Center) },
        text = { Text(stringResource(R.string.home_remove_body)) },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.home_remove_cancel)) } },
        confirmButton = {
            TextButton(onClick = onRemove, colors = ButtonDefaults.textButtonColors(contentColor = PhoneColors.error)) {
                Text(stringResource(R.string.home_remove_confirm))
            }
        },
        containerColor = PhoneColors.surfaceRaised,
    )
}

/** The day and month, such as 31 Oct, in the order the phone's language uses. */
private fun pairedDay(epochSeconds: Long): String {
    val locale = Locale.getDefault()
    return SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "dMMM"), locale).format(Date(epochSeconds * 1_000))
}
