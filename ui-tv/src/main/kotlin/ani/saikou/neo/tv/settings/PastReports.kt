package ani.saikou.neo.tv.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import ani.saikou.neo.shared.report.PastReport
import ani.saikou.neo.shared.report.PastReportRow
import ani.saikou.neo.shared.report.PastReportStatus
import ani.saikou.neo.shared.report.ReportCategory
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.NoticeActions
import ani.saikou.neo.tv.ui.NoticeCard
import ani.saikou.neo.tv.ui.NoticeDrop
import ani.saikou.neo.tv.ui.NoticeKeys
import ani.saikou.neo.tv.ui.NoticeLook
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** What Past reports does: open and close it, delete one report and undo that, and Clear all, which asks first. */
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

/** Where focus goes next in Past reports, once the list has changed. */
internal sealed interface PastFocus {
    /** The report at [index], or the one before it, once [gone] has left the list. */
    data class Row(
        val index: Int,
        val gone: String? = null,
    ) : PastFocus

    /** Clear all, once the question has gone. */
    data object ClearAll : PastFocus

    /** The category, once the list is empty. */
    data object Cleared : PastFocus
}

private val PastRowHeight = 68.dp
private val PastRowRadius = 14.dp
private val PastRowPadding = 18.dp
private val PaneWidth = 596.dp
private val PaneHeight = 428.dp

/**
 * Past reports (#558), in Report a bug's place: the reports sent from this TV, newest first, each with Delete, and Clear
 * all, which asks first. Back goes back to Report a bug. Leaving the category closes it too.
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
    val colors = NeoTheme.colors
    val close = {
        ui.afterPast = true
        actions.onClose()
    }
    BackHandler(enabled = !past.confirmingClear, onBack = close)
    DisposableEffect(Unit) { onDispose { if (!ui.afterPast) actions.onClose() } }
    LaunchedEffect(rows, past.confirmingClear) {
        when (val next = ui.pastFocus) {
            is PastFocus.Row -> {
                if (next.gone != null && rows.any { it.report.code == next.gone }) return@LaunchedEffect
                ui.pastFocus = null
                val row = rows.getOrNull(next.index.coerceAtMost(rows.lastIndex))
                val _ = runCatching { (if (row != null) ui.pastRow(row.report.code) else category).requestFocus() }
            }

            PastFocus.ClearAll -> {
                if (past.confirmingClear) return@LaunchedEffect
                ui.pastFocus = null
                val _ = runCatching { ui.clearAll.requestFocus() }
            }

            PastFocus.Cleared -> {
                if (rows.isNotEmpty()) return@LaunchedEffect
                ui.pastFocus = null
                val _ = runCatching { category.requestFocus() }
            }

            null -> {}
        }
    }
    val toCategory = Modifier.focusProperties { left = category }
    Column(
        Modifier.width(PaneWidth).heightIn(max = PaneHeight).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(if (rows.isEmpty()) R.string.report_past_intro_empty else R.string.report_past_intro),
                style = Intro,
                color = colors.textMuted,
                modifier = Modifier.weight(1f),
            )
            if (rows.isNotEmpty()) {
                NeoButton(
                    stringResource(R.string.report_past_clear_all),
                    onClick = actions.onAskClear,
                    modifier = toCategory.testTag(PAST_CLEAR_TAG).focusRequester(ui.clearAll),
                )
            }
        }
        if (rows.isEmpty()) Empty()
        rows.forEachIndexed { index, row ->
            key(row.report.code) {
                PastRow(
                    row,
                    onDelete = {
                        ui.pastFocus = PastFocus.Row(index, row.report.code)
                        actions.onDelete(row.report.code)
                    },
                    focus = ui.pastRow(row.report.code),
                    category = category,
                )
            }
        }
    }
}

/** No reports yet, on a card. */
@Composable
private fun Empty() {
    val colors = NeoTheme.colors
    Column(
        Modifier.fillMaxWidth().background(colors.surfaceRaised, RoundedCornerShape(PastRowRadius)).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stringResource(R.string.report_past_empty_title), style = Intro, color = colors.paper)
        Text(stringResource(R.string.report_past_empty_body), style = Intro, color = colors.textMuted)
    }
}

/**
 * A past report as a source row without its badge: the code, then whether it's sent or expired, when, what went wrong
 * and where, with Delete at the end. Focus lands on the report itself, which TalkBack reads out, and Right reaches Delete.
 * [focus] reaches that report, and Left from it goes to [category].
 */
@Composable
private fun PastRow(
    row: PastReportRow,
    onDelete: () -> Unit,
    focus: FocusRequester,
    category: FocusRequester,
) {
    val colors = NeoTheme.colors
    val detail = detail(row)
    val spoken = stringResource(R.string.report_code_label, spacedOut(row.report.code))
    var focused by remember { mutableStateOf(false) }
    var inside by remember { mutableStateOf(false) }
    val lift by animateColorAsState(if (inside) colors.surfaceRaised else colors.surface, label = "past-row")
    val shape = RoundedCornerShape(PastRowRadius)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = PastRowHeight)
            .background(lift, shape)
            .onFocusChanged { inside = it.hasFocus },
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier
                .weight(1f)
                .focusProperties { left = category }
                .focusRequester(focus)
                .testTag(pastRowTag(row.report.code))
                .heightIn(min = PastRowHeight)
                .border(2.dp, if (focused) colors.paper else Color.Transparent, shape)
                .onFocusChanged { focused = it.isFocused }
                .focusable()
                .clearAndSetSemantics { contentDescription = "$spoken, $detail" }
                .padding(start = PastRowPadding, top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        ) {
            Text(
                row.report.code,
                style = NeoTheme.typography.code.copy(fontSize = 18.sp, lineHeight = 24.sp),
                color = colors.paper,
                maxLines = 1,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                val sent = row.status == PastReportStatus.SENT
                Icon(
                    if (sent) NeoIcons.Passed else NeoIcons.Waiting,
                    contentDescription = null,
                    tint = if (sent) colors.paper else colors.textMuted,
                    modifier = Modifier.size(14.dp),
                )
                Text(detail, style = Small, color = colors.textMuted, maxLines = 1)
            }
        }
        RowPill(
            stringResource(R.string.report_past_delete),
            NeoIcons.Remove,
            stringResource(R.string.report_past_delete_label, spacedOut(row.report.code)),
            onDelete,
            Modifier.padding(end = PastRowPadding).testTag(pastDeleteTag(row.report.code)),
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

/** Such as "Sent 26 Nov · Won’t play or keeps stopping · Player", or "Expired · Sent 20 Aug · …" once expired. */
@Composable
private fun detail(row: PastReportRow): String {
    val report = row.report
    val sent = stringResource(R.string.report_past_sent, sentDate(report.sentAt))
    val parts =
        listOfNotNull(
            stringResource(R.string.report_past_expired).takeIf { row.status == PastReportStatus.EXPIRED },
            sent,
            stringResource(categoryName(report)),
            screenName(report.screen)?.let { stringResource(it) },
        )
    return parts.joinToString(" · ")
}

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
    )
}
