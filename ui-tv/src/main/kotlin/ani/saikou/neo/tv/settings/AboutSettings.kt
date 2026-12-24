package ani.saikou.neo.tv.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import ani.saikou.neo.shared.about.AboutLink
import ani.saikou.neo.shared.about.AboutState
import ani.saikou.neo.shared.about.TextBlock
import ani.saikou.neo.shared.about.WhatsNew
import ani.saikou.neo.shared.settings.appVersion
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.signin.Qr
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoDialogButton
import ani.saikou.neo.tv.ui.remembersFocus
import kotlinx.coroutines.launch

/** Settings > About (#724): its [state], or null to hide it, and opening and closing What's new. */
class AboutSettings(
    val state: AboutState? = null,
    val onOpenWhatsNew: () -> Unit = {},
    val onCloseWhatsNew: () -> Unit = {},
)

internal const val ABOUT_PAGE_TAG = "about-page"
internal const val ABOUT_WHATS_NEW_TAG = "about-whats-new"
internal const val ABOUT_CREDITS_TAG = "about-credits"
internal const val ABOUT_CODE_DONE_TAG = "about-code-done"

internal fun aboutLinkTag(link: AboutLink) = "about-${link.name.lowercase()}"

/** The code dialog's [open] link, and the rows focus goes back to once it closes. */
internal class AboutUi {
    val entry = FocusRequester()
    val rows = AboutLink.entries.associateWith { FocusRequester() }
    var open by mutableStateOf<AboutLink?>(null)

    /** The link whose code just closed, for focus to go back to its row. */
    var closed by mutableStateOf<AboutLink?>(null)
}

/** A link's name, the help line on its row, and what its dialog says to scan it for. */
internal class LinkText(
    @param:StringRes val title: Int,
    @param:StringRes val help: Int,
    @param:StringRes val scan: Int,
)

private fun AboutLink.text() =
    when (this) {
        AboutLink.WEBSITE -> LinkText(R.string.about_website, R.string.about_website_help, R.string.about_website_scan)
        AboutLink.GITHUB -> LinkText(R.string.about_github, R.string.about_github_help, R.string.about_github_scan)
        AboutLink.PRIVACY -> LinkText(R.string.about_privacy, R.string.about_privacy_help, R.string.about_privacy_scan)
    }

/** The build and the TV it's on, then What's new, the links and Credits. Right from [category] lands on What's new. */
@Composable
internal fun AboutPane(
    about: AboutSettings,
    ui: AboutUi,
    category: FocusRequester,
    onCredits: () -> Unit,
) {
    val build = about.state?.build ?: return
    val colors = NeoTheme.colors
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(bottom = NeoTheme.dimensions.safeY),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.settings_about_intro), style = Intro, color = colors.textMuted)
        UpdateCard(colors.surface) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.saikou_neo_mark), contentDescription = null, modifier = Modifier.size(MarkSize))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(R.string.about_version, appVersion(build.version, build.flavor)),
                        style = Body.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.paper,
                    )
                    // Noon, so the day is the same in every time zone the app is used in.
                    build.built?.let {
                        Text(stringResource(R.string.about_built, date("${it}T12:00:00Z")), style = Small, color = colors.textMuted)
                    }
                    Text(stringResource(R.string.about_device, build.device, build.android), style = Small, color = colors.textMuted)
                }
            }
        }
        val toCategory = Modifier.focusProperties { left = category }
        NavRow(
            stringResource(R.string.about_whats_new),
            stringResource(R.string.about_whats_new_help, build.version),
            "",
            ABOUT_WHATS_NEW_TAG,
            onClick = about.onOpenWhatsNew,
            modifier = toCategory.focusRequester(ui.entry).remembersFocus(ABOUT_WHATS_NEW_TAG),
        )
        LinkRow(AboutLink.WEBSITE, ui, toCategory)
        LinkRow(AboutLink.GITHUB, ui, toCategory)
        NavRow(
            stringResource(R.string.about_credits),
            stringResource(R.string.about_credits_help),
            "",
            ABOUT_CREDITS_TAG,
            onClick = onCredits,
            modifier = toCategory.remembersFocus(ABOUT_CREDITS_TAG),
        )
    }
}

/** A row that shows [link]'s code. */
@Composable
internal fun LinkRow(
    link: AboutLink,
    ui: AboutUi,
    modifier: Modifier,
) {
    val text = link.text()
    val tag = aboutLinkTag(link)
    NavRow(
        stringResource(text.title),
        stringResource(text.help),
        "",
        tag,
        onClick = { ui.open = link },
        modifier = modifier.focusRequester(ui.rows.getValue(link)).remembersFocus(tag),
    )
}

/**
 * The open link's code in the middle of the dimmed screen, with what it's for and Done beside it. Done and Back close
 * it, and focus goes back to its row.
 */
@Composable
internal fun AboutLinkDialog(ui: AboutUi) {
    // Once the dialog has let go, as it keeps focus in while it's open.
    LaunchedEffect(ui.closed) {
        ui.closed?.let { ui.rows.getValue(it).requestFocus() }
        ui.closed = null
    }
    SlidingPanel(ui.open) { link, active, _ ->
        val colors = NeoTheme.colors
        val text = link.text()
        val title = stringResource(text.title)
        val done = remember { FocusRequester() }
        LaunchedEffect(Unit) { done.requestFocus() }
        val close = {
            ui.open = null
            ui.closed = link
        }
        BackHandler(enabled = active, onBack = close)
        Box(Modifier.fillMaxSize().background(colors.scrimPlayer.copy(alpha = DIALOG_SCRIM_ALPHA)))
        Row(
            Modifier
                .align(Alignment.Center)
                .width(LinkDialogWidth)
                .background(colors.surface, RoundedCornerShape(20.dp))
                .padding(28.dp)
                .semantics { paneTitle = title }
                .focusProperties { onExit = { if (active) cancelFocusChange() } }
                .focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(32.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Qr(link.url, LinkCodeSize)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(title, style = PaneTitle, color = colors.paper)
                Text(stringResource(text.scan), style = Intro, color = colors.textMuted)
                Text(link.address, style = Intro.copy(fontWeight = FontWeight.SemiBold), color = colors.paper)
                NeoDialogButton(
                    stringResource(R.string.about_code_done),
                    onClick = close,
                    modifier = Modifier.padding(top = 12.dp).focusRequester(done).testTag(ABOUT_CODE_DONE_TAG),
                )
            }
        }
    }
}

