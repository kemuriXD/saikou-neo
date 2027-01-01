package ani.saikou.neo.tv.settings

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import ani.saikou.neo.shared.about.noteBlocks
import ani.saikou.neo.shared.settings.appVersion
import ani.saikou.neo.shared.update.AppRelease
import ani.saikou.neo.shared.update.AppUpdateState
import ani.saikou.neo.shared.update.ReleaseChannel
import ani.saikou.neo.shared.update.UpdateStep
import ani.saikou.neo.shared.update.plainNotes
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoDialog
import ani.saikou.neo.tv.ui.NeoDialogButtons
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.PanelHeading
import java.text.DateFormat
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * The app's updates (#78), in Settings > About: their [state], or null in builds that don't check, which hide them.
 * Check for updates calls [onCheck], Update now and Try again [onInstall] with the build, Cancel [onCancel], Open
 * settings [onOpenPermission], and picking the update channel on a preview build [onFollow] (#638).
 */
class AppUpdates(
    val state: AppUpdateState? = null,
    val onCheck: () -> Unit = {},
    val onInstall: (AppRelease) -> Unit = {},
    val onCancel: () -> Unit = {},
    val onOpenPermission: () -> Unit = {},
    val onFollow: (ReleaseChannel) -> Unit = {},
)

internal const val UPDATE_CHECK_TAG = "update-check"
internal const val UPDATE_ACTION_TAG = "update-action"
internal const val UPDATE_CHANNEL_TAG = "update-channel"
internal const val UPDATE_DIALOG_TAG = "update-dialog"
internal const val UPDATE_DIALOG_FIRST_TAG = "update-dialog-first"

internal fun otherVersionTag(release: AppRelease) = "update-other-${release.tag}"

internal fun updateChannelChoiceTag(channel: ReleaseChannel) = "update-channel-${channel.name.lowercase()}"

/** Where focus goes for updates, and what's open: the update channel panel, or a build's dialog. */
internal class UpdatesUi {
    val check = FocusRequester()
    val channel = FocusRequester()
    private val rows = mutableMapOf<String, FocusRequester>()
    var choosingChannel by mutableStateOf(false)

    /** The build whose dialog is open. */
    var open by mutableStateOf<AppRelease?>(null)

    /** The row that opened what's open. */
    var openedFrom = check

    /** The row that opened what just closed, for focus to go back to. */
    var back by mutableStateOf<FocusRequester?>(null)

    fun row(release: AppRelease): FocusRequester = rows.getOrPut(release.tag) { FocusRequester() }
}

/** The stable app, which a preview build can install beside itself. */
private val AppUpdateState.stable get() = others.firstOrNull { channel.isPreview && !it.channel.isPreview }

private fun AppUpdateState.stepFor(release: AppRelease): UpdateStep =
    if ((target == null && release == available) || target?.tag == release.tag) step else UpdateStep.Idle

/** How the last check went, or null before there was one. */
@Composable
internal fun checkStatus(state: AppUpdateState): String? {
    val last = state.lastChecked
    return when {
        state.checking -> stringResource(R.string.updates_checking)
        state.checkFailed -> stringResource(R.string.updates_check_failed)
        state.available == null && last != null -> stringResource(R.string.updates_checked_up_to_date, ago(last))
        last != null -> stringResource(R.string.updates_checked, ago(last))
        else -> null
    }
}

/** The newer build, if there is one, the update channel on a preview build, and the other builds it can install. */
@Composable
internal fun UpdateRows(
    updates: AppUpdates,
    ui: UpdatesUi,
    category: FocusRequester,
) {
    val state = updates.state ?: return
    val toCategory = Modifier.focusProperties { left = category }
    val row: @Composable (AppRelease, String, String) -> Unit = { release, title, tag ->
        NavRow(
            title,
            stringResource(R.string.updates_released, date(release.publishedAt), size(release.apkSize)),
            stepValue(state.stepFor(release)),
            tag,
            onClick = {
                ui.openedFrom = ui.row(release)
                ui.open = release
            },
            modifier = toCategory.focusRequester(ui.row(release)),
            chevron = true,
        )
    }
    state.available?.let { row(it, stringResource(R.string.updates_available, name(it)), UPDATE_ACTION_TAG) }
    if (state.channel.isPreview) {
        NavRow(
            stringResource(R.string.updates_channel),
            stringResource(R.string.updates_channel_help),
            stringResource(channelName(state.followed)),
            UPDATE_CHANNEL_TAG,
            onClick = { ui.choosingChannel = true },
            modifier = toCategory.focusRequester(ui.channel),
        )
    }
    // Stable is one of the update channel's choices.
    (state.others - setOfNotNull(state.stable)).forEach { row(it, name(it), otherVersionTag(it)) }
}

/** How a build's install is going, in its row, or "" before it starts. */
@Composable
private fun stepValue(step: UpdateStep): String =
    when (step) {
        UpdateStep.Idle -> ""
        is UpdateStep.Downloading -> stringResource(R.string.updates_row_downloading, (step.part * PERCENT).toInt())
        is UpdateStep.NeedsPermission, UpdateStep.Installing -> stringResource(R.string.updates_row_waiting)
        UpdateStep.Mismatch, UpdateStep.Failed -> stringResource(R.string.updates_row_failed)
    }

private val UpdateStep.Downloading.part get() = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f

@Composable
private fun name(release: AppRelease) = appVersion(release.version.toString(), release.channel.name.lowercase())

@Composable
private fun size(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)

/** The update channel panel and a build's dialog, which each go back to the row that opened them. */
@Composable
internal fun BoxScope.UpdatePanels(
    updates: AppUpdates,
    ui: UpdatesUi,
) {
    LaunchedEffect(ui.back) {
        // The build's row can go while its dialog is open, as once it's installed.
        ui.back?.let { back ->
            val _ = runCatching { check(back.requestFocus()) }.recoverCatching { ui.check.requestFocus() }
        }
        ui.back = null
    }
    val state = updates.state ?: return
    SlidingPanel(state.followed.takeIf { ui.choosingChannel }) { followed, active, motion ->
        UpdateChannelPanel(
            followed,
            state.stable,
            onChoose = { channel ->
                updates.onFollow(channel)
                ui.choosingChannel = false
                ui.back = ui.channel
            },
            onStable = { release ->
                ui.choosingChannel = false
                ui.openedFrom = ui.channel
                ui.open = release
            },
            onClose = {
                ui.choosingChannel = false
                ui.back = ui.channel
            },
            active = active,
            modifier = motion,
        )
    }
    SlidingPanel(ui.open) { release, active, _ ->
        ReleaseDialog(release, state.stepFor(release), separateApp = release == state.stable, updates, active) {
            ui.open = null
            ui.back = ui.openedFrom
        }
    }
}

/**
 * The update channel's choices in a panel on the right, with focus on [followed]. Picking one calls [onChoose]. The
 * [stable] app, when it can be installed beside this one, is one of them, and picking it calls [onStable].
 */
@Composable
private fun BoxScope.UpdateChannelPanel(
    followed: ReleaseChannel,
    stable: AppRelease?,
    onChoose: (ReleaseChannel) -> Unit,
    onStable: (AppRelease) -> Unit,
    onClose: () -> Unit,
    active: Boolean,
    modifier: Modifier,
) {
    val current = remember { FocusRequester() }
    LaunchedEffect(Unit) { current.requestFocus() }
    val title = stringResource(R.string.updates_channel)
    SidePanel(title, active, onClose, modifier) {
        PanelHeading(title, stringResource(R.string.updates_channel_panel_help))
        CHANNELS.forEach { channel ->
            val detail =
                if (channel == ReleaseChannel.ALPHA) R.string.updates_channel_alpha_detail else R.string.updates_channel_beta_detail
            Choice(
                stringResource(channelName(channel)),
                stringResource(detail),
                selected = channel == followed,
                onClick = { onChoose(channel) },
                modifier =
                    Modifier
                        .testTag(updateChannelChoiceTag(channel))
                        .then(if (channel == followed) Modifier.focusRequester(current) else Modifier),
            )
        }
        stable?.let {
            Choice(
                stringResource(R.string.updates_channel_stable),
                stringResource(R.string.updates_channel_stable_detail),
                selected = false,
                onClick = { onStable(it) },
                modifier = Modifier.testTag(updateChannelChoiceTag(it.channel)),
            )
        }
    }
}

private val CHANNELS = listOf(ReleaseChannel.ALPHA, ReleaseChannel.BETA)

private fun channelName(channel: ReleaseChannel) =
    if (channel == ReleaseChannel.ALPHA) R.string.updates_channel_alpha else R.string.updates_channel_beta

/**
 * Installing [release], in the middle of the dimmed screen: what's in it, then how the download is going, what Android
 * needs, or why it didn't install. Focus starts each step on its first button. Closing it stops nothing. A [separateApp]
 * is stable beside a preview build, which starts from nothing, so it says what there is to do again.
 */
@Composable
private fun BoxScope.ReleaseDialog(
    release: AppRelease,
    step: UpdateStep,
    separateApp: Boolean,
    updates: AppUpdates,
    active: Boolean,
    onClose: () -> Unit,
) {
    val name = if (separateApp) stringResource(R.string.updates_stable_name, release.version.toString()) else name(release)
    val first = remember { FocusRequester() }
    LaunchedEffect(step::class, (step as? UpdateStep.NeedsPermission)?.screenOpened) { first.requestFocus() }
    BackHandler(enabled = active, onBack = onClose)
    val look = stepLook(step, name, separateApp)
    val failed = step == UpdateStep.Mismatch || step == UpdateStep.Failed
    // What changed, which Up and Down scroll while the buttons keep focus.
    val notes = remember(release) { noteBlocks(release.notes) }
    val scroll = rememberScrollState()
    NeoDialog(
        look.title,
        Modifier
            .testTag(UPDATE_DIALOG_TAG)
            .focusProperties { onExit = { if (active) cancelFocusChange() } }
            .then(if (step == UpdateStep.Idle && !separateApp) Modifier.remoteScrolls(scroll) else Modifier)
            .focusGroup(),
        body = look.body ?: stringResource(R.string.updates_released, date(release.publishedAt), size(release.apkSize)),
        icon = if (failed) NeoIcons.Warning else NeoIcons.Download,
        iconTint = if (failed) NeoTheme.colors.warning else Color.Unspecified,
        width = ReleaseDialogWidth,
    ) {
        if (step is UpdateStep.Downloading) Progress(step.part)
        if (step == UpdateStep.Idle) {
            if (separateApp) {
                StartsAgain()
            } else {
                if (notes.isNotEmpty()) NotesList(scroll, NotesHeight) { notes.forEach { NoteBlock(it) } }
            }
        }
        NeoDialogButtons(Modifier.padding(top = NeoTheme.dimensions.space3)) {
            val firstButton = Modifier.focusRequester(first).testTag(UPDATE_DIALOG_FIRST_TAG)
            val close: @Composable (Int) -> Unit = { NeoButton(stringResource(it), onClick = onClose) }
            when {
                step is UpdateStep.Downloading -> {
                    NeoButton(stringResource(R.string.updates_carry_on), onClick = onClose, modifier = firstButton)
                    NeoButton(stringResource(R.string.updates_cancel), onClick = updates.onCancel)
                }

                step is UpdateStep.NeedsPermission && step.screenOpened != false -> {
                    NeoButton(stringResource(R.string.updates_allow_open), onClick = updates.onOpenPermission, modifier = firstButton)
                    close(R.string.updates_not_now)
                }

                else -> {
                    val go =
                        when {
                            failed -> R.string.updates_try_again
                            step == UpdateStep.Idle && separateApp -> R.string.updates_install_stable
                            step == UpdateStep.Idle -> R.string.updates_update_now
                            else -> R.string.updates_install
                        }
                    NeoButton(
                        stringResource(go),
                        onClick = { updates.onInstall(release) },
                        modifier = firstButton,
                        icon = if (failed) NeoIcons.Reset else NeoIcons.Download,
                    )
                    close(R.string.updates_not_now)
                }
            }
        }
    }
}

private class StepLook(
    val title: String,
    // Or null for when it came out and its size.
    val body: String? = null,
)

@Composable
private fun stepLook(
    step: UpdateStep,
    name: String,
    separateApp: Boolean,
): StepLook =
    when (step) {
        UpdateStep.Idle -> {
            if (separateApp) {
                StepLook(stringResource(R.string.updates_stable_title), stringResource(R.string.updates_separate_app))
            } else {
                StepLook(stringResource(R.string.updates_update_to, name))
            }
        }

        is UpdateStep.Downloading -> {
            StepLook(
                stringResource(R.string.updates_downloading, name),
                stringResource(R.string.updates_downloaded, size(step.done), size(step.total)),
            )
        }

        is UpdateStep.NeedsPermission -> {
            val body = if (step.screenOpened == false) R.string.updates_allow_steps else R.string.updates_allow_body
            StepLook(stringResource(R.string.updates_allow_title), stringResource(body))
        }

        UpdateStep.Installing -> {
            StepLook(stringResource(R.string.updates_installing, name), stringResource(R.string.updates_installing_body))
        }

        UpdateStep.Mismatch -> {
            StepLook(stringResource(R.string.updates_not_installed, name), stringResource(R.string.updates_mismatch))
        }

        UpdateStep.Failed -> {
            StepLook(stringResource(R.string.updates_not_installed, name), stringResource(R.string.updates_failed))
        }
    }

@Composable
private fun Progress(part: Float) {
    val colors = NeoTheme.colors
    val shape = RoundedCornerShape(ProgressHeight / 2)
    Box(
        Modifier
            .padding(vertical = 8.dp)
            .fillMaxWidth()
            .height(ProgressHeight)
            .background(colors.glassHigh, shape),
    ) {
        Box(Modifier.fillMaxWidth(part).height(ProgressHeight).background(colors.accentFill, shape))
    }
}

/** What the stable app starts without, as it's an app of its own. */
@Composable
private fun StartsAgain() {
    val colors = NeoTheme.colors
    Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            NeoIcons.Profile to R.string.updates_stable_sign_in,
            NeoIcons.Puzzle to R.string.updates_stable_sources,
            NeoIcons.Settings to R.string.updates_stable_settings,
        ).forEach { (icon, text) ->
            Row(
                Modifier.fillMaxWidth().background(colors.row, RoundedCornerShape(NeoTheme.dimensions.radiusCard)).padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
                Text(stringResource(text), style = NeoTheme.typography.label, color = colors.textPrimary)
            }
        }
    }
}

private val ReleaseDialogWidth = 500.dp
private val ProgressHeight = 6.dp
private val NotesHeight = 220.dp
private const val PERCENT = 100

/** How long ago [seconds] since 1970 was, such as "2 hours ago". */
@Composable
private fun ago(seconds: Long): String {
    val now = System.currentTimeMillis()
    // Under a minute reads as "0 minutes ago" from the platform, so say it plainly.
    if (now - seconds * MILLIS < DateUtils.MINUTE_IN_MILLIS) return stringResource(R.string.updates_just_now)
    return DateUtils
        .getRelativeTimeSpanString(seconds * MILLIS, now, DateUtils.MINUTE_IN_MILLIS)
        .toString()
        .replaceFirstChar { it.lowercase() }
}

/** An ISO 8601 time from GitHub as a date in the TV's language, or as it came if it can't be read. */
internal fun date(iso: String): String =
    try {
        val parsed = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).parse(iso)
        parsed?.let { DateFormat.getDateInstance(DateFormat.MEDIUM).format(it) } ?: iso
    } catch (e: ParseException) {
        iso.substringBefore('T')
    }

private const val MILLIS = 1000L
