package ani.saikou.neo.tv.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import ani.saikou.neo.shared.about.AboutState
import ani.saikou.neo.shared.about.DocumentPage
import ani.saikou.neo.shared.about.LegalDocument
import ani.saikou.neo.shared.about.TextBlock
import ani.saikou.neo.shared.update.ReleaseChannel
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.remembersFocus
import kotlinx.coroutines.launch

/** Settings > About (#724): its [state], or null to hide it. Selecting a document calls [onOpen], and Back on it [onClose]. */
class AboutSettings(
    val state: AboutState? = null,
    val onOpen: (LegalDocument) -> Unit = {},
    val onClose: () -> Unit = {},
)

internal const val ABOUT_PAGE_TAG = "about-page"

/** Account's row under Send crash reports, which opens the privacy policy. */
internal const val CRASH_PRIVACY_TAG = "settings-crash-reports-privacy"

internal fun aboutDocumentTag(document: LegalDocument) = "about-${document.name.lowercase()}"

/** A document's name, and the help line on its row. */
internal class DocumentText(
    @param:StringRes val title: Int,
    @param:StringRes val help: Int,
)

internal fun LegalDocument.text() =
    when (this) {
        LegalDocument.PRIVACY -> DocumentText(R.string.about_privacy, R.string.about_privacy_help)
        LegalDocument.DISCLAIMER -> DocumentText(R.string.about_disclaimer, R.string.about_disclaimer_help)
        LegalDocument.LICENCES -> DocumentText(R.string.about_licences, R.string.about_licences_help)
        LegalDocument.APP_LICENCE -> DocumentText(R.string.about_app_licence, R.string.about_app_licence_help)
        LegalDocument.CREDITS -> DocumentText(R.string.about_credits, R.string.about_credits_help)
    }

private fun channelLine(channel: ReleaseChannel) =
    when (channel) {
        ReleaseChannel.ALPHA -> R.string.about_channel_alpha
        ReleaseChannel.BETA -> R.string.about_channel_beta
        ReleaseChannel.STABLE -> R.string.about_channel_stable
    }

/** The version and build channel, then a row for each document, which [onOpen] opens. Right from the category lands on [entry]. */
@Composable
internal fun AboutPane(
    about: AboutSettings,
    entry: FocusRequester,
    category: FocusRequester,
    onOpen: (LegalDocument) -> Unit,
) {
    val state = about.state ?: return
    val colors = NeoTheme.colors
    // The last rows can pass the bottom of the screen, so the pane scrolls with focus.
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(bottom = NeoTheme.dimensions.safeY),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.settings_about_intro), style = Body, color = colors.textMuted)
        UpdateCard(colors.surface) {
            CardHead(R.string.about_version, state.version, state.channel?.let { stringResource(channelLine(it)) }, colors.textMuted) {}
        }
        state.documents.forEachIndexed { index, document ->
            val text = document.text()
            val tag = aboutDocumentTag(document)
            NavRow(
                stringResource(text.title),
                stringResource(text.help),
                "",
                tag,
                onClick = { onOpen(document) },
                modifier =
                    Modifier
                        .then(if (index == 0) Modifier.focusRequester(entry) else Modifier)
                        .remembersFocus(tag)
                        .focusProperties { left = category },
            )
        }
    }
}

// The text keeps to a readable width, and Up and Down move it about a third of the screen.
private val TextWidth = 680.dp
private const val SCROLL_PART = 3f
private val ScrollBarWidth = 4.dp
private const val TRACK_ALPHA = 0.35f

/**
 * An open document, [page], titled [document]'s name. Up and Down scroll it, and Back calls [onClose]. It takes focus
 * as it opens, so the remote moves the text straight away.
 */