private val MarkSize = 52.dp
private val LinkDialogWidth = 640.dp
private val LinkCodeSize = 264.dp

// The text keeps to a readable width, and Up and Down move it about a third of the screen.
private val TextWidth = 680.dp
private const val SCROLL_PART = 3f
private val ScrollBarWidth = 4.dp
private const val TRACK_ALPHA = 0.35f

/** A page over Settings titled [title]. Back calls [onClose]. */
@Composable
private fun AboutPage(
    title: String,
    onClose: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = NeoTheme.colors
    val dimensions = NeoTheme.dimensions
    BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().background(colors.ink).semantics { paneTitle = title }) {
        Text(
            title,
            style = ScreenTitle,
            color = colors.paper,
            modifier = Modifier.padding(start = dimensions.gridMargin, top = dimensions.safeY),
        )
        content()
    }
}

/**
 * What's new in [version], once [whatsNew] is read. Up and Down scroll it, and Back calls [onClose]. It takes focus as
 * it opens, so the remote moves the text straight away.
 */
@Composable
internal fun WhatsNewScreen(
    version: String,
    whatsNew: WhatsNew,
    onClose: () -> Unit,
) = AboutPage(stringResource(R.string.about_whats_new_title, version), onClose) {
    val colors = NeoTheme.colors
    val dimensions = NeoTheme.dimensions
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    val height = remember { intArrayOf(0) }
    LaunchedEffect(Unit) { focus.requestFocus() }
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
        when (whatsNew) {
            WhatsNew.Loading -> {
                item { Text(stringResource(R.string.about_whats_new_loading), style = Paragraph, color = colors.textMuted) }
            }

            WhatsNew.None -> {
                item { Text(stringResource(R.string.about_whats_new_none), style = Paragraph, color = colors.textMuted) }
            }

            WhatsNew.Failed -> {
                item { Text(stringResource(R.string.about_whats_new_failed), style = Paragraph, color = colors.textMuted) }
            }

            is WhatsNew.Shown -> {
                item {
                    Text(stringResource(R.string.about_released, date(whatsNew.publishedAt)), style = Intro, color = colors.textMuted)
                }
                items(whatsNew.notes) { Block(it) }
            }
        }
    }
    // The text fades out at the bottom of the screen, so a cut-off line reads as more to come.
    Box(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .height(dimensions.safeY)
            .background(Brush.verticalGradient(listOf(Color.Transparent, colors.ink))),
    )
    ScrollBar(list, Modifier.align(Alignment.TopEnd))
}

/** Who the information, artwork and ratings come from, on one page. TMDB asks for its logo and notice here. */
@Composable
internal fun CreditsScreen(onClose: () -> Unit) =
    AboutPage(stringResource(R.string.about_credits), onClose) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        Column(
            Modifier
                .testTag(ABOUT_PAGE_TAG)
                .padding(start = NeoTheme.dimensions.gridMargin, end = NeoTheme.dimensions.safeX, top = PaneTop)
                .focusRequester(focus)
                .focusable(),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Text(stringResource(R.string.credits_intro), style = Intro, color = NeoTheme.colors.textMuted)
            Row(horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CreditsHeading(R.string.credits_information, first = true)
                    stringArrayResource(R.array.credits_information).forEach { Credit(it) }
                    CreditsHeading(R.string.credits_ratings)
                    stringArrayResource(R.array.credits_ratings).forEach { Credit(it) }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CreditsHeading(R.string.credits_artwork, first = true)
                    Image(
                        painterResource(R.drawable.logo_tmdb),
                        contentDescription = stringResource(R.string.credits_tmdb),
                        modifier = Modifier.padding(vertical = 6.dp),
                    )
                    Credit(stringResource(R.string.credits_tmdb_notice))
                    stringArrayResource(R.array.credits_artwork).forEach { Credit(it) }
                    CreditsHeading(R.string.credits_code)
                    Credit(stringResource(R.string.credits_dartotsu))
                }
            }
        }
    }

@Composable
private fun CreditsHeading(
    @StringRes text: Int,
    first: Boolean = false,
) = Text(
    stringResource(text),
    style = Heading,
    color = NeoTheme.colors.paper,
    modifier = Modifier.padding(top = if (first) 0.dp else 12.dp),
)

@Composable
private fun Credit(text: String) = Text(text, style = Paragraph, color = NeoTheme.colors.paper)

private val PaneTop = 80.dp

private val Paragraph
    @Composable get() = NeoTheme.typography.body.copy(fontSize = 17.sp, lineHeight = 26.sp)

private val Heading
    @Composable get() = NeoTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 28.sp)

@Composable
private fun Block(block: TextBlock) {
    val colors = NeoTheme.colors
    when (block) {
        is TextBlock.Heading -> {
            Text(block.text, style = Heading, color = colors.paper, modifier = Modifier.padding(top = 12.dp))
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

/** How far through the notes the screen is, as a thumb on a thin track at the right. */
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
