package ani.saikou.neo.phone

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ani.saikou.neo.shared.pairing.ReportFromTv
import ani.saikou.neo.shared.report.PhoneReportStep
import ani.saikou.neo.shared.report.PhoneReportViewModel

/**
 * What the phone needs for Report a bug and Finish report (#255). [canSend] is false in builds without Firebase, which
 * show neither. [capture] takes the screen on show as a report screenshot and [readPicture] shrinks a picked picture to
 * one. [newReport] and [finish] make the screen's model.
 */
internal class PhoneReports(
    val canSend: Boolean,
    val capture: suspend () -> ByteArray?,
    val readPicture: suspend (Uri) -> ByteArray?,
    val newReport: (thisScreen: ByteArray?, context: Map<String, String>) -> PhoneReportViewModel,
    val finish: (ReportFromTv) -> PhoneReportViewModel,
)

/**
 * Finish report (5.4 to 5.6) for the report from a TV named [code], with its own model for each [run]. The report is
 * kept once found, because sending takes it off [waiting] while Details added is still on show. With no such report,
 * because it was dismissed or already finished, it calls [gone].
 */
@Composable
internal fun FinishReport(
    waiting: List<ReportFromTv>,
    code: String,
    run: Int,
    start: (ReportFromTv) -> PhoneReportViewModel,
    gone: () -> Unit,
    content: @Composable (PhoneReportViewModel) -> Unit,
) {
    val found = waiting.find { it.code == code }
    val report = remember(code, run) { mutableStateOf(found) }.apply { if (value == null) value = found }.value
    val model = report?.let { viewModel(key = "finish-$run") { start(it) } }
    if (model == null) LaunchedEffect(Unit) { gone() } else content(model)
}

/** A report about to open: the screen it was opened from, as a screenshot and as the report names it. */
internal class OpeningReport(
    val shot: ByteArray?,
    val context: Map<String, String>,
)

/** 5.1 to 5.6 around [model]: the picture picker, Back, and Open on GitHub in the browser. [leave] goes back to where it opened. */
@Composable
internal fun ReportRoute(
    model: PhoneReportViewModel,
    reports: PhoneReports,
    version: String,
    screen: String?,
    openInBrowser: (url: String) -> Unit,
    leave: () -> Unit,
) {
    val state by model.state.collectAsStateWithLifecycle()
    // The system's picker: the app needs no permission to read the gallery, and gets only the picture picked.
    val picker =
        rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
            if (uri != null) model.addScreenshot { reports.readPicture(uri) }
        }
    // While it's going, stay and wait for the answer.
    BackHandler { if (state.step != PhoneReportStep.Sending) leave() }
    ReportBugScreen(
        state,
        version,
        ReportActions(
            back = { if (state.step != PhoneReportStep.Sending) leave() },
            pick = model::pick,
            describe = model::describe,
            addPicture = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
            removeScreenshot = model::removeScreenshot,
            send = model::send,
            openGitHub = { model.gitHubLink()?.let(openInBrowser) },
            done = leave,
        ),
        screen,
    )
}
