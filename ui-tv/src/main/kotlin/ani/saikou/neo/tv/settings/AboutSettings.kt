package ani.saikou.neo.tv.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import ani.saikou.neo.shared.about.AboutBuild
import ani.saikou.neo.shared.about.AboutLink
import ani.saikou.neo.shared.about.AboutState
import ani.saikou.neo.shared.about.TextBlock
import ani.saikou.neo.shared.about.WhatsNew
import ani.saikou.neo.shared.settings.appVersion
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.player.PanelList
import ani.saikou.neo.tv.signin.Qr
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoDialog
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.NeoRow
import ani.saikou.neo.tv.ui.PanelDivider
import ani.saikou.neo.tv.ui.PanelHeading
import ani.saikou.neo.tv.ui.SourceLogo
import ani.saikou.neo.tv.ui.panelSurface
import kotlinx.coroutines.launch

/** Settings > About (#724): its [state], or null to hide it, and opening and closing What's new. */
class AboutSettings(
    val state: AboutState? = null,
    val onOpenWhatsNew: () -> Unit = {},
    val onCloseWhatsNew: () -> Unit = {},
)

internal const val ABOUT_WHATS_NEW_TAG = "about-whats-new"
internal const val ABOUT_WHATS_NEW_DIALOG_TAG = "about-whats-new-dialog"
internal const val ABOUT_WHATS_NEW_DONE_TAG = "about-whats-new-done"
internal const val ABOUT_CREDITS_TAG = "about-credits"
internal const val ABOUT_CREDITS_LIST_TAG = "about-credits-list"
internal const val ABOUT_LICENCES_TAG = "about-licences"
internal const val ABOUT_CODE_DONE_TAG = "about-code-done"
internal const val ABOUT_REPORT_TAG = "about-report"

internal fun aboutLinkTag(link: AboutLink) = "about-${link.name.lowercase()}"

/** What's open over About, and the row focus goes back to once it closes. */
internal class AboutUi {
    val whatsNew = FocusRequester()
    val credits = FocusRequester()
    val report = FocusRequester()
    val rows = AboutLink.entries.associateWith { FocusRequester() }

    /** The link whose code is open. */
    var open by mutableStateOf<AboutLink?>(null)
    var creditsOpen by mutableStateOf(false)

    /** The row that opened what just closed, for focus to go back to. */
    var back by mutableStateOf<FocusRequester?>(null)

    /** Where Right from the category goes: Check for updates, or What's new in a build that doesn't check. */
    fun entry(
        updates: AppUpdates,
        updatesUi: UpdatesUi,
    ): FocusRequester = if (updates.state != null) updatesUi.check else whatsNew
}

/** A link's name, the help line on its row, and what its dialog says to scan it for. */
internal class LinkText(
    @param:StringRes val title: Int,
    @param:StringRes val help: Int,
    @param:StringRes val scan: Int,
    // What its row says on the right, or null for a chevron.
    @param:StringRes val short: Int? = null,
)

private fun AboutLink.text() =
    when (this) {
        AboutLink.WEBSITE -> {
            LinkText(
                R.string.about_website,
                R.string.about_website_help,
                R.string.about_website_scan,
                R.string.about_website_short,
            )
        }

        AboutLink.GITHUB -> {
            LinkText(
                R.string.about_github,
                R.string.about_github_help,
                R.string.about_github_scan,
                R.string.about_github_short,
            )
        }

        AboutLink.PRIVACY -> {
            LinkText(R.string.about_privacy, R.string.about_privacy_help, R.string.about_privacy_scan)
        }
    }

/**
 * The app's version with Check for updates, then its updates, and then the links, Credits and Report a bug. Builds that
 * can't check for updates or send reports leave those out. Left goes back to [category].
 */
