package ani.saikou.neo.phone

import android.graphics.BitmapFactory
import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ani.saikou.neo.phone.theme.PhoneCodeType
import ani.saikou.neo.phone.theme.PhoneColors
import ani.saikou.neo.shared.report.NotSentReason
import ani.saikou.neo.shared.report.PhoneReportState
import ani.saikou.neo.shared.report.PhoneReportStep
import ani.saikou.neo.shared.report.ReportCategory
import ani.saikou.neo.shared.report.ReportPreview
import ani.saikou.neo.shared.report.ReportScreenshot

/** What the report screens can do. [addPicture] opens the system's picture picker. */
internal class ReportActions(
    val back: () -> Unit = {},
    val pick: (ReportCategory) -> Unit = {},
    val describe: (String) -> Unit = {},
    val addPicture: () -> Unit = {},
    val removeScreenshot: (Int) -> Unit = {},
    val send: () -> Unit = {},
    val openGitHub: () -> Unit = {},
    val done: () -> Unit = {},
)

/**
 * 5.1 and 5.2 Report a bug, or 5.4 Finish report for a report from a TV, then 5.3 Report sent or 5.5 Details added.
 * Errors show as a snackbar with Try again where trying again can help (5.6). [screen] is the screen it was opened
 * from, as the report names it.
 */
