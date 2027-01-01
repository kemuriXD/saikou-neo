package ani.saikou.neo.tv.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import ani.saikou.neo.shared.report.NotSentReason
import ani.saikou.neo.shared.report.PastReportRow
import ani.saikou.neo.shared.report.PastReportsState
import ani.saikou.neo.shared.report.PhoneHandOff
import ani.saikou.neo.shared.report.ReportBugState
import ani.saikou.neo.shared.report.ReportCategory
import ani.saikou.neo.shared.report.ReportStep
import ani.saikou.neo.shared.settings.appVersion
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoDialog
import ani.saikou.neo.tv.ui.NeoDialogButtons
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.NeoOptionRow
import ani.saikou.neo.tv.ui.PanelDivider
import ani.saikou.neo.tv.ui.PanelHeading
import ani.saikou.neo.tv.ui.TightPanelGap
import ani.saikou.neo.tv.ui.onPhoneText
import ani.saikou.neo.tv.ui.shown
import kotlinx.coroutines.launch

/**
 * Report a bug (#99), in Settings > About: its [state], or null in builds that can't send reports, which hide it. Picking
 * a category calls [onPick], Send report and Try again [onSend], and Done [onDone]. [past] is the reports you've sent
 * (#558), which the categories lead to when there is one, and [pastActions] what it does. Once sent, Add details on my phone calls [onAddOnPhone]
 * and Pair a phone [onPairPhone] (#560).
 */
class ReportBug(
    val state: ReportBugState? = null,
    val onPick: (ReportCategory) -> Unit = {},
    val onSend: () -> Unit = {},
    val onDone: () -> Unit = {},
    val past: PastReportsState? = null,
    val pastActions: PastActions = PastActions(),
    val onAddOnPhone: () -> Unit = {},
    val onPairPhone: () -> Unit = {},
)

internal fun reportChoiceTag(category: ReportCategory) = "report-${category.id}"

internal const val REPORT_SEND_TAG = "report-send"
internal const val REPORT_RESULT_TAG = "report-result"
internal const val REPORT_SCREENSHOT_TAG = "report-screenshot"

internal const val REPORT_DIALOG_TAG = "report-dialog"

/** How far reporting from Settings has got, until it's sent. */
internal enum class ReportStage {
    /** What went wrong? */
    Pick,

    /** What's sent, before it is. */
    Check,
}

/** Where focus goes in Report a bug, and what's open over Settings for it. */
internal class ReportUi {
    val choices = ReportCategory.entries.associateWith { FocusRequester() }
    val send = FocusRequester()

    /** What reporting from Settings shows, or null while it's closed. */
    var stage by mutableStateOf<ReportStage?>(null)

    // Set by a pick, so Send report takes focus once it can.
    var toSend = false

    val clearAll = FocusRequester()
    private val pastRows = mutableMapOf<String, FocusRequester>()

    /** The past report with [code]. */
    fun pastRow(code: String): FocusRequester = pastRows.getOrPut(code) { FocusRequester() }

    /** The past report whose panel is open. */
    var pastOpen by mutableStateOf<PastReportRow?>(null)

    // Set by leaving the reports you've sent, so the row that led to them takes focus again.
    var afterPast = false

    // Where focus goes once the reports you've sent have changed.
    var pastFocus by mutableStateOf<PastFocus?>(null)
}

private val ChoiceWidth = 420.dp
private val CardWidth = 400.dp
private val ShotWidth = 368.dp
private val ShotHeight = 150.dp
private val CheckWidth = 620.dp
private val ResultWidth = 560.dp

/**
 * Reporting a bug from Settings: what went wrong in a panel, then what's sent in a dialog, then whether it was. Back in
 * the dialog goes back to the panel, and everything else goes back to its row in [ui].
 */