@Composable
internal fun AboutPane(
    about: AboutSettings,
    ui: AboutUi,
    updates: AppUpdates,
    updatesUi: UpdatesUi,
    report: ReportBug,
    reportUi: ReportUi,
    category: FocusRequester,
) {
    val build = about.state?.build ?: return
    val toCategory = Modifier.focusProperties { left = category }
    // Back from the reports you've sent, focus goes to the row that leads to them.
    LaunchedEffect(Unit) {
        if (reportUi.afterPast) {
            reportUi.afterPast = false
            val _ = runCatching { ui.report.requestFocus() }
        }
    }
    SettingsGroups {
        SettingsSection(stringResource(R.string.about_this_app)) { AppCard(build, updates, updatesUi, category) }
        SettingsGroup(stringResource(R.string.settings_updates)) {
            UpdateRows(updates, updatesUi, category)
            NavRow(
                stringResource(R.string.about_whats_new),
                stringResource(R.string.about_whats_new_help, build.version),
                "",
                ABOUT_WHATS_NEW_TAG,
                onClick = about.onOpenWhatsNew,
                modifier = toCategory.focusRequester(ui.whatsNew),
            )
        }
        SettingsGroup(stringResource(R.string.settings_about)) {
            LinkRow(AboutLink.WEBSITE, ui, toCategory)
            LinkRow(AboutLink.GITHUB, ui, toCategory)
            NavRow(
                stringResource(R.string.about_credits),
                stringResource(R.string.about_credits_help),
                "",
                ABOUT_CREDITS_TAG,
                onClick = { ui.creditsOpen = true },
                modifier = toCategory.focusRequester(ui.credits),
            )
            LinkRow(AboutLink.PRIVACY, ui, toCategory)
            if (report.state != null) {
                NavRow(
                    stringResource(R.string.settings_report),
                    stringResource(R.string.report_intro),
                    "",
                    ABOUT_REPORT_TAG,
                    onClick = { reportUi.stage = ReportStage.Pick },
                    modifier = toCategory.focusRequester(ui.report),
                )
            }
        }
    }
}

/** The app's mark, its version, and how its last check for updates went or when it was built. */
@Composable
private fun AppCard(
    build: AboutBuild,
    updates: AppUpdates,
    ui: UpdatesUi,
    category: FocusRequester,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    val shape = RoundedCornerShape(AppCardRadius)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = AppCardHeight)
            .background(colors.row, shape)
            .border(1.dp, colors.lineSoft, shape)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painterResource(R.drawable.saikou_neo_mark), contentDescription = null, modifier = Modifier.size(MarkSize))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                stringResource(R.string.about_version, appVersion(build.version, build.flavor)),
                style = typography.title.copy(fontSize = 22.sp, lineHeight = 28.sp),
                color = colors.textPrimary,
            )
            // Noon, so the day is the same in every time zone the app is used in.
            val built = build.built?.let { stringResource(R.string.about_built, date("${it}T12:00:00Z")) }
            val status = updates.state?.let { checkStatus(it) } ?: built
            status?.let {
                val warn = updates.state?.checkFailed == true && updates.state.checking.not()
                Text(it, style = typography.body, color = if (warn) colors.warning else colors.textSecondary)
            }
            Text(
                stringResource(R.string.about_device, build.device, build.android),
                style = typography.caption,
                color = colors.textTertiary,
            )
        }
        if (updates.state != null) {
            NeoButton(
                stringResource(R.string.updates_check_now),
                onClick = updates.onCheck,
                icon = NeoIcons.Reset,
                modifier = Modifier.focusProperties { left = category }.focusRequester(ui.check).testTag(UPDATE_CHECK_TAG),
            )
        }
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
    NavRow(
        stringResource(text.title),
        stringResource(text.help),
        text.short?.let { stringResource(it) }.orEmpty(),
        aboutLinkTag(link),
        onClick = { ui.open = link },
        modifier = modifier.focusRequester(ui.rows.getValue(link)),
    )
}

/** What About opens over the screen: a link's code, What's new and Credits. Each goes back to its row. */
@Composable
internal fun BoxScope.AboutPanels(
    about: AboutSettings,
    ui: AboutUi,
) {
    // Once what closed has let go, as it keeps focus in while it's open.
    LaunchedEffect(ui.back) {
        ui.back?.let { val _ = runCatching { it.requestFocus() } }
        ui.back = null
    }
    SlidingPanel(ui.open) { link, active, _ ->
        LinkDialog(link, active) {
            ui.open = null
            ui.back = ui.rows.getValue(link)
        }
    }
    SlidingPanel(about.state?.whatsNew) { whatsNew, active, _ ->
        WhatsNewDialog(
            about.state
                ?.build
                ?.version
                .orEmpty(),
            whatsNew,
            active,
        ) {
            about.onCloseWhatsNew()
            ui.back = ui.whatsNew
        }
    }
    SlidingPanel(Unit.takeIf { ui.creditsOpen }) { _, active, motion ->
        CreditsPanel(
            active,
            motion,
            onLicences = {
                ui.creditsOpen = false
                ui.open = AboutLink.GITHUB
            },
            onClose = {
                ui.creditsOpen = false
                ui.back = ui.credits
            },
        )
    }
}

