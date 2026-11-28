package ani.saikou.neo.tv.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import ani.saikou.neo.shared.report.NotSentReason
import ani.saikou.neo.shared.report.PastReportsState
import ani.saikou.neo.shared.report.PhoneHandOff
import ani.saikou.neo.shared.report.ReportBugState
import ani.saikou.neo.shared.report.ReportCategory
import ani.saikou.neo.shared.report.ReportStep
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.signin.CodeCharacter
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoButtonRow
import ani.saikou.neo.tv.ui.onPhoneText
import ani.saikou.neo.tv.ui.remembersFocus
import ani.saikou.neo.tv.ui.shown
import kotlinx.coroutines.launch

/**
 * Settings > Report a bug (#99): its [state], or null in builds that can't send reports, which hide it. Picking a
 * category calls [onPick], Send report and Try again [onSend], and Done [onDone]. [past] is Past reports (#558), under
 * Send report when there is one, and [pastActions] what it does. Once sent, Add details on my phone calls [onAddOnPhone]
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
) {
    /** The same, but with [onDone] instead. */
    fun copyWith(onDone: () -> Unit) = ReportBug(state, onPick, onSend, onDone, past, pastActions, onAddOnPhone, onPairPhone)
}

internal fun reportChoiceTag(category: ReportCategory) = "report-${category.id}"

internal const val REPORT_SEND_TAG = "report-send"
internal const val REPORT_RESULT_TAG = "report-result"
internal const val REPORT_SCREENSHOT_TAG = "report-screenshot"

/** Where focus goes in Report a bug. */
internal class ReportUi {
    val choices = ReportCategory.entries.associateWith { FocusRequester() }
    val send = FocusRequester()
    val result = FocusRequester()

    // Set by Done, so the list that comes back takes focus.
    var afterResult = false

    // Set by a pick, so Send report takes focus once it can.
    var toSend = false

    val past = FocusRequester()
    val clearAll = FocusRequester()
    private val pastRows = mutableMapOf<String, FocusRequester>()

    /** The Delete of the past report with [code]. */
    fun pastRow(code: String): FocusRequester = pastRows.getOrPut(code) { FocusRequester() }

    // Set by leaving Past reports, so its button takes focus again.
    var afterPast = false

    // Where focus goes once Past reports has changed.
    var pastFocus: PastFocus? = null

    /**
     * Where Right from the category goes: in Past reports, its first Delete, or nowhere while it's empty; the result's
     * button while one shows; otherwise the first category.
     */
    fun entry(report: ReportBug): FocusRequester {
        val past = report.past
        if (past?.open == true) return past.rows?.firstOrNull()?.let { pastRow(it.report.code) } ?: FocusRequester.Default
        return when (report.state?.step) {
            is ReportStep.Sent, is ReportStep.NotSent -> result
            else -> choices.getValue(ReportCategory.entries.first())
        }
    }
}

/** How big Report a bug is: inside Settings, or on its own from an error (#559), with a bigger screenshot. */
internal enum class ReportLayout(
    val choiceWidth: Dp,
    val cardWidth: Dp,
    val shotWidth: Dp,
    val shotHeight: Dp,
) {
    SETTINGS(312.dp, 260.dp, 228.dp, 128.dp),
    FROM_ERROR(420.dp, 400.dp, 368.dp, 150.dp),
}

private val ResultWidth = 560.dp

/**
 * The categories on the left and what's included on the right, with Send report under it. Picking one moves focus to
 * Send report, which can't be chosen until something is picked. Once sent, or not, the result takes the pane's place.
 * From an error, [layout] is bigger and [screenshot] is the error screen.
 */
