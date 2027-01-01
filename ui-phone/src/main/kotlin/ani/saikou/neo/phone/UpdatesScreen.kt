package ani.saikou.neo.phone

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ani.saikou.neo.phone.theme.PhoneColors
import ani.saikou.neo.shared.settings.appVersion
import ani.saikou.neo.shared.update.AppRelease
import ani.saikou.neo.shared.update.AppUpdateState
import ani.saikou.neo.shared.update.ReleaseChannel
import ani.saikou.neo.shared.update.UpdateStep
import ani.saikou.neo.shared.update.plainNotes
import java.text.DateFormat
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * What Updates does (#642), from the app's update model: Check now [onCheck], Install and Try again [onInstall] with
 * the build, Cancel [onCancel], Open settings [onOpenPermission], and picking the update channel [onFollow].
 */
internal class PhoneUpdates(
    val onCheck: () -> Unit = {},
    val onInstall: (AppRelease) -> Unit = {},
    val onCancel: () -> Unit = {},
    val onOpenPermission: () -> Unit = {},
    val onFollow: (ReleaseChannel) -> Unit = {},
)

internal const val UPDATE_INSTALL_TAG = "update-install"
internal const val UPDATE_PROGRESS_TAG = "update-progress"

internal fun otherUpdateTag(release: AppRelease) = "update-other-${release.tag}"

/** A build's name as people see it, such as "0.2.1 Alpha". */
internal fun releaseName(release: AppRelease): String = appVersion(release.version.toString(), release.channel.name.lowercase())

/**
 * 8.3 to 8.8 Updates: the installed build with Check now, the update channel on a preview build, the newer build with
 * its notes and where its install is, and on a preview build the other versions, stable among them.
 */
@Composable
internal fun UpdatesScreen(
    state: AppUpdateState,
    updates: PhoneUpdates,
    onBack: () -> Unit,
) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    if (choosing) {
        ChannelSheet(state.followed, onDismiss = { choosing = false }) {
            choosing = false
            updates.onFollow(it)
        }
    }
    PhonePage(stringResource(R.string.phone_updates_title), onBack) {
        Text(
            stringResource(R.string.phone_updates_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Installed(state, updates.onCheck)
        if (state.channel.isPreview) ChannelRow(state.followed) { choosing = true }
        // An install shows its steps on its own build's card.
        val stepFor = { release: AppRelease ->
            val target = state.target
            if ((target == null && release == state.available) || target?.tag == release.tag) state.step else UpdateStep.Idle
        }
        state.available?.let { release ->
            PhoneCard { ReleaseCard(state, release, stepFor(release), updates, offered = true) }
        }
        if (state.others.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(R.string.phone_updates_other_versions),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.fillMaxWidth().semantics { heading() },
                )
                state.others.forEach { release ->
                    PhoneCard { ReleaseCard(state, release, stepFor(release), updates, offered = false) }
                }
            }
        }
    }
}

@Composable
private fun Installed(
    state: AppUpdateState,
    onCheck: () -> Unit,
) {
    val last = state.lastChecked
    val caption =
        when {
            state.checking -> stringResource(R.string.phone_updates_checking)
            state.checkFailed -> stringResource(R.string.phone_updates_check_failed)
            state.available == null && last != null -> stringResource(R.string.phone_updates_checked_up_to_date, checkedAgo(last))
            last != null -> stringResource(R.string.phone_updates_checked, checkedAgo(last))
            else -> null
        }
    PhoneCard {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            CardText(
                stringResource(R.string.phone_updates_installed),
                appVersion(state.version.toString(), state.channel.name.lowercase()),
                caption,
                if (state.checkFailed) PhoneColors.warning else MaterialTheme.colorScheme.onSurfaceVariant,
                Modifier.weight(1f),
            )
            PhoneButton(onClick = onCheck, look = ButtonLook.Quiet, enabled = !state.checking) {
                ButtonLabel(R.string.phone_updates_check_now, R.drawable.icon_refresh)
            }
        }
    }
}

