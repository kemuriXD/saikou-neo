package ani.saikou.neo.tv.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ani.saikou.neo.shared.report.PastReport
import ani.saikou.neo.shared.report.PastReportRow
import ani.saikou.neo.shared.report.PastReportStatus
import ani.saikou.neo.shared.report.ReportCategory
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.ListTile
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoButtonRow
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.NeoListRow
import ani.saikou.neo.tv.ui.NeoMessage
import ani.saikou.neo.tv.ui.NeoOptionRow
import ani.saikou.neo.tv.ui.NeoRowState
import ani.saikou.neo.tv.ui.NoticeActions
import ani.saikou.neo.tv.ui.NoticeCard
import ani.saikou.neo.tv.ui.NoticeDrop
import ani.saikou.neo.tv.ui.NoticeKeys
import ani.saikou.neo.tv.ui.NoticeLook
import ani.saikou.neo.tv.ui.PanelHeading
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** What the reports you've sent do: open and close them, delete one report and undo that, and Clear all, which asks first. */
class PastActions(
    val onOpen: () -> Unit = {},
    val onClose: () -> Unit = {},
    val onDelete: (code: String) -> Unit = {},
    val onUndo: () -> Unit = {},
    val onAskClear: () -> Unit = {},
    val onClear: () -> Unit = {},
    val onKeep: () -> Unit = {},
)

internal const val REPORT_PAST_TAG = "report-past"
internal const val PAST_CLEAR_TAG = "past-clear"
internal const val CLEAR_PAST_DIALOG_TAG = "past-clear-dialog"
internal const val PAST_NOTICE_TAG = "past-notice"

internal fun pastRowTag(code: String) = "past-row-$code"

internal fun pastDeleteTag(code: String) = "past-delete-$code"

/** Where focus goes next in the reports you've sent, once the list has changed. */
internal sealed interface PastFocus {
    /** The report at [index], or the one before it, once [gone] has left the list. */
    data class Row(
        val index: Int,
        val gone: String? = null,
    ) : PastFocus

    /** Clear all, once the question has gone. */
    data object ClearAll : PastFocus

    /** Done, once the list is empty. */
    data object Cleared : PastFocus
}

/**
 * The reports you've sent from this TV (#558), newest first, in About's place, where OK on one offers to delete it, and
 * Clear all under them, which asks first. Back goes back to About. Leaving the category closes it too.
 */
@Composable
internal fun PastReportsPane(
    report: ReportBug,
    ui: ReportUi,
    category: FocusRequester,
) {
    val past = report.past ?: return
    val actions = report.pastActions
    val rows = past.rows ?: return
    val close = {
        ui.afterPast = true
        actions.onClose()
    }
    BackHandler(enabled = !past.confirmingClear && ui.pastOpen == null, onBack = close)
    DisposableEffect(Unit) { onDispose { if (!ui.afterPast) actions.onClose() } }
    val done = remember { FocusRequester() }
    LaunchedEffect(rows, past.confirmingClear, ui.pastFocus) {
        when (val next = ui.pastFocus) {
            is PastFocus.Row -> {
                if (next.gone != null && rows.any { it.report.code == next.gone }) return@LaunchedEffect
                ui.pastFocus = null
                val row = rows.getOrNull(next.index.coerceAtMost(rows.lastIndex))
                val _ = runCatching { (if (row != null) ui.pastRow(row.report.code) else done).requestFocus() }
            }

            PastFocus.ClearAll -> {
                if (past.confirmingClear) return@LaunchedEffect
                ui.pastFocus = null
                val _ = runCatching { ui.clearAll.requestFocus() }
            }

            PastFocus.Cleared -> {
                if (rows.isNotEmpty()) return@LaunchedEffect
                ui.pastFocus = null
                val _ = runCatching { done.requestFocus() }
            }

            null -> {}
        }
    }
    val toCategory = Modifier.focusProperties { left = category }
    if (rows.isEmpty()) {
        NeoMessage(
            NeoIcons.Report,
            stringResource(R.string.report_past_empty_title),
            stringResource(R.string.report_past_empty_body),
            Modifier.padding(top = EmptyTop),
        ) { NeoButton(stringResource(R.string.report_done), onClick = close, modifier = toCategory.focusRequester(done)) }
        return
    }
    SettingsGroups {
        SettingsListGroup(
            stringResource(R.string.report_past),
            buttons = {
                NeoButtonRow(Modifier.padding(top = 11.dp)) {
                    NeoButton(
                        stringResource(R.string.report_past_clear_all),
                        onClick = actions.onAskClear,
                        icon = NeoIcons.Remove,
                        modifier = toCategory.testTag(PAST_CLEAR_TAG).focusRequester(ui.clearAll),
                    )
                }
            },
        ) {
            rows.forEach { row ->
                key(row.report.code) {
                    val name = stringResource(categoryName(row.report))
                    val spoken = stringResource(R.string.report_code_label, spacedOut(row.report.code))
                    val detail = detail(row)
                    NeoListRow(
                        name,
                        "${row.report.code} · $detail",
                        onClick = { ui.pastOpen = row },
                        modifier =
                            toCategory
                                .focusRequester(ui.pastRow(row.report.code))
                                .testTag(pastRowTag(row.report.code))
                                .semantics { contentDescription = "$name, $spoken, $detail" },
                        state = row.state(),
                    ) { focused -> ListTile(NeoIcons.Report, focused) }
                }
            }
        }
    }
}