@Composable
internal fun DocumentScreen(
    document: LegalDocument,
    page: DocumentPage,
    onClose: () -> Unit,
) {
    val colors = NeoTheme.colors
    val dimensions = NeoTheme.dimensions
    val title = stringResource(document.text().title)
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    val height = remember { intArrayOf(0) }
    BackHandler(onBack = onClose)
    LaunchedEffect(Unit) { focus.requestFocus() }
    Box(Modifier.fillMaxSize().background(colors.ink).semantics { paneTitle = title }) {
        Column(Modifier.padding(start = dimensions.gridMargin, top = 22.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                stringResource(R.string.about_crumb),
                style = NeoTheme.typography.caption.copy(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
                color = colors.textMuted,
            )
            Text(title, style = ScreenTitle, color = colors.paper)
        }
        val blocks = (page as? DocumentPage.Shown)?.blocks.orEmpty()
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(bottom = dimensions.safeY),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier =
                Modifier
                    .testTag(ABOUT_PAGE_TAG)
                    .padding(start = dimensions.gridMargin, top = PaneTop)
                    .width(TextWidth)
                    .fillMaxHeight()
                    .onSizeChanged { height[0] = it.height }
                    .focusRequester(focus)
                    .onPreviewKeyEvent { event ->
                        val by =
                            when (event.key) {
                                Key.DirectionDown -> height[0] / SCROLL_PART
                                Key.DirectionUp -> -height[0] / SCROLL_PART
                                else -> return@onPreviewKeyEvent false
                            }
                        if (event.type == KeyEventType.KeyDown) {
                            // A held key moves at once, so the repeats don't cut each other's animation short.
                            scope.launch { if (event.nativeKeyEvent.repeatCount > 0) list.scrollBy(by) else list.animateScrollBy(by) }
                        }
                        true
                    }.focusable(),
        ) {
            if (page == DocumentPage.Failed) {
                item { Text(stringResource(R.string.about_failed), style = Paragraph, color = colors.textMuted) }
            }
            itemsIndexed(blocks) { index, block -> Block(block, first = index == 0) }
        }
        // The text fades out at the bottom of the screen, so a cut-off line reads as more to come.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(dimensions.safeY)
                .background(Brush.verticalGradient(listOf(Color.Transparent, colors.ink))),
        )
        if (blocks.isNotEmpty()) ScrollBar(list, Modifier.align(Alignment.TopEnd))
    }
}

private val PaneTop = 80.dp

private val Paragraph
    @Composable get() = NeoTheme.typography.body.copy(fontSize = 17.sp, lineHeight = 26.sp)

@Composable
private fun Block(
    block: TextBlock,
    first: Boolean,
) {
    val colors = NeoTheme.colors
    when (block) {
        is TextBlock.Heading -> {
            Text(
                block.text,
                style = NeoTheme.typography.titleLarge.copy(fontSize = if (block.level == 1) 22.sp else 20.sp, lineHeight = 28.sp),
                color = colors.paper,
                modifier = Modifier.padding(top = if (first) 0.dp else 12.dp),
            )
        }

        is TextBlock.Paragraph -> {
            Text(block.text, style = Paragraph, color = colors.paper)
        }

        is TextBlock.Bullet -> {
            // Wrapped lines line up under the text, not the bullet.
            Row(Modifier.padding(start = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("•", style = Paragraph, color = colors.paper)
                Text(block.text, style = Paragraph, color = colors.paper)
            }
        }
    }
}

/** How far through the document the screen is, as a thumb on a thin track at the right. */
@Composable
private fun ScrollBar(
    list: LazyListState,
    modifier: Modifier,
) {
    val colors = NeoTheme.colors
    val dimensions = NeoTheme.dimensions
    // Measured in blocks, which is close enough for a guide.
    val part by remember {
        derivedStateOf {
            val info = list.layoutInfo
            val total = info.totalItemsCount.coerceAtLeast(1).toFloat()
            val visible = info.visibleItemsInfo.size.coerceAtLeast(1)
            val first =
                list.firstVisibleItemIndex +
                    (
                        info.visibleItemsInfo
                            .firstOrNull()
                            ?.size
                            ?.let { list.firstVisibleItemScrollOffset.toFloat() / it.coerceAtLeast(1) }
                            ?: 0f
                    )
            (first / total).coerceIn(0f, 1f) to (visible / total).coerceIn(0f, 1f)
        }
    }
    val (start, size) = part
    if (size >= 1f) return
    BoxWithConstraints(
        modifier
            .padding(top = PaneTop, bottom = dimensions.safeY, end = dimensions.safeX)
            .width(ScrollBarWidth)
            .fillMaxHeight()
            .background(colors.textFaint.copy(alpha = TRACK_ALPHA), RoundedCornerShape(2.dp)),
    ) {
        Box(
            Modifier
                .offset(y = maxHeight * start.coerceAtMost(1f - size))
                .fillMaxWidth()
                .height(maxHeight * size)
                .background(colors.paper, RoundedCornerShape(2.dp)),
        )
    }
}