/** Update channel, with the one followed, as on Account's rows. */
@Composable
private fun ChannelRow(
    followed: ReleaseChannel,
    onClick: () -> Unit,
) {
    PhoneGroup {
        PhoneRow(
            stringResource(R.string.phone_updates_channel),
            Modifier.clickable(onClick = onClick),
            help = stringResource(channelName(followed)),
        ) { RowEnd(R.drawable.icon_chevron_right) }
    }
}

/** 8.6 The update channel's two choices in a sheet, [followed] picked. */
@Composable
private fun ChannelSheet(
    followed: ReleaseChannel,
    onDismiss: () -> Unit,
    onChoose: (ReleaseChannel) -> Unit,
) {
    PhoneSheet(onDismiss) { close ->
        SheetHeading(stringResource(R.string.phone_updates_channel), stringResource(R.string.phone_updates_channel_help))
        PhoneGroup {
            CHANNELS.forEach { channel ->
                val picked = channel == followed
                val detail =
                    if (channel == ReleaseChannel.ALPHA) {
                        R.string.phone_updates_channel_alpha_detail
                    } else {
                        R.string.phone_updates_channel_beta_detail
                    }
                PhoneRow(
                    stringResource(channelName(channel)),
                    Modifier.selectable(selected = picked, role = Role.RadioButton) { close.then { onChoose(channel) } },
                    help = stringResource(detail),
                ) { RowTick(picked) }
            }
        }
    }
}

private val CHANNELS = listOf(ReleaseChannel.ALPHA, ReleaseChannel.BETA)

private fun channelName(channel: ReleaseChannel) =
    if (channel == ReleaseChannel.ALPHA) R.string.phone_updates_channel_alpha else R.string.phone_updates_channel_beta

private class CardAction(
    val text: String,
    @param:DrawableRes val icon: Int?,
    val look: ButtonLook,
    val onClick: () -> Unit,
)

/**
 * A build that can be installed, and where its install is. The [offered] one has the New version overline, its notes
 * and a full-width button; one of the other versions has neither, and stable says it's a separate app.
 */