@Composable
internal fun BoxScope.ReportPanels(
    report: ReportBug,
    reportUi: ReportUi,
    ui: AboutUi,
) {
    val state = report.state ?: return
    val close = {
        reportUi.stage = null
        ui.back = ui.report
    }
    val openPast =
        {
            reportUi.stage = null
            reportUi.pastFocus = PastFocus.Row(0)
            report.pastActions.onOpen()
        }.takeIf { report.past != null }
    val finished = state.step is ReportStep.Sent || state.step is ReportStep.NotSent
    SlidingPanel(Unit.takeIf { reportUi.stage == ReportStage.Pick && !finished }) { _, active, motion ->
        PickPanel(
            state.picked,
            active,
            onPick = {
                report.onPick(it)
                reportUi.stage = ReportStage.Check
            },
            onPast = openPast,
            onClose = close,
            modifier = motion,
        )
    }
    SlidingPanel(Unit.takeIf { reportUi.stage == ReportStage.Check && !finished }) { _, active, _ ->
        CheckDialog(state, active, report.onSend, onBack = { reportUi.stage = ReportStage.Pick }, onCancel = close)
    }
    SlidingPanel(state.step.takeIf { finished }) { step, active, _ ->
        ResultDialog(
            step,
            report,
            active,
            onPast =
                openPast?.let { open ->
                    {
                        report.onDone()
                        open()
                    }
                },
            onDone = {
                report.onDone()
                close()
            },
        )
    }
}

/** What went wrong? The categories, with focus on the [picked] one, then the reports you've sent. */
@Composable
private fun BoxScope.PickPanel(
    picked: ReportCategory?,
    active: Boolean,
    onPick: (ReportCategory) -> Unit,
    onPast: (() -> Unit)?,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocus() }
    val title = stringResource(R.string.report_pick_title)
    SidePanel(title, active, onClose, modifier) {
        PanelHeading(title, stringResource(R.string.report_intro))
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(TightPanelGap),
        ) {
            ReportCategory.entries.forEach { category ->
                val text = category.text()
                NeoOptionRow(
                    stringResource(text.first),
                    onClick = { onPick(category) },
                    modifier =
                        (if (category == (picked ?: ReportCategory.entries.first())) Modifier.focusRequester(first) else Modifier)
                            .testTag(reportChoiceTag(category)),
                    help = stringResource(text.second),
                    icon = category.icon(),
                )
            }
            onPast?.let {
                PanelDivider()
                NeoOptionRow(stringResource(R.string.report_past), it, Modifier.testTag(REPORT_PAST_TAG), icon = NeoIcons.Waiting)
            }
        }
    }
}

private fun ReportCategory.icon(): ImageVector =
    when (this) {
        ReportCategory.PLAYBACK -> NeoIcons.Play
        ReportCategory.MATCHING -> NeoIcons.Search
        ReportCategory.SYNC -> NeoIcons.Library
        ReportCategory.SOURCE -> NeoIcons.Puzzle
        ReportCategory.DISPLAY -> NeoIcons.Picture
        ReportCategory.OTHER -> NeoIcons.More
    }

/** Ready to send: what the report says and everything that goes with it. Back goes back to what went wrong. */
@Composable
private fun BoxScope.CheckDialog(
    state: ReportBugState,
    active: Boolean,
    onSend: () -> Unit,
    onBack: () -> Unit,
    onCancel: () -> Unit,
) {
    val send = remember { FocusRequester() }
    LaunchedEffect(Unit) { send.requestFocus() }
    BackHandler(enabled = active, onBack = onBack)
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    NeoDialog(
        stringResource(R.string.report_check_title),
        Modifier
            .testTag(REPORT_DIALOG_TAG)
            .focusProperties { onExit = { if (active) cancelFocusChange() } }
            .focusGroup(),
        body = stringResource(R.string.report_nothing_leaves),
        icon = NeoIcons.Report,
        width = CheckWidth,
    ) {
        Column(
            Modifier
                .padding(vertical = 6.dp)
                .fillMaxWidth()
                .background(colors.row, RoundedCornerShape(NeoTheme.dimensions.radiusLg))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            state.picked?.let { Text(stringResource(it.text().first), style = typography.rowTitle, color = colors.textPrimary) }
            includedLines(state).forEach { Text(it, style = typography.body, color = colors.textSecondary) }
        }
        NeoDialogButtons(Modifier.padding(top = NeoTheme.dimensions.space2)) {
            val sending = state.step == ReportStep.Sending
            NeoButton(
                stringResource(if (sending) R.string.report_sending else R.string.report_send),
                onClick = { if (!sending) onSend() },
                icon = NeoIcons.Send,
                modifier = Modifier.focusRequester(send).testTag(REPORT_SEND_TAG),
            )
            NeoButton(stringResource(R.string.report_cancel), onClick = onCancel)
        }
    }
}