/** [link]'s code in the middle of the dimmed screen, with what it's for and Done beside it. Done and Back close it. */
@Composable
private fun BoxScope.LinkDialog(
    link: AboutLink,
    active: Boolean,
    onClose: () -> Unit,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    val text = link.text()
    val title = stringResource(text.title)
    val done = remember { FocusRequester() }
    LaunchedEffect(Unit) { done.requestFocus() }
    BackHandler(enabled = active, onBack = onClose)
    Box(Modifier.fillMaxSize().background(colors.scrim))
    Row(
        Modifier
            .align(Alignment.Center)
            .width(LinkDialogWidth)
            .panelSurface(colors.dialog)
            .padding(28.dp)
            .semantics { paneTitle = title }
            .focusProperties { onExit = { if (active) cancelFocusChange() } }
            .focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(32.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Qr(link.url, LinkCodeSize)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = typography.panelTitle, color = colors.textPrimary)
            Text(stringResource(text.scan), style = typography.bodyLarge, color = colors.textSecondary)
            Text(link.address, style = typography.rowTitle, color = colors.textPrimary)
            NeoButton(
                stringResource(R.string.about_code_done),
                onClick = onClose,
                icon = NeoIcons.Tick,
                modifier = Modifier.padding(top = 12.dp).focusRequester(done).testTag(ABOUT_CODE_DONE_TAG),
            )
        }
    }
}

/**
 * What's new in [version] in the middle of the dimmed screen, once [whatsNew] is read. Done keeps focus while Up and
 * Down scroll the notes, and it or Back closes it.
 */
@Composable
private fun BoxScope.WhatsNewDialog(
    version: String,
    whatsNew: WhatsNew,
    active: Boolean,
    onClose: () -> Unit,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    val scroll = rememberScrollState()
    val done = remember { FocusRequester() }
    LaunchedEffect(Unit) { done.requestFocus() }
    BackHandler(enabled = active, onBack = onClose)
    NeoDialog(
        stringResource(R.string.about_whats_new),
        Modifier
            .testTag(ABOUT_WHATS_NEW_DIALOG_TAG)
            .focusProperties { onExit = { if (active) cancelFocusChange() } }
            .remoteScrolls(scroll)
            .focusGroup(),
        width = WhatsNewWidth,
    ) {
        val about = (whatsNew as? WhatsNew.Shown)?.let { stringResource(R.string.about_version_date, version, date(it.publishedAt)) }
        Text(about ?: version, style = typography.body, color = colors.textSecondary)
        PanelDivider()
        NotesList(scroll, NotesHeight) {
            val say: @Composable (
                Int,
            ) -> Unit = { Text(stringResource(it), style = typography.bodyLarge, color = colors.textSecondary) }
            when (whatsNew) {
                WhatsNew.Loading -> say(R.string.about_whats_new_loading)
                WhatsNew.None -> say(R.string.about_whats_new_none)
                WhatsNew.Failed -> say(R.string.about_whats_new_failed)
                is WhatsNew.Shown -> whatsNew.notes.forEach { NoteBlock(it) }
            }
        }
        NeoButton(
            stringResource(R.string.about_code_done),
            onClick = onClose,
            icon = NeoIcons.Tick,
            modifier = Modifier.padding(top = 8.dp).focusRequester(done).testTag(ABOUT_WHATS_NEW_DONE_TAG),
        )
    }
}

/** A release's notes, up to [height] tall. They fade out at the foot while there are more, so a cut-off line reads as more to come. */
@Composable
internal fun NotesList(
    scroll: ScrollState,
    height: Dp,
    notes: @Composable ColumnScope.() -> Unit,
) {
    val colors = NeoTheme.colors
    Box {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = height)
                .verticalScroll(scroll)
                .padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = notes,
        )
        if (scroll.canScrollForward) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(FadeHeight)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, colors.dialog.copy(alpha = 1f)))),
            )
        }
    }
}

@Composable
internal fun NoteBlock(block: TextBlock) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    val text = typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 25.sp)
    when (block) {
        is TextBlock.Heading -> {
            Text(block.text, style = typography.title, color = colors.textPrimary, modifier = Modifier.padding(top = 6.dp))
        }

        is TextBlock.Paragraph -> {
            Text(block.text, style = text, color = colors.textPrimary)
        }

        is TextBlock.Bullet -> {
            // Wrapped lines line up under the text, not the dot.
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.padding(top = 10.dp).size(6.dp).background(colors.accentFill, CircleShape))
                Text(block.text, style = text, color = colors.textPrimary)
            }
        }
    }
}