@Composable
internal fun ReportBugScreen(
    state: PhoneReportState,
    version: String,
    actions: ReportActions,
    screen: String? = null,
) {
    val sent = state.step as? PhoneReportStep.Sent
    if (sent != null) {
        ReportSentScreen(sent, actions)
    } else {
        ReportForm(state, version, screen, actions)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReportForm(
    state: PhoneReportState,
    version: String,
    screen: String?,
    actions: ReportActions,
) {
    val snackbars = remember { SnackbarHostState() }
    val notSent = state.step as? PhoneReportStep.NotSent
    val message = notSent?.let { stringResource(it.reason.message()) }
    val tryAgain = stringResource(R.string.report_try_again)
    LaunchedEffect(notSent) {
        if (message == null) return@LaunchedEffect
        val retry = notSent.reason == NotSentReason.OFFLINE
        val result = snackbars.showSnackbar(message, actionLabel = tryAgain.takeIf { retry }, duration = SnackbarDuration.Long)
        if (result == SnackbarResult.ActionPerformed) actions.send()
    }
    val finishing = state.finishing
    PhoneColumn {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbars) },
            topBar = {
                TopAppBar(
                    title = {},
                    navigationIcon = {
                        IconButton(onClick = actions.back) {
                            Icon(painterResource(R.drawable.icon_arrow_back), contentDescription = stringResource(R.string.report_back))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                )
            },
            bottomBar = { SendBar(state, actions.send) },
        ) { padding ->
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        stringResource(if (finishing == null) R.string.report_title else R.string.report_finish_title),
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        if (finishing == null) {
                            stringResource(R.string.phone_report_nothing_leaves)
                        } else {
                            stringResource(R.string.report_finish_from, finishing.code, finishing.tvName, ago(finishing.sentAtEpochSeconds))
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (finishing == null) Categories(state.picked, actions.pick)
                Description(state, actions.describe)
                Screenshots(state, actions)
                if (finishing == null) Included(state.preview, version, screen)
            }
        }
    }
}

@Composable
private fun Categories(
    picked: ReportCategory?,
    pick: (ReportCategory) -> Unit,
) {
    Column(Modifier.selectableGroup()) {
        Text(
            stringResource(R.string.report_what_went_wrong),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(bottom = 8.dp).semantics { heading() },
        )
        ReportCategory.entries.forEach { category ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .selectable(selected = category == picked, role = Role.RadioButton) { pick(category) }
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(category.label()), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(category.help()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                RadioButton(selected = category == picked, onClick = null)
            }
        }
    }
}

@Composable
private fun Description(
    state: PhoneReportState,
    describe: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
            value = state.description,
            onValueChange = describe,
            label = {
                Text(
                    stringResource(
                        if (state.finishing == null) R.string.report_what_happened_optional else R.string.report_what_happened,
                    ),
                )
            },
            modifier = Modifier.fillMaxWidth(),
            minLines = 1,
            maxLines = 6,
        )
        Text(
            stringResource(R.string.report_also_on_github),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

@Composable
private fun Screenshots(
    state: PhoneReportState,
    actions: ReportActions,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.report_screenshots),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.semantics { heading() },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            state.screenshots.forEach { Thumbnail(it, actions.removeScreenshot) }
            if (state.canAddScreenshot) {
                Box(
                    Modifier
                        .size(width = 96.dp, height = 136.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, PhoneColors.outline, RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button, onClick = actions.addPicture),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.icon_add), contentDescription = null, Modifier.size(18.dp))
                        Text(stringResource(R.string.report_add_screenshot), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        Text(
            stringResource(if (state.finishing == null) R.string.report_screenshots_help else R.string.report_finish_screenshots_help),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Thumbnail(
    shot: ReportScreenshot,
    remove: (Int) -> Unit,
) {
    val image = remember(shot.id) { BitmapFactory.decodeByteArray(shot.bytes, 0, shot.bytes.size)?.asImageBitmap() }
    Box(Modifier.size(width = 96.dp, height = 136.dp).clip(RoundedCornerShape(12.dp)).background(PhoneColors.surfaceRaised)) {
        if (image != null) Image(image, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Text(
            stringResource(if (shot.thisScreen) R.string.report_this_screen else R.string.report_from_gallery),
            style = MaterialTheme.typography.labelMedium,
            modifier =
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(PhoneColors.ink.copy(alpha = 0.6f))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
        )
        IconButton(onClick = { remove(shot.id) }, modifier = Modifier.align(Alignment.TopEnd)) {
            Box(Modifier.size(28.dp).background(PhoneColors.ink.copy(alpha = 0.7f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(
                    painterResource(R.drawable.icon_close),
                    contentDescription = stringResource(R.string.report_remove_screenshot),
                    Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun Included(
    preview: ReportPreview?,
    version: String,
    screen: String?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.report_included),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.semantics { heading() },
        )
        Column(Modifier.clip(RoundedCornerShape(16.dp)), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            IncludedRow(stringResource(R.string.report_included_app), stringResource(R.string.report_included_app_body, version))
            preview?.device?.let { device ->
                val parts = listOfNotNull(device["model"], device["android"]?.let { "Android $it" }, device["network"])
                IncludedRow(stringResource(R.string.report_included_device), parts.joinToString(" · "))
            }
            screen?.let { name ->
                IncludedRow(stringResource(R.string.report_included_screen), reportTitle(name)?.let { stringResource(it) } ?: name)
            }
            if (preview != null) {
                IncludedRow(
                    stringResource(R.string.report_included_anilist),
                    preview.account?.name ?: stringResource(R.string.report_included_no_anilist),
                )
            }
            IncludedRow(stringResource(R.string.report_included_log), stringResource(R.string.report_included_log_body))
        }
    }
}

@Composable
private fun IncludedRow(
    label: String,
    body: String,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .background(PhoneColors.surface, RoundedCornerShape(4.dp))
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SendBar(
    state: PhoneReportState,
    send: () -> Unit,
) {
    val finishing = state.finishing
    val picked = state.picked
    val sending = state.step == PhoneReportStep.Sending
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val hint =
            when {
                finishing != null -> stringResource(R.string.report_adds_to, finishing.code)
                picked != null -> stringResource(R.string.report_sending_as, stringResource(picked.label()))
                else -> stringResource(R.string.report_scroll_hint)
            }
        Text(
            hint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(
            onClick = send,
            enabled = state.canSend && !sending,
            modifier = BIG_BUTTON,
            colors = ButtonDefaults.buttonColors(containerColor = PhoneColors.paper, contentColor = PhoneColors.ink),
        ) {
            when {
                sending -> ButtonLabel(R.string.report_sending)
                finishing != null -> ButtonLabel(R.string.report_send_details, R.drawable.icon_send)
                else -> ButtonLabel(R.string.report_send, R.drawable.icon_send)
            }
        }
    }
}

/** 5.3 Report sent or 5.5 Details added: the code to quote, and Open on GitHub. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReportSentScreen(
    sent: PhoneReportStep.Sent,
    actions: ReportActions,
) {
    PhoneColumn {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(if (sent.details) R.string.report_finish_title else R.string.report_title)) },
                    navigationIcon = {
                        IconButton(onClick = actions.done) {
                            Icon(painterResource(R.drawable.icon_close), contentDescription = stringResource(R.string.report_close))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                )
            },
            bottomBar = {
                Actions {
                    Button(
                        onClick = actions.openGitHub,
                        modifier = BIG_BUTTON,
                        colors = ButtonDefaults.buttonColors(containerColor = PhoneColors.paper, contentColor = PhoneColors.ink),
                    ) { ButtonLabel(R.string.report_open_github) }
                    TextButton(onClick = actions.done) { ButtonLabel(R.string.report_done) }
                }
            },
        ) { padding ->
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Icon(
                    painterResource(R.drawable.icon_check_circle),
                    contentDescription = null,
                    Modifier.size(32.dp),
                    tint = PhoneColors.pink,
                )
                Text(
                    stringResource(if (sent.details) R.string.report_details_title else R.string.phone_report_sent_title),
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.semantics { heading() },
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(PhoneColors.surface, RoundedCornerShape(16.dp))
                        .border(1.dp, PhoneColors.line, RoundedCornerShape(16.dp))
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(sent.code, style = PhoneCodeType.report)
                }
                Text(
                    stringResource(if (sent.details) R.string.report_details_body else R.string.report_sent_body),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.report_github_body),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * How long ago the TV sent it, by its clock, such as "2 minutes ago". Under a minute, or a TV clock ahead of the
 * phone's, is "just now".
 */
@Composable
internal fun ago(epochSeconds: Long): String {
    val now = System.currentTimeMillis()
    val then = epochSeconds * 1_000
    if (now - then < DateUtils.MINUTE_IN_MILLIS) return stringResource(R.string.report_just_now)
    return DateUtils.getRelativeTimeSpanString(then, now, DateUtils.MINUTE_IN_MILLIS).toString()
}

@StringRes
internal fun ReportCategory.label(): Int =
    when (this) {
        ReportCategory.PLAYBACK -> R.string.report_playback
        ReportCategory.MATCHING -> R.string.report_matching
        ReportCategory.SYNC -> R.string.report_sync
        ReportCategory.SOURCE -> R.string.report_source
        ReportCategory.DISPLAY -> R.string.report_display
        ReportCategory.OTHER -> R.string.report_other
    }

@StringRes
private fun ReportCategory.help(): Int =
    when (this) {
        ReportCategory.PLAYBACK -> R.string.report_playback_help
        ReportCategory.MATCHING -> R.string.report_matching_help
        ReportCategory.SYNC -> R.string.report_sync_help
        ReportCategory.SOURCE -> R.string.report_source_help
        ReportCategory.DISPLAY -> R.string.report_display_help
        ReportCategory.OTHER -> R.string.report_other_help
    }

@StringRes
private fun NotSentReason.message(): Int =
    when (this) {
        NotSentReason.OFFLINE -> R.string.phone_report_not_sent_offline
        NotSentReason.DAILY_LIMIT -> R.string.report_not_sent_daily
        NotSentReason.ONE_A_MINUTE -> R.string.report_not_sent_minute
    }