@Composable
private fun ReleaseCard(
    state: AppUpdateState,
    release: AppRelease,
    step: UpdateStep,
    updates: PhoneUpdates,
    offered: Boolean,
) {
    val separateApp = state.channel.isPreview && !release.channel.isPreview
    // Stable's version alone reads like another preview here, so it's named.
    val name =
        if (separateApp) {
            stringResource(R.string.phone_updates_stable_name, release.version.toString())
        } else {
            releaseName(release)
        }
    val context = LocalContext.current
    val size = { bytes: Long -> Formatter.formatShortFileSize(context, bytes) }
    val main = if (offered) ButtonLook.Primary else ButtonLook.Glass
    val install = CardAction(stringResource(R.string.phone_updates_install), R.drawable.icon_download, main) { updates.onInstall(release) }
    val tryAgain =
        CardAction(stringResource(R.string.phone_updates_try_again), R.drawable.icon_refresh, main) { updates.onInstall(release) }
    val (title, caption, action) =
        when (step) {
            UpdateStep.Idle -> {
                val released =
                    if (separateApp) {
                        stringResource(R.string.phone_updates_separate_app)
                    } else {
                        stringResource(R.string.phone_updates_released, date(release.publishedAt), size(release.apkSize))
                    }
                Triple(if (offered) stringResource(R.string.phone_updates_available, name) else name, released, install)
            }

            is UpdateStep.Downloading -> {
                Triple(
                    stringResource(R.string.phone_updates_downloading, name),
                    stringResource(R.string.phone_updates_downloaded, size(step.done), size(step.total)),
                    CardAction(stringResource(R.string.phone_updates_cancel), null, ButtonLook.Glass, updates.onCancel),
                )
            }

            is UpdateStep.NeedsPermission -> {
                if (step.screenOpened == false) {
                    Triple(stringResource(R.string.phone_updates_allow_title), stringResource(R.string.phone_updates_allow_steps), install)
                } else {
                    Triple(
                        stringResource(R.string.phone_updates_allow_title),
                        stringResource(R.string.phone_updates_allow_body),
                        CardAction(
                            stringResource(R.string.phone_updates_allow_open),
                            R.drawable.icon_settings,
                            main,
                            updates.onOpenPermission,
                        ),
                    )
                }
            }

            UpdateStep.Installing -> {
                Triple(
                    stringResource(R.string.phone_updates_installing, name),
                    stringResource(R.string.phone_updates_installing_body),
                    install,
                )
            }

            UpdateStep.Mismatch -> {
                Triple(
                    stringResource(R.string.phone_updates_not_installed, name),
                    stringResource(R.string.phone_updates_mismatch),
                    tryAgain,
                )
            }

            UpdateStep.Failed -> {
                Triple(stringResource(R.string.phone_updates_not_installed, name), stringResource(R.string.phone_updates_failed), tryAgain)
            }
        }
    val warn = step == UpdateStep.Mismatch || step == UpdateStep.Failed
    val captionColor = if (warn) PhoneColors.warning else MaterialTheme.colorScheme.onSurfaceVariant
    val tag = if (offered) UPDATE_INSTALL_TAG else otherUpdateTag(release)
    // The offered build's button goes under it, full width; another version's sits beside it.
    val wide = offered || step is UpdateStep.Downloading
    if (wide) {
        CardText(stringResource(R.string.phone_updates_new_version).takeIf { offered }, title, caption, captionColor)
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            CardText(null, title, caption, captionColor, Modifier.weight(1f))
            CardButton(action, Modifier.testTag(tag))
        }
    }
    if (step is UpdateStep.Downloading) {
        val part = if (step.total > 0) (step.done.toFloat() / step.total).coerceIn(0f, 1f) else 0f
        LinearProgressIndicator(
            progress = { part },
            modifier = Modifier.fillMaxWidth().testTag(UPDATE_PROGRESS_TAG),
            color = PhoneColors.accentFill,
            trackColor = PhoneColors.lineSoft,
            drawStopIndicator = {},
        )
    }
    val notes = plainNotes(release.notes)
    if (offered && step == UpdateStep.Idle && notes.isNotEmpty()) {
        Text(notes, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (wide) CardButton(action, WIDE.testTag(tag))
}

@Composable
private fun CardButton(
    action: CardAction,
    modifier: Modifier,
) {
    PhoneButton(onClick = action.onClick, modifier = modifier, look = action.look) { ButtonLabel(action.text, action.icon) }
}

/** An optional overline, a title and a caption. */
@Composable
private fun CardText(
    overline: String?,
    title: String,
    caption: String?,
    captionColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        overline?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Text(title, style = MaterialTheme.typography.titleMedium)
        caption?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = captionColor) }
    }
}

/** How long ago [seconds] since 1970 was, such as "2 hours ago". */
@Composable
private fun checkedAgo(seconds: Long): String {
    val now = System.currentTimeMillis()
    if (now - seconds * MILLIS < DateUtils.MINUTE_IN_MILLIS) return stringResource(R.string.phone_updates_just_now)
    return DateUtils
        .getRelativeTimeSpanString(seconds * MILLIS, now, DateUtils.MINUTE_IN_MILLIS)
        .toString()
        .replaceFirstChar { it.lowercase() }
}

/** An ISO 8601 time from GitHub as a date in the phone's language, or its day if it can't be read. */
private fun date(iso: String): String =
    try {
        val parsed = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).parse(iso)
        parsed?.let { DateFormat.getDateInstance(DateFormat.MEDIUM).format(it) } ?: iso
    } catch (e: ParseException) {
        iso.substringBefore('T')
    }

private const val MILLIS = 1000L
