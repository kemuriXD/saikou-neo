package ani.saikou.neo.tv.settings

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import ani.saikou.neo.shared.settings.appVersion
import ani.saikou.neo.shared.update.AppRelease
import ani.saikou.neo.shared.update.AppUpdateState
import ani.saikou.neo.shared.update.ReleaseChannel
import ani.saikou.neo.shared.update.UpdateStep
import ani.saikou.neo.shared.update.plainNotes
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoIcons
import java.text.DateFormat
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Settings > Updates (#78): its [state], or null in builds that don't check, which hide it. Check now calls [onCheck],
 * Install and Try again [onInstall] with the build, Cancel [onCancel], Open settings [onOpenPermission], and picking
 * the update channel on a preview build [onFollow] (#638).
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

internal fun otherVersionTag(release: AppRelease) = "update-other-${release.tag}"

internal fun updateChannelChoiceTag(channel: ReleaseChannel) = "update-channel-${channel.name.lowercase()}"

/** Where focus goes in Updates, and whether the update channel panel is open. */
internal class UpdatesUi {
    val check = FocusRequester()
    val action = FocusRequester()
    val channel = FocusRequester()
    var choosingChannel by mutableStateOf(false)

    // Set as the channel panel closes, so focus goes back to its row.
    var backToChannel by mutableStateOf(false)

    /** Where Right from the category goes: the new version's button when there is one, else Check now. */
    fun entry(updates: AppUpdates): FocusRequester = if (updates.state?.available != null) action else check
}

private val CardRadius = 14.dp
private val ProgressHeight = 6.dp

/** The installed build with Check now, and under it the newer build, if there is one, with what can be done next. */
@Composable
internal fun UpdatesPane(
    updates: AppUpdates,
    ui: UpdatesUi,
    category: FocusRequester,
) {
    val state = updates.state ?: return
    val colors = NeoTheme.colors
    val toCategory = Modifier.focusProperties { left = category }
    val channel = state.channel.name.lowercase()
    LaunchedEffect(ui.backToChannel) {
        if (ui.backToChannel) ui.channel.requestFocus()
        ui.backToChannel = false
    }
    // Other versions can reach past the bottom of the screen, so the pane scrolls with focus and leaves room under the last card.
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.settings_updates_intro), style = Body, color = colors.textMuted)
        UpdateCard(colors.surface) {
            val last = state.lastChecked
            val caption =
                when {
                    state.checking -> stringResource(R.string.updates_checking)
                    state.checkFailed -> stringResource(R.string.updates_check_failed)
                    state.available == null && last != null -> stringResource(R.string.updates_checked_up_to_date, ago(last))
                    last != null -> stringResource(R.string.updates_checked, ago(last))
                    else -> null
                }
            CardHead(
                R.string.updates_installed,
                appVersion(state.version.toString(), channel),
                caption,
                if (state.checkFailed) colors.warning else colors.textMuted,
            ) {
                val text = stringResource(R.string.updates_check_now)
                RowPill(text, NeoIcons.Reset, text, updates.onCheck, toCategory.focusRequester(ui.check).testTag(UPDATE_CHECK_TAG))
            }
        }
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
        // An install shows its steps on its own build's card.
        val stepFor = { release: AppRelease ->
            val target = state.target
            if ((target == null && release == state.available) || target?.tag == release.tag) state.step else UpdateStep.Idle
        }
        state.available?.let { release ->
            UpdateCard(colors.surfaceRaised) {
                ReleaseCard(
                    release,
                    stepFor(release),
                    updates,
                    toCategory.focusRequester(ui.action).testTag(UPDATE_ACTION_TAG),
                    R.string.updates_new_version,
                )
            }
        }
        if (state.others.isEmpty()) return@Column
        Text(
            stringResource(R.string.updates_other_versions).uppercase(),
            style = Overline,
            color = colors.textFaint,
            modifier = Modifier.padding(top = 4.dp),
        )
        state.others.forEach { release ->
            UpdateCard(colors.surface) {
                ReleaseCard(release, stepFor(release), updates, toCategory.testTag(otherVersionTag(release)), overline = null)
            }
        }
    }
}

/**
 * The update channel's choices in a panel on the right, with focus on [followed]. Picking one calls [onChoose]; Back
 * calls [onClose].
 */