/**
 * Report this, from an error: the categories on the left and what's included, [screenshot] with it, on the right, with
 * Send report under it. Picking one moves focus to Send report, which can't be chosen until something is picked.
 */
@Composable
private fun ErrorReport(
    report: ReportBug,
    ui: ReportUi,
    screenshot: ImageBitmap?,
) {
    val state = report.state ?: return
    val colors = NeoTheme.colors
    // Send report can only take focus once the pick has made it focusable.
    LaunchedEffect(state.picked) {
        if (ui.toSend && state.picked != null) {
            ui.toSend = false
            val _ = runCatching { ui.send.requestFocus() }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(Modifier.width(ChoiceWidth).focusGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.report_from_error_intro), style = Body, color = colors.textSecondary)
            ReportCategory.entries.forEach { choice ->
                val text = choice.text()
                Choice(
                    stringResource(text.first),
                    stringResource(text.second),
                    selected = choice == state.picked,
                    onClick = {
                        ui.toSend = choice != state.picked
                        report.onPick(choice)
                        if (choice == state.picked) {
                            val _ = runCatching { ui.send.requestFocus() }
                        }
                    },
                    modifier = Modifier.testTag(reportChoiceTag(choice)).focusRequester(ui.choices.getValue(choice)),
                )
            }
        }
        Column(Modifier.width(CardWidth), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(
                Modifier
                    .width(CardWidth)
                    .background(colors.row, RoundedCornerShape(NeoTheme.dimensions.radiusLg))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.report_included), style = Overline, color = colors.textSecondary)
                Screenshot(screenshot)
                includedLines(state).forEach { Text(it, style = Small, color = colors.textPrimary) }
            }
            Text(stringResource(R.string.report_nothing_leaves), style = Small, color = colors.textSecondary)
            val sending = state.step == ReportStep.Sending
            NeoButton(
                stringResource(if (sending) R.string.report_sending else R.string.report_send),
                onClick = { if (state.picked != null) report.onSend() },
                icon = NeoIcons.Send,
                modifier =
                    Modifier
                        .testTag(REPORT_SEND_TAG)
                        .focusRequester(ui.send)
                        // Dimmed until something is picked.
                        .alpha(if (state.picked == null) DIMMED else 1f)
                        .focusProperties { canFocus = state.picked != null },
            )
        }
    }
}

/** What goes with a report: the app and device, the AniList name, and the rest. */
@Composable
private fun includedLines(state: ReportBugState): List<String> {
    val device = state.preview?.device.orEmpty()
    val lines = mutableListOf<String>()
    if (device.isNotEmpty()) {
        lines +=
            stringResource(
                R.string.report_app_device,
                appVersion(device["version"].orEmpty(), device["channel"].orEmpty()),
                listOfNotNull(device["manufacturer"], device["model"]).joinToString(" "),
            )
    }
    state.preview?.let { preview ->
        lines += preview.account?.let { stringResource(R.string.report_anilist, it.name) } ?: stringResource(R.string.report_no_anilist)
    }
    lines += stringResource(R.string.report_rest)
    return lines
}

