package ani.saikou.neo.tv.ui

import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalWithComputedDefaultOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import ani.saikou.neo.shared.report.ReportCategory
import ani.saikou.neo.tv.R

/** Opens Report a bug from an error (#559) with [category] picked. Focus goes back to [back] once it closes. */
fun interface ReportThis {
    fun open(
        category: ReportCategory,
        back: FocusRequester,
    )
}

/** What gives the screens Report this: the TV's activity. */
interface ReportThisHost {
    /** Null in builds that can't send reports. */
    val reportThis: ReportThis?
}

/** What Report this does, or null in builds that can't send reports, which leave it out. The activity gives it. */
val LocalReportThis =
    compositionLocalWithComputedDefaultOf {
        generateSequence(LocalContext.currentValue) { (it as? ContextWrapper)?.baseContext }
            .firstNotNullOfOrNull { (it as? ReportThisHost)?.reportThis }
    }

const val REPORT_THIS_TAG = "report-this"

/**
 * Report this, the last button on every error screen. It opens Report a bug with [category] picked and the error screen
 * as the screenshot. [dialog] makes it a dialog button, as in the player's.
 */
@Composable
fun ReportThisButton(
    category: ReportCategory,
    modifier: Modifier = Modifier,
    dialog: Boolean = false,
) {
    val report = LocalReportThis.current ?: return
    val self = remember { FocusRequester() }
    val text = stringResource(R.string.report_this)
    val onClick = { report.open(category, self) }
    val tagged = modifier.focusRequester(self).testTag(REPORT_THIS_TAG)
    if (dialog) NeoDialogButton(text, onClick, tagged) else NeoButton(text, onClick, tagged)
}
