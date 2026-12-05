package ani.saikou.neo.tv.settings

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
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
import androidx.tv.material3.Text
import ani.saikou.neo.shared.settings.appVersion
import ani.saikou.neo.shared.update.AppRelease
import ani.saikou.neo.shared.update.AppUpdateState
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
 * Install and Try again [onInstall], Cancel [onCancel], and Open settings [onOpenPermission].
 */
class AppUpdates(
    val state: AppUpdateState? = null,
    val onCheck: () -> Unit = {},
    val onInstall: () -> Unit = {},
    val onCancel: () -> Unit = {},
    val onOpenPermission: () -> Unit = {},
)

internal const val UPDATE_CHECK_TAG = "update-check"
internal const val UPDATE_ACTION_TAG = "update-action"

/** Where focus goes in Updates. */
internal class UpdatesUi {
    val check = FocusRequester()
    val action = FocusRequester()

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
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
        val release = state.available ?: return@Column
        val name = appVersion(release.version.toString(), release.channel.name.lowercase())
        UpdateCard(colors.surfaceRaised) {
            NewVersion(release, name, state.step, updates, toCategory.focusRequester(ui.action).testTag(UPDATE_ACTION_TAG))
        }
    }
}

@Composable
private fun NewVersion(
    release: AppRelease,
    name: String,
    step: UpdateStep,
    updates: AppUpdates,
    modifier: Modifier,
) {
    val colors = NeoTheme.colors
    val context = LocalContext.current
    val size = { bytes: Long -> Formatter.formatShortFileSize(context, bytes) }
    val install = Action(stringResource(R.string.updates_install), NeoIcons.Download, updates.onInstall)
    val tryAgain = Action(stringResource(R.string.updates_try_again), NeoIcons.Reset, updates.onInstall)
    val (title, caption, button) =
        when (step) {
            UpdateStep.Idle -> {
                val released = stringResource(R.string.updates_released, date(release.publishedAt), size(release.apkSize))
                Triple(stringResource(R.string.updates_available, name), released, install)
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
    CardHead(R.string.updates_new_version, title, caption, if (warn) colors.warning else colors.textMuted) {
        RowPill(button.text, button.icon, button.text, button.onClick, modifier)
    }
    if (step is UpdateStep.Downloading) {
        val part = if (step.total > 0) (step.done.toFloat() / step.total).coerceIn(0f, 1f) else 0f
        Box(Modifier.fillMaxWidth().height(ProgressHeight).background(colors.line, RoundedCornerShape(ProgressHeight / 2))) {
            Box(Modifier.fillMaxWidth(part).height(ProgressHeight).background(colors.pink, RoundedCornerShape(ProgressHeight / 2)))
        }
    }
    val notes = plainNotes(release.notes)
    if (step == UpdateStep.Idle && notes.isNotEmpty()) {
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
private fun UpdateCard(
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
private fun CardHead(
    overline: Int,
    title: String,
    caption: String?,
    captionColor: Color,
    button: @Composable () -> Unit,
) {
    val colors = NeoTheme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(overline).uppercase(), style = Overline, color = colors.textFaint)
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