/** The error screen from Report this, tagged as such, or that there's none. */
@Composable
private fun Screenshot(screenshot: ImageBitmap?) {
    val colors = NeoTheme.colors
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier
            .size(ShotWidth, ShotHeight)
            .clip(shape)
            .background(colors.bgBase, shape)
            .testTag(REPORT_SCREENSHOT_TAG),
        contentAlignment = Alignment.Center,
    ) {
        if (screenshot == null) {
            Text(stringResource(R.string.report_no_screenshot), style = Small, color = colors.textSecondary)
        } else {
            Image(
                screenshot,
                contentDescription = stringResource(R.string.report_screenshot_label),
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            Text(
                stringResource(R.string.report_screenshot_error),
                style = Small,
                color = colors.textPrimary,
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .background(colors.bgBase.copy(alpha = TAG_FILL), RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

/**
 * Report a bug on its own over an error screen (#559): the error's category is picked and Send report has focus, so
 * reporting takes Report this, then Send report. Focus can't leave it for the screen under it. Back, or Done once sent,
 * calls [onClose] to go back to the error.
 */
@Composable
internal fun ReportFromError(
    report: ReportBug,
    screenshot: ImageBitmap?,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val ui = remember { ReportUi().apply { toSend = true } }
    val title = stringResource(R.string.settings_report)
    val scope = rememberCoroutineScope()
    val finished = report.state?.step?.takeIf { it is ReportStep.Sent || it is ReportStep.NotSent }
    Box(
        Modifier
            .fillMaxSize()
            .background(NeoTheme.colors.bgBase)
            .semantics { paneTitle = title }
            // Without focus, as when the error screen under it takes focus as it loads, it takes focus back. Later, not
            // inside the focus change. Once sent, the dialog does the same for itself.
            .onFocusChanged {
                if (!it.hasFocus && finished == null) {
                    scope.launch { val _ = runCatching { ui.send.requestFocus() } }
                }
            }
            // On the group, not its buttons: there, a cancelled exit would also swallow Back where it comes as a key, as
            // on Fire OS 7.
            .focusProperties { onExit = { cancelFocusChange() } }
            .focusGroup(),
    ) {
        Column(Modifier.padding(start = 58.dp, top = 27.dp), verticalArrangement = Arrangement.spacedBy(21.dp)) {
            Text(title, style = NeoTheme.typography.headline, color = NeoTheme.colors.textPrimary)
            ErrorReport(report, ui, screenshot)
        }
        SlidingPanel(finished) { step, active, _ -> ResultDialog(step, report, active, onPast = null, onDone = onClose) }
    }
}

/**
 * Sent, with the code, a way to finish it on a phone (#560) and Done, or not sent, with why and Try again or Done. Its
 * first button takes focus, and Back does what Done does. [onPast] opens the reports you've sent.
 */
@Composable
private fun BoxScope.ResultDialog(
    step: ReportStep,
    report: ReportBug,
    active: Boolean,
    onPast: (() -> Unit)?,
    onDone: () -> Unit,
) {
    val colors = NeoTheme.colors
    val sent = step as? ReportStep.Sent
    val phone = sent?.phone
    val onPhone = phone as? PhoneHandOff.OnPhone
    val notSent = (step as? ReportStep.NotSent)?.reason
    val first = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    // Again when the phone offer changes, as its first button may be gone.
    LaunchedEffect(step::class, phone?.shown()) { val _ = runCatching { first.requestFocus() } }
    BackHandler(enabled = active, onBack = onDone)
    val title =
        when {
            onPhone != null -> R.string.report_on_phone_title
            sent != null -> R.string.report_sent_title
            else -> R.string.report_not_sent_title
        }
    NeoDialog(
        stringResource(title),
        Modifier
            .testTag(REPORT_RESULT_TAG)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .onFocusChanged { if (!it.hasFocus && active) scope.launch { val _ = runCatching { first.requestFocus() } } }
            .focusProperties { onExit = { if (active) cancelFocusChange() } }
            .focusGroup(),
        icon = if (sent != null) NeoIcons.Passed else NeoIcons.Warning,
        iconTint = if (sent != null) colors.good else colors.warning,
        width = ResultWidth,
    ) {
        val typography = NeoTheme.typography
        sent?.let { Code(it.code) }
        val body =
            when {
                onPhone != null -> onPhoneText(onPhone)
                notSent == null -> stringResource(R.string.report_sent_body)
                else -> stringResource(notSent.text())
            }
        Text(body, style = typography.bodyLarge, color = colors.textSecondary)
        val more =
            when (phone) {
                null -> null
                PhoneHandOff.NoPhone -> R.string.report_pair_offer
                is PhoneHandOff.OnPhone -> R.string.report_on_phone_more
                else -> R.string.report_phone_offer
            }
        more?.let { Text(stringResource(it), style = typography.bodyLarge, color = colors.textSecondary) }
        NeoDialogButtons(Modifier.padding(top = NeoTheme.dimensions.space3)) {
            val firstButton = Modifier.focusRequester(first)
            val again = notSent == NotSentReason.OFFLINE
            when {
                again -> {
                    NeoButton(stringResource(R.string.report_try_again), onClick = report.onSend, modifier = firstButton)
                }

                phone == PhoneHandOff.NoPhone -> {
                    NeoButton(
                        stringResource(R.string.report_pair_phone),
                        onClick = report.onPairPhone,
                        modifier = firstButton,
                        icon = NeoIcons.Qr,
                    )
                }

                phone == PhoneHandOff.Ready || phone == PhoneHandOff.Handing -> {
                    NeoButton(stringResource(R.string.report_add_on_phone), onClick = report.onAddOnPhone, modifier = firstButton)
                }

                else -> {
                    NeoButton(stringResource(R.string.report_done), onClick = onDone, modifier = firstButton)
                }
            }
            if (again || (phone != null && onPhone == null)) NeoButton(stringResource(R.string.report_done), onClick = onDone)
            onPast?.takeIf { sent != null }?.let {
                NeoButton(stringResource(R.string.report_see_past), onClick = it, modifier = Modifier.testTag(REPORT_PAST_TAG))
            }
        }
    }
}

private fun NotSentReason.text(): Int =
    when (this) {
        NotSentReason.OFFLINE -> R.string.report_not_sent_offline
        NotSentReason.DAILY_LIMIT -> R.string.report_not_sent_daily
        NotSentReason.ONE_A_MINUTE -> R.string.report_not_sent_minute
    }

/** The report code in boxes, as Sign in shows its code, read out as one. */
@Composable
private fun Code(code: String) {
    val spoken = stringResource(R.string.report_code_label, code.toList().joinToString(" "))
    Row(
        Modifier.clearAndSetSemantics { contentDescription = spoken },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        code.forEach { character ->
            if (character == '-') {
                Text("-", style = NeoTheme.typography.code, color = NeoTheme.colors.textSecondary)
            } else {
                CodeCharacter(character)
            }
        }
    }
}

@Composable
private fun CodeCharacter(character: Char) {
    val colors = NeoTheme.colors
    Box(
        Modifier.size(44.dp, 56.dp).background(colors.glassMid, RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center,
    ) { Text(character.toString(), style = NeoTheme.typography.code, color = colors.textPrimary) }
}

private fun ReportCategory.text(): Pair<Int, Int> =
    when (this) {
        ReportCategory.PLAYBACK -> R.string.report_playback to R.string.report_playback_help
        ReportCategory.MATCHING -> R.string.report_matching to R.string.report_matching_help
        ReportCategory.SYNC -> R.string.report_sync to R.string.report_sync_help
        ReportCategory.SOURCE -> R.string.report_source to R.string.report_source_help
        ReportCategory.DISPLAY -> R.string.report_display to R.string.report_display_help
        ReportCategory.OTHER -> R.string.report_other to R.string.report_other_help
    }

private const val DIMMED = 0.5f
private const val TAG_FILL = 0.7f