@Composable
internal fun BoxScope.UpdateChannelPanel(
    followed: ReleaseChannel,
    onChoose: (ReleaseChannel) -> Unit,
    onClose: () -> Unit,
    active: Boolean,
    modifier: Modifier,
) {
    val colors = NeoTheme.colors
    val choices = remember { CHANNELS.associateWith { FocusRequester() } }
    LaunchedEffect(Unit) { choices[followed]?.requestFocus() }
    val title = stringResource(R.string.updates_channel)
    SidePanel(title, ChannelPanelWidth, active, onClose, modifier) {
        Text(title, style = PaneTitle, color = colors.paper)
        Text(
            stringResource(R.string.updates_channel_panel_help),
            style = NeoTheme.typography.caption.copy(lineHeight = 19.sp),
            color = colors.textMuted,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        CHANNELS.forEach { channel ->
            Choice(
                stringResource(channelName(channel)),
                stringResource(
                    if (channel ==
                        ReleaseChannel.ALPHA
                    ) {
                        R.string.updates_channel_alpha_detail
                    } else {
                        R.string.updates_channel_beta_detail
                    },
                ),
                selected = channel == followed,
                onClick = { onChoose(channel) },
                modifier = Modifier.testTag(updateChannelChoiceTag(channel)).focusRequester(choices.getValue(channel)),
            )
        }
    }
}

private val CHANNELS = listOf(ReleaseChannel.ALPHA, ReleaseChannel.BETA)
private val ChannelPanelWidth = 360.dp

private fun channelName(channel: ReleaseChannel) =
    if (channel == ReleaseChannel.ALPHA) R.string.updates_channel_alpha else R.string.updates_channel_beta

/**
 * A build that can be installed, and where its install is. The offered one has an [overline] and its notes; one of the
 * other versions has neither, and stable says it's a separate app.
 */
@Composable
private fun ReleaseCard(
    release: AppRelease,
    step: UpdateStep,
    updates: AppUpdates,
    modifier: Modifier,
    overline: Int?,
) {
    val separateApp = updates.state?.channel?.isPreview == true && !release.channel.isPreview
    // Stable's version alone reads like another preview here, so it's named.
    val name =
        if (separateApp) {
            stringResource(R.string.updates_stable_name, release.version.toString())
        } else {
            appVersion(release.version.toString(), release.channel.name.lowercase())
        }
    val colors = NeoTheme.colors
    val context = LocalContext.current
    val size = { bytes: Long -> Formatter.formatShortFileSize(context, bytes) }
    val install = Action(stringResource(R.string.updates_install), NeoIcons.Download) { updates.onInstall(release) }
    val tryAgain = Action(stringResource(R.string.updates_try_again), NeoIcons.Reset) { updates.onInstall(release) }
    val (title, caption, button) =
        when (step) {
            UpdateStep.Idle -> {
                val released =
                    if (separateApp) {
                        stringResource(R.string.updates_separate_app)
                    } else {
                        stringResource(R.string.updates_released, date(release.publishedAt), size(release.apkSize))
                    }
                Triple(if (overline != null) stringResource(R.string.updates_available, name) else name, released, install)
            }

            is UpdateStep.Downloading -> {
                Triple(
                    stringResource(R.string.updates_downloading, name),
                    stringResource(R.string.updates_downloaded, size(step.done), size(step.total)),
                    Action(stringResource(R.string.updates_cancel), NeoIcons.Stop, updates.onCancel),
                )
            }

            is UpdateStep.NeedsPermission -> {
                if (step.screenOpened == false) {
                    Triple(stringResource(R.string.updates_allow_title), stringResource(R.string.updates_allow_steps), install)
                } else {
                    Triple(
                        stringResource(R.string.updates_allow_title),
                        stringResource(R.string.updates_allow_body),
                        Action(stringResource(R.string.updates_allow_open), NeoIcons.Arrow, updates.onOpenPermission),
                    )
                }
            }

            UpdateStep.Installing -> {
                Triple(stringResource(R.string.updates_installing, name), stringResource(R.string.updates_installing_body), install)
            }

            UpdateStep.Mismatch -> {
                Triple(stringResource(R.string.updates_not_installed, name), stringResource(R.string.updates_mismatch), tryAgain)
            }

            UpdateStep.Failed -> {
                Triple(stringResource(R.string.updates_not_installed, name), stringResource(R.string.updates_failed), tryAgain)
            }
        }
    val warn = step == UpdateStep.Mismatch || step == UpdateStep.Failed
    CardHead(overline, title, caption, if (warn) colors.warning else colors.textMuted) {
        RowPill(button.text, button.icon, button.text, button.onClick, modifier)
    }
    if (step is UpdateStep.Downloading) {
        val part = if (step.total > 0) (step.done.toFloat() / step.total).coerceIn(0f, 1f) else 0f
        Box(Modifier.fillMaxWidth().height(ProgressHeight).background(colors.line, RoundedCornerShape(ProgressHeight / 2))) {
            Box(Modifier.fillMaxWidth(part).height(ProgressHeight).background(colors.pink, RoundedCornerShape(ProgressHeight / 2)))
        }
    }
    val notes = plainNotes(release.notes)
    if (overline != null && step == UpdateStep.Idle && notes.isNotEmpty()) {
        Text(notes, style = Body, color = colors.textMuted, maxLines = NOTES_LINES)
    }
}

private const val NOTES_LINES = 6

private class Action(
    val text: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
)

@Composable
internal fun UpdateCard(
    color: Color,
    content: @Composable () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(color, RoundedCornerShape(CardRadius))
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) { content() }
}

/** An overline, a title and a caption on the left, with [button] on the right. */
@Composable
internal fun CardHead(
    overline: Int?,
    title: String,
    caption: String?,
    captionColor: Color,
    button: @Composable () -> Unit,
) {
    val colors = NeoTheme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            overline?.let { Text(stringResource(it).uppercase(), style = Overline, color = colors.textFaint) }
            Text(title, style = Body.copy(fontWeight = FontWeight.SemiBold), color = colors.paper)
            caption?.let { Text(it, style = Small, color = captionColor) }
        }
        button()
    }
}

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
private fun date(iso: String): String =
    try {
        val parsed = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).parse(iso)
        parsed?.let { DateFormat.getDateInstance(DateFormat.MEDIUM).format(it) } ?: iso
    } catch (e: ParseException) {
        iso.substringBefore('T')
    }

private const val MILLIS = 1000L