/** A service the app uses: what for, and its logo, or else its initial. */
private enum class Credit(
    @StringRes val service: Int,
    @StringRes val about: Int,
    @DrawableRes val logo: Int? = null,
) {
    ANILIST(R.string.credits_anilist, R.string.credits_anilist_about, R.drawable.ic_anilist_tile),
    MAL(R.string.credits_mal, R.string.credits_mal_about, R.drawable.ic_mal_tile),
    ANIZIP(R.string.credits_anizip, R.string.credits_anizip_about),
    SCHEDULE(R.string.credits_schedule, R.string.credits_schedule_about),
    ANISKIP(R.string.credits_aniskip, R.string.credits_aniskip_about),
    CHIAKI(R.string.credits_chiaki, R.string.credits_chiaki_about),
    TMDB(R.string.credits_tmdb, R.string.credits_tmdb_about),
    FANART(R.string.credits_fanart, R.string.credits_fanart_about),
    OMDB(R.string.credits_omdb, R.string.credits_omdb_about),
    DARTOTSU(R.string.credits_dartotsu, R.string.credits_dartotsu_about),
}

/** Who the information, artwork and ratings come from, in a panel, then [onLicences]. TMDB asks for its logo and notice here. */
@Composable
private fun BoxScope.CreditsPanel(
    active: Boolean,
    modifier: Modifier,
    onLicences: () -> Unit,
    onClose: () -> Unit,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocus() }
    val title = stringResource(R.string.about_credits)
    SidePanel(title, active, onClose, modifier, width = CreditsWidth) {
        PanelHeading(title, stringResource(R.string.credits_intro))
        PanelList(Modifier.testTag(ABOUT_CREDITS_LIST_TAG)) {
            items(Credit.entries) { credit ->
                // Nothing opens. Focus is for reading down the list.
                CreditRow(
                    stringResource(credit.service),
                    stringResource(credit.about),
                    onClick = {},
                    modifier = if (credit == Credit.entries.first()) Modifier.focusRequester(first) else Modifier,
                    logo = if (credit == Credit.TMDB) R.drawable.logo_tmdb else null,
                ) {
                    val tile = credit.logo
                    if (tile == null) {
                        SourceLogo(stringResource(credit.service), null, CreditTile, CreditTileRadius, NeoTheme.colors.bgRaised)
                    } else {
                        Image(
                            painterResource(tile),
                            contentDescription = null,
                            modifier = Modifier.size(CreditTile).clip(RoundedCornerShape(CreditTileRadius)),
                        )
                    }
                }
            }
            item {
                CreditRow(
                    stringResource(R.string.credits_licences),
                    stringResource(R.string.credits_licences_about),
                    onLicences,
                    Modifier.testTag(ABOUT_LICENCES_TAG),
                ) {
                    Box(Modifier.size(CreditTile), contentAlignment = Alignment.Center) {
                        Icon(NeoIcons.Info, contentDescription = null, modifier = Modifier.size(CreditIcon))
                    }
                }
            }
        }
    }
}

/** A [tile] with a [name] and what it's [about]. [logo] is one too wide for a tile, on its own dark strip. */
@Composable
private fun CreditRow(
    name: String,
    about: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes logo: Int? = null,
    tile: @Composable () -> Unit,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    NeoRow(onClick, modifier) { focused ->
        Row(
            Modifier.padding(CreditPadding),
            horizontalArrangement = Arrangement.spacedBy(CreditPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tile()
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(name, style = typography.label)
                Text(about, style = typography.caption, color = if (focused) colors.focusTextMuted else colors.textSecondary)
                logo?.let {
                    Image(
                        painterResource(it),
                        contentDescription = name,
                        modifier =
                            Modifier
                                .padding(top = 6.dp)
                                .background(colors.bgBase, RoundedCornerShape(6.dp))
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                    )
                }
            }
        }
    }
}

/** Up and Down move [scroll] by about a third of what shows, whatever has focus in here. */
@Composable
internal fun Modifier.remoteScrolls(scroll: ScrollState): Modifier {
    val scope = rememberCoroutineScope()
    return onPreviewKeyEvent { event ->
        val by =
            when (event.key) {
                Key.DirectionDown -> scroll.viewportSize / SCROLL_PART
                Key.DirectionUp -> -scroll.viewportSize / SCROLL_PART
                else -> return@onPreviewKeyEvent false
            }
        if (event.type == KeyEventType.KeyDown) {
            // A held key moves at once, so the repeats don't cut each other's animation short.
            scope.launch { if (event.nativeKeyEvent.repeatCount > 0) scroll.scrollBy(by) else scroll.animateScrollBy(by) }
        }
        true
    }
}

private val MarkSize = 56.dp
private val AppCardRadius = 20.dp
private val AppCardHeight = 96.dp
private val LinkDialogWidth = 640.dp
private val LinkCodeSize = 264.dp
private val WhatsNewWidth = 560.dp
private val NotesHeight = 270.dp
private val FadeHeight = 36.dp
private val CreditsWidth = 440.dp
private val CreditTile = 38.dp
private val CreditTileRadius = 10.dp
private val CreditIcon = 20.dp
private val CreditPadding = 14.dp
private const val SCROLL_PART = 3f