@Composable
internal fun ReportPane(
    report: ReportBug,
    ui: ReportUi,
    category: FocusRequester,
    layout: ReportLayout = ReportLayout.SETTINGS,
    screenshot: ImageBitmap? = null,
) {
    val state = report.state ?: return
    if (report.past?.open == true) {
        PastReportsPane(report, ui, category)
        return
    }
    when (val step = state.step) {
        is ReportStep.Sent, is ReportStep.NotSent -> {
            Result(step, report, ui, category)
            return
        }

        else -> {}
    }
    val colors = NeoTheme.colors
    // Back from a result, focus goes to the first category.
    LaunchedEffect(Unit) {
        if (ui.afterResult) {
            ui.afterResult = false
            runCatching { ui.choices.getValue(ReportCategory.entries.first()).requestFocus() }
        }
    }
    // Back from Past reports, focus goes to its button.
    LaunchedEffect(Unit) {
        if (ui.afterPast) {
            ui.afterPast = false
            runCatching { ui.past.requestFocus() }
        }
    }
    // Send report can only take focus once the pick has made it focusable.
    LaunchedEffect(state.picked) {
        if (ui.toSend && state.picked != null) {
            ui.toSend = false
            runCatching { ui.send.requestFocus() }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(Modifier.width(layout.choiceWidth).focusGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val intro = if (layout == ReportLayout.FROM_ERROR) R.string.report_from_error_intro else R.string.report_intro
            Text(stringResource(intro), style = Intro, color = colors.textMuted)
            ReportCategory.entries.forEach { choice ->
                val text = choice.text()
                Choice(
                    stringResource(text.first),
                    stringResource(text.second),
                    selected = choice == state.picked,
                    onClick = {
                        ui.toSend = choice != state.picked
                        report.onPick(choice)
                        if (choice == state.picked) runCatching { ui.send.requestFocus() }
                    },
                    modifier =
                        Modifier
                            .testTag(reportChoiceTag(choice))
                            .focusRequester(ui.choices.getValue(choice))
                            .remembersFocus("report-${choice.id}")
                            .focusProperties { left = category },
                )
            }
        }
        Column(Modifier.width(layout.cardWidth), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Included(state, layout, screenshot)
            Text(stringResource(R.string.report_nothing_leaves), style = Help, color = colors.textMuted)
            val sending = state.step == ReportStep.Sending
            NeoButton(
                stringResource(if (sending) R.string.report_sending else R.string.report_send),
                onClick = { if (state.picked != null) report.onSend() },
                modifier =
                    Modifier
                        .testTag(REPORT_SEND_TAG)
                        .focusRequester(ui.send)
                        // Dimmed until something is picked.
                        .alpha(if (state.picked == null) DIMMED else 1f)
                        .focusProperties { canFocus = state.picked != null },
            )
            if (report.past != null) {
                NeoButton(
                    stringResource(R.string.report_past),
                    onClick = {
                        ui.pastFocus = PastFocus.Row(0)
                        report.pastActions.onOpen()
                    },
                    modifier = Modifier.testTag(REPORT_PAST_TAG).focusRequester(ui.past),
                )
            }
        }
    }
}

/** What goes with the report: the screenshot or that there's none, the app and device, the AniList name, and the rest. */
@Composable
private fun Included(
    state: ReportBugState,
    layout: ReportLayout,
    screenshot: ImageBitmap?,
) {
    val colors = NeoTheme.colors
    Column(
        Modifier.width(layout.cardWidth).background(colors.surfaceRaised, RoundedCornerShape(12.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(stringResource(R.string.report_included).uppercase(), style = Overline, color = colors.textMuted)
        Screenshot(layout, screenshot)
        val device = state.preview?.device.orEmpty()
        val line: @Composable (String) -> Unit = { Text(it, style = Help, color = colors.paper) }
        if (device.isNotEmpty()) {
            // Preview builds already name their channel in the version, as in 0.1.0-alpha.
            val version = device["version"].orEmpty()
            val channel = device["channel"]?.takeUnless { version.contains(it, ignoreCase = true) }
            line(
                stringResource(
                    R.string.report_app_device,
                    listOfNotNull(version, channel).joinToString(" "),
                    listOfNotNull(device["manufacturer"], device["model"]).joinToString(" "),
                ),
            )
        }
        state.preview?.let { preview ->
            line(preview.account?.let { stringResource(R.string.report_anilist, it.name) } ?: stringResource(R.string.report_no_anilist))
        }
        line(stringResource(R.string.report_rest))
    }
}

/**
 * The error screen from Report this, tagged as such. From Settings the TV can't take one of the screen it was on, so it
 * says so.
 */
@Composable
private fun Screenshot(
    layout: ReportLayout,
    screenshot: ImageBitmap?,
) {
    val colors = NeoTheme.colors
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier
            .size(layout.shotWidth, layout.shotHeight)
            .clip(shape)
            .background(colors.ink, shape)
            .testTag(REPORT_SCREENSHOT_TAG),
        contentAlignment = Alignment.Center,
    ) {
        if (screenshot == null) {
            Text(stringResource(R.string.report_no_screenshot), style = Help, color = colors.textMuted)
        } else {
            Image(
                screenshot,
                contentDescription = stringResource(R.string.report_screenshot_label),
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            Text(
                stringResource(R.string.report_screenshot_error),
                style = Help,
                color = colors.paper,
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .background(colors.ink.copy(alpha = TAG_FILL), RoundedCornerShape(6.dp))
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
    val step = report.state?.step
    Box(
        Modifier
            .fillMaxSize()
            .background(NeoTheme.colors.ink)
            .semantics { paneTitle = title }
            // Without focus, as when the error screen under it takes focus as it loads, it takes focus back. Later, not
            // inside the focus change.
            .onFocusChanged {
                if (!it.hasFocus) {
                    scope.launch {
                        val again = if (step is ReportStep.Sent || step is ReportStep.NotSent) ui.result else ui.send
                        runCatching { again.requestFocus() }
                    }
                }
            }
            // On the group, not its buttons: there, a cancelled exit would also swallow Back where it comes as a key, as
            // on Fire OS 7.
            .focusProperties { onExit = { cancelFocusChange() } }
            .focusGroup(),
    ) {
        Column(Modifier.padding(start = 58.dp, top = 27.dp), verticalArrangement = Arrangement.spacedBy(21.dp)) {
            Text(title, style = ScreenTitle, color = NeoTheme.colors.paper)
            ReportPane(
                report.copyWith(onDone = onClose),
                ui,
                category = FocusRequester.Cancel,
                layout = ReportLayout.FROM_ERROR,
                screenshot = screenshot,
            )
        }
    }
}

/**
 * Sent, with the code, a way to finish it on a phone (#560) and Done, or not sent, with why and Try again or Done. Its
 * first button takes focus.
 */
@Composable
private fun Result(
    step: ReportStep,
    report: ReportBug,
    ui: ReportUi,
    category: FocusRequester,
) {
    val colors = NeoTheme.colors
    val sent = step as? ReportStep.Sent
    val phone = sent?.phone
    val onPhone = phone as? PhoneHandOff.OnPhone
    // Again when the phone offer changes, as its first button may be gone.
    LaunchedEffect(step::class, phone?.shown()) { runCatching { ui.result.requestFocus() } }
    Column(
        Modifier.width(ResultWidth).testTag(REPORT_RESULT_TAG).semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val notSent = (step as? ReportStep.NotSent)?.reason
        Text(
            stringResource(if (sent != null) R.string.report_sent_overline else R.string.report_not_sent_overline).uppercase(),
            style = Overline,
            color = if (sent != null) colors.pink else colors.warning,
        )
        val title =
            when {
                onPhone != null -> R.string.report_on_phone_title
                sent != null -> R.string.report_sent_title
                else -> R.string.report_not_sent_title
            }
        Text(stringResource(title), style = NeoTheme.typography.headline, color = colors.paper)
        sent?.let { Code(it.code) }
        val paragraph = NeoTheme.typography.body.copy(lineHeight = NeoTheme.typography.bodyLarge.lineHeight)
        val body =
            when {
                onPhone != null -> onPhoneText(onPhone)
                notSent == null -> stringResource(R.string.report_sent_body)
                else -> stringResource(notSent.text())
            }
        Text(body, style = paragraph, color = colors.textMuted)
        val more =
            when (phone) {
                null -> null
                PhoneHandOff.NoPhone -> R.string.report_pair_offer
                is PhoneHandOff.OnPhone -> R.string.report_on_phone_more
                else -> R.string.report_phone_offer
            }
        more?.let { Text(stringResource(it), style = paragraph, color = colors.textMuted) }
        NeoButtonRow {
            val again = notSent == NotSentReason.OFFLINE
            val first = Modifier.focusRequester(ui.result).focusProperties { left = category }
            val done = {
                ui.afterResult = true
                report.onDone()
            }
            when {
                again -> {
                    NeoButton(stringResource(R.string.report_try_again), onClick = report.onSend, modifier = first)
                }

                phone == PhoneHandOff.NoPhone -> {
                    NeoButton(stringResource(R.string.report_pair_phone), onClick = report.onPairPhone, modifier = first)
                }

                phone == PhoneHandOff.Ready || phone == PhoneHandOff.Handing -> {
                    NeoButton(stringResource(R.string.report_add_on_phone), onClick = report.onAddOnPhone, modifier = first)
                }

                else -> {
                    NeoButton(stringResource(R.string.report_done), onClick = done, modifier = first)
                }
            }
            if (!again && phone != null && onPhone == null) NeoButton(stringResource(R.string.report_done), onClick = done)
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
                Text("-", style = NeoTheme.typography.headline, color = NeoTheme.colors.textMuted)
            } else {
                CodeCharacter(character)
            }
        }
    }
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
