package ani.saikou.neo.tv.details

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import ani.saikou.neo.shared.details.Synopsis
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoPanel
import ani.saikou.neo.tv.ui.PanelDim
import ani.saikou.neo.tv.ui.PanelHeading
import kotlinx.coroutines.launch

internal const val DETAILS_READER_TAG = "details-reader"

// From the design.
private val ReaderWidth = 440.dp
private val TextPadding = 14.dp
private val ParagraphGap = 12.dp

// One press moves about four lines, keeping some of the last screen in view.
private val ScrollStep = 88.dp

private val BlankLine = Regex("\\n\\s*\\n")

/**
 * The whole synopsis in a panel beside the page, with any editors' notes and the source credit after it. [about] is what
 * the show is, such as "TV · Winter 2026". Up and down scroll; Back closes.
 */
@Composable
internal fun SynopsisReader(
    title: String,
    about: String?,
    synopsis: Synopsis,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val step = with(LocalDensity.current) { ScrollStep.toPx() }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Box(Modifier.fillMaxSize()) {
        PanelDim()
        NeoPanel(
            Modifier
                .focusRequester(focus)
                .onPreviewKeyEvent { event ->
                    val by =
                        when (event.key) {
                            Key.DirectionDown -> step

                            Key.DirectionUp -> -step

                            // There's nothing beside it to go to.
                            Key.DirectionLeft, Key.DirectionRight -> 0f

                            else -> return@onPreviewKeyEvent false
                        }
                    if (event.type == KeyEventType.KeyDown && by != 0f) scope.launch { scroll.animateScrollBy(by) }
                    true
                }.focusable()
                .testTag(DETAILS_READER_TAG),
            width = ReaderWidth,
        ) {
            PanelHeading(title, about)
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(scroll).padding(horizontal = TextPadding, vertical = TextPadding / 2),
                verticalArrangement = Arrangement.spacedBy(ParagraphGap),
            ) {
                for (paragraph in synopsis.story?.split(BlankLine).orEmpty()) {
                    Text(paragraph, style = typography.bodyLarge, color = colors.textPrimary)
                }
                for (note in synopsis.notes) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.details_note), style = typography.captionStrong, color = colors.accentText)
                        Text(note, style = typography.body, color = colors.textSecondary)
                    }
                }
                synopsis.source?.let {
                    Text(stringResource(R.string.details_source, it), style = typography.caption, color = colors.textTertiary)
                }
            }
        }
    }
}
