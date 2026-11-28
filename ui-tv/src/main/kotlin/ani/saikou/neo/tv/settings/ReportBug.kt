package ani.saikou.neo.tv.settings

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import ani.saikou.neo.shared.report.NotSentReason
import ani.saikou.neo.shared.report.ReportBugState
import ani.saikou.neo.shared.report.ReportCategory
import ani.saikou.neo.shared.report.ReportStep
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.signin.CodeCharacter
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoButtonRow
import ani.saikou.neo.tv.ui.remembersFocus

/**
 * Settings > Report a bug (#99): its [state], or null in builds that can't send reports, which hide it. Picking a
 * category calls [onPick], Send report and Try again [onSend], and Done [onDone].
 */
class ReportBug(
    val state: ReportBugState? = null,
    val onPick: (ReportCategory) -> Unit = {},
    val onSend: () -> Unit = {},
    val onDone: () -> Unit = {},
)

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

    /** Where Right from the category goes: the result's button while one shows, otherwise the first category. */
    fun entry(state: ReportBugState?): FocusRequester =
        when (state?.step) {
            is ReportStep.Sent, is ReportStep.NotSent -> result
            else -> choices.getValue(ReportCategory.entries.first())
        }
}

private val ChoiceWidth = 312.dp
private val CardWidth = 260.dp
private val ShotWidth = 228.dp
private val ShotHeight = 128.dp
private val ResultWidth = 560.dp

/**
 * The categories on the left and what's included on the right, with Send report under it. Picking one moves focus to
 * Send report, which can't be chosen until something is picked. Once sent, or not, the result takes the pane's place.
 */
@Composable
internal fun ReportPane(
    report: ReportBug,
    ui: ReportUi,
    category: FocusRequester,
) {
    val state = report.state ?: return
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
    // Send report can only take focus once the pick has made it focusable.
    LaunchedEffect(state.picked) {
        if (ui.toSend && state.picked != null) {
            ui.toSend = false
            runCatching { ui.send.requestFocus() }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(Modifier.width(ChoiceWidth).focusGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.report_intro), style = Intro, color = colors.textMuted)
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
        Column(Modifier.width(CardWidth), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Included(state)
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
        }
    }
}

/** What goes with the report: the screenshot, the app and device, the AniList name, and the rest in a line. */
@Composable
private fun Included(state: ReportBugState) {
    val colors = NeoTheme.colors
    Column(
        Modifier.width(CardWidth).background(colors.surfaceRaised, RoundedCornerShape(12.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(stringResource(R.string.report_included).uppercase(), style = Overline, color = colors.textMuted)
        Screenshot(state)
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

@Composable
private fun Screenshot(state: ReportBugState) {
    val colors = NeoTheme.colors
    val bytes = state.snapshot?.screenshot
    val image =
        remember(bytes) { bytes?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }.getOrNull() } }
    Box(
        Modifier
            .size(ShotWidth, ShotHeight)
            .clip(RoundedCornerShape(8.dp))
            .background(colors.ink)
            .testTag(REPORT_SCREENSHOT_TAG),
    ) {
        image?.let {
            Image(
                it,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(ShotWidth, ShotHeight),
            )
        }
        val tag =
            when {
                image == null && state.snapshot != null -> R.string.report_no_screenshot

                state.snapshot?.context?.get("screen") == "home" -> R.string.report_screenshot_home

                state.snapshot
                    ?.context
                    ?.get("screen")
                    ?.startsWith("details") == true -> R.string.report_screenshot_details

                else -> R.string.report_screenshot
            }
        Text(
            stringResource(tag),
            style = Help,
            color = colors.paper,
            modifier =
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .background(colors.scrimPlayer.copy(alpha = TAG_ALPHA), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

/** Sent, with the code and Done, or not sent, with why and Try again or Done. Its button takes focus. */
@Composable
private fun Result(
    step: ReportStep,
    report: ReportBug,
    ui: ReportUi,
    category: FocusRequester,
) {
    val colors = NeoTheme.colors
    LaunchedEffect(step) { runCatching { ui.result.requestFocus() } }
    Column(
        Modifier.width(ResultWidth).testTag(REPORT_RESULT_TAG).semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val sent = step as? ReportStep.Sent
        val notSent = (step as? ReportStep.NotSent)?.reason
        Text(
            stringResource(if (sent != null) R.string.report_sent_overline else R.string.report_not_sent_overline).uppercase(),
            style = Overline,
            color = if (sent != null) colors.pink else colors.warning,
        )
        Text(
            stringResource(if (sent != null) R.string.report_sent_title else R.string.report_not_sent_title),
            style = NeoTheme.typography.headline,
            color = colors.paper,
        )
        sent?.let { Code(it.code) }
        val body =
            when (notSent) {
                null -> R.string.report_sent_body
                NotSentReason.OFFLINE -> R.string.report_not_sent_offline
                NotSentReason.DAILY_LIMIT -> R.string.report_not_sent_daily
                NotSentReason.ONE_A_MINUTE -> R.string.report_not_sent_minute
            }
        Text(
            stringResource(body),
            style = NeoTheme.typography.body.copy(lineHeight = NeoTheme.typography.bodyLarge.lineHeight),
            color = colors.textMuted,
        )
        NeoButtonRow {
            val again = notSent == NotSentReason.OFFLINE
            NeoButton(
                stringResource(if (again) R.string.report_try_again else R.string.report_done),
                onClick = {
                    if (again) {
                        report.onSend()
                    } else {
                        ui.afterResult = true
                        report.onDone()
                    }
                },
                modifier = Modifier.focusRequester(ui.result).focusProperties { left = category },
            )
        }
    }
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
private const val TAG_ALPHA = 0.85f