/** Only Expired is worth saying, as the rest are all sent. */
@Composable
private fun PastReportRow.state(): NeoRowState? =
    if (status == PastReportStatus.EXPIRED) {
        NeoRowState(stringResource(R.string.report_past_expired), NeoTheme.colors.textSecondary)
    } else {
        null
    }

/** One past report, with Delete, which takes it off the list and has Undo. */
@Composable
internal fun BoxScope.PastReportPanel(
    report: ReportBug,
    ui: ReportUi,
) = SlidingPanel(ui.pastOpen.takeIf { report.past?.open == true }) { row, active, motion ->
    val code = row.report.code
    val index =
        report.past
            ?.rows
            .orEmpty()
            .indexOfFirst { it.report.code == code }
            .coerceAtLeast(0)
    val delete = remember { FocusRequester() }
    LaunchedEffect(Unit) { delete.requestFocus() }
    val title = stringResource(R.string.report_code_label, code)
    SidePanel(
        title,
        active,
        onClose = {
            ui.pastOpen = null
            ui.pastFocus = PastFocus.Row(index)
        },
        motion,
    ) {
        PanelHeading(title, detail(row), eyebrow = stringResource(categoryName(row.report)))
        NeoOptionRow(
            stringResource(R.string.report_past_delete),
            onClick = {
                ui.pastOpen = null
                ui.pastFocus = PastFocus.Row(index, gone = code)
                report.pastActions.onDelete(code)
            },
            modifier = Modifier.focusRequester(delete).testTag(pastDeleteTag(code)),
            help = stringResource(R.string.report_past_deleted_detail),
            icon = NeoIcons.Remove,
        )
    }
}

/** A code read out one character at a time. */
private fun spacedOut(code: String) = code.toList().joinToString(" ")

/** "Report SN-4K7Q deleted", with Undo, as other removals have. [keys] takes the remote's keys while Undo shows focused. */
@Composable
internal fun PastReportNotice(
    deleted: PastReport?,
    onUndo: () -> Unit,
    keys: NoticeKeys,
) {
    keys.onUndo = onUndo
    LaunchedEffect(deleted) { keys.focused = deleted != null }
    DisposableEffect(keys) { onDispose { keys.focused = false } }
    NoticeDrop(deleted) {
        NoticeCard(
            NoticeLook.Done(),
            stringResource(R.string.report_past_deleted, it.code),
            stringResource(R.string.report_past_deleted_detail),
            canUndo = true,
            actions = NoticeActions(onUndo),
            undo = null,
            tag = PAST_NOTICE_TAG,
            undoFocused = keys.focused,
        )
    }
}

/** When it was sent and from which screen, such as "Sent 26 Nov · Player". */
@Composable
private fun detail(row: PastReportRow): String =
    listOfNotNull(
        stringResource(R.string.report_past_sent, sentDate(row.report.sentAt)),
        screenName(row.report.screen)?.let { stringResource(it) },
    ).joinToString(" · ")

/** The day it was sent, with the year when that isn't this year. */
private fun sentDate(at: Long): String {
    val year = { millis: Long -> Calendar.getInstance().apply { timeInMillis = millis }.get(Calendar.YEAR) }
    val pattern = if (year(at) == year(System.currentTimeMillis())) "d MMM" else "d MMM yyyy"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(at))
}

// A report sent after the app closed unexpectedly.
private const val CRASH_CATEGORY = "crash"

private fun categoryName(report: PastReport): Int =
    if (report.category == CRASH_CATEGORY) {
        R.string.report_past_crash
    } else {
        // One this build doesn't know, as from a newer one, reads as Something else.
        when (ReportCategory.entries.firstOrNull { it.id == report.category } ?: ReportCategory.OTHER) {
            ReportCategory.PLAYBACK -> R.string.report_playback
            ReportCategory.MATCHING -> R.string.report_matching
            ReportCategory.SYNC -> R.string.report_sync
            ReportCategory.SOURCE -> R.string.report_source
            ReportCategory.DISPLAY -> R.string.report_display
            ReportCategory.OTHER -> R.string.report_other
        }
    }

/** The names crash reports give screens, from the TV's navigation. One it doesn't know is left out. */
private fun screenName(screen: String?): Int? =
    when (screen) {
        "home" -> R.string.section_home
        "search" -> R.string.section_search
        "discover" -> R.string.section_discover
        "schedule" -> R.string.section_schedule
        "settings" -> R.string.section_settings
        "profile", "signed_out_profile" -> R.string.section_profile
        "settings_sources" -> R.string.report_screen_sources
        "see_more" -> R.string.report_screen_see_more
        "genre" -> R.string.report_screen_genre
        "details" -> R.string.report_screen_details
        "recommendations" -> R.string.report_screen_recommendations
        "sign_in" -> R.string.report_screen_sign_in
        "player" -> R.string.report_screen_player
        else -> null
    }

/** Clear past reports? In the middle of the dimmed screen, with Keep them focused first. */
@Composable
internal fun BoxScope.ClearPastDialog(
    active: Boolean,
    onKeep: () -> Unit,
    onClear: () -> Unit,
) {
    ConfirmDialog(
        title = stringResource(R.string.report_past_clear_title),
        body = stringResource(R.string.report_past_clear_body),
        stay = stringResource(R.string.report_past_keep),
        go = stringResource(R.string.report_past_clear_all),
        active = active,
        onStay = onKeep,
        onGo = onClear,
        tag = CLEAR_PAST_DIALOG_TAG,
        icon = NeoIcons.Remove,
        goIcon = NeoIcons.Remove,
        iconTint = NeoTheme.colors.error,
    )
}
