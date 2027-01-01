package ani.saikou.neo.tv.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.SelectableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import ani.saikou.neo.shared.about.AboutLink
import ani.saikou.neo.shared.catalogue.ShowFormat
import ani.saikou.neo.shared.home.HomeRow
import ani.saikou.neo.shared.playback.SkipChoice
import ani.saikou.neo.shared.settings.AudioDefault
import ani.saikou.neo.shared.settings.ClockChoice
import ani.saikou.neo.shared.settings.NextEpisode
import ani.saikou.neo.shared.settings.QualityDefault
import ani.saikou.neo.shared.settings.Rewind
import ani.saikou.neo.shared.settings.ScheduleRelease
import ani.saikou.neo.shared.settings.ScheduleSettings
import ani.saikou.neo.shared.settings.Setting
import ani.saikou.neo.shared.settings.Settings
import ani.saikou.neo.shared.settings.SpotlightChoice
import ani.saikou.neo.shared.settings.StartScreen
import ani.saikou.neo.shared.settings.StillWatching
import ani.saikou.neo.shared.settings.SubOrDub
import ani.saikou.neo.shared.settings.SubtitleLanguage
import ani.saikou.neo.shared.settings.SubtitleSettings
import ani.saikou.neo.shared.settings.SubtitlesDefault
import ani.saikou.neo.shared.settings.TickList
import ani.saikou.neo.shared.settings.TickSummary
import ani.saikou.neo.shared.settings.UpdateAniList
import ani.saikou.neo.shared.settings.WeekStart
import ani.saikou.neo.shared.settings.get
import ani.saikou.neo.shared.settings.isLastTick
import ani.saikou.neo.shared.settings.summary
import ani.saikou.neo.shared.settings.ticked
import ani.saikou.neo.shared.sources.SourceCheck
import ani.saikou.neo.shared.sources.SourcesState
import ani.saikou.neo.shared.sources.UpdatesState
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.home.AmbientBackdrop
import ani.saikou.neo.tv.home.rowTitles
import ani.saikou.neo.tv.player.lookName
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.theme.unlessMovingLess
import ani.saikou.neo.tv.ui.FocusMemory
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.NeoOptionRow
import ani.saikou.neo.tv.ui.NeoPanel
import ani.saikou.neo.tv.ui.NeoRow
import ani.saikou.neo.tv.ui.NeoSettingRow
import ani.saikou.neo.tv.ui.NoticeKeys
import ani.saikou.neo.tv.ui.PanelDim
import ani.saikou.neo.tv.ui.PanelHeading
import ani.saikou.neo.tv.ui.PanelWidth
import ani.saikou.neo.tv.ui.RememberFocus
import ani.saikou.neo.tv.ui.popularArt
import ani.saikou.neo.tv.ui.remembersFocus

internal const val SETTINGS_PANEL_TAG = "settings-panel"

internal const val RUN_SETUP_TAG = "settings-run-setup"

internal fun settingsCategoryTag(category: SettingsCategory) = "settings-category-${category.name.lowercase()}"

internal fun settingTag(setting: Setting) = "setting-${setting.name.lowercase()}"

internal fun tickListTag(list: TickList) = "ticklist-${list.name.lowercase()}"

internal fun tickItemTag(
    list: TickList,
    item: Any,
) = "ticklist-${list.name.lowercase()}-${(item as Enum<*>).name.lowercase()}"

internal fun settingChoiceTag(
    setting: Setting,
    value: Any,
) = "setting-${setting.name.lowercase()}-" +
    when (value) {
        true -> "on"
        false -> "off"
        is Enum<*> -> value.name.lowercase()
        else -> value.toString()
    }

/** What's on the left of Settings, each with its [icon] and the settings it lists, after any tick lists. */
enum class SettingsCategory(
    @param:StringRes val title: Int,
    val icon: ImageVector,
    val settings: List<Setting> = emptyList(),
    val tickLists: List<TickList> = emptyList(),
) {
    BROWSING(
        R.string.settings_browsing,
        NeoIcons.Home,
        // In groups of their own, with Rows on Home among them.
        listOf(Setting.SPOTLIGHT, Setting.OPEN_ON) + LookSettings + ShowSettings,
        listOf(TickList.HOME_ROWS),
    ),
    SCHEDULE(
        R.string.settings_schedule,
        NeoIcons.Schedule,
        listOf(Setting.CHINESE_ANIMATION, Setting.SHORT_EPISODES, Setting.CLOCK, Setting.WEEK_START),
        listOf(TickList.RELEASES, TickList.FORMATS),
    ),
    PLAYBACK(
        R.string.settings_playback,
        NeoIcons.Play,
        listOf(
            Setting.SKIP_OPENINGS,
            Setting.SKIP_ENDINGS,
            Setting.NEXT_EPISODE,
            Setting.STILL_WATCHING,
            Setting.REWIND,
        ),
    ),

    // Its settings, and a page of its own for how subtitles look.
    SUBTITLES(R.string.settings_subtitles, NeoIcons.Subtitles, listOf(Setting.SUBTITLES, Setting.SUBTITLE_LANGUAGE)),

    // Lists the installed sources rather than settings.
    SOURCES(R.string.settings_sources, NeoIcons.Puzzle),

    // The accounts on this TV, or Sign in. Signed in, what watching does to them follows (ADR 0053).
    ACCOUNT(
        R.string.settings_account,
        NeoIcons.Profile,
        listOf(Setting.UPDATE_ANILIST, Setting.PRIVATE_MODE, Setting.CRASH_REPORTS),
    ),

    // The phones that can reach this TV (ADR 0044).
    PHONES(R.string.settings_phones, NeoIcons.Phone),

    // The version and its updates (#78), what's new in it, where to find more (#724), and Report a bug (#99).
    ABOUT(R.string.settings_about, NeoIcons.Info),
}

// Browsing lists these under Look and under Shows.
private val LookSettings get() = listOf(Setting.TITLE_ARTWORK, Setting.MOVE_LESS)
private val ShowSettings get() = listOf(Setting.UNAIRED_ANIME, Setting.UPCOMING_EPISODES, Setting.HIDE_SPOILERS)

// Playback lists these under "When an episode starts", after its other settings.
private val PlayerDefaults = listOf(Setting.SUB_OR_DUB, Setting.AUDIO, Setting.QUALITY)

// From the design: the title sits at the top left over the categories, and what's in one starts beside them.
private val EdgeX = 48.dp
private val TitleTop = 36.dp
private val CategoriesTop = 100.dp
private val CategoryWidth = 228.dp
private val CategoryHeight = 47.dp
private val CategoryGap = 4.dp
private val CategoryIcon = 20.dp
private val CategoryPadding = 16.dp
private val CategoryIconGap = 12.dp
private val PaneStart = 312.dp

// Between the rows of a panel.
internal val ChoicePanelGap = 6.dp

private val TickHeight = 60.dp
private val TickPadding = 14.dp

// A category's settings rise this far as they fade in.
private val CategoryRise = 12.dp

// A panel slides in this far as it fades in.
private val PanelSlide = 24.dp

/**
 * Settings: categories on the left and the shown one's settings on the right, in groups.
 * Resting on a category shows its settings; Right goes into them and Left comes back. Selecting a setting opens its
 * choices in a panel, and selecting one there calls [onChoose] with it. A tick list opens its items in a panel, where
 * selecting one calls [onTick] to tick or untick it. Sources lists the installed [sources], and adds and
 * removes them through [sourceActions], which also check them, with each source's check in [checks]. Subtitles opens
 * a page of its own for [subtitles], changed through [subtitleActions]. It opens on [start]. Sources shows how many
 * [updates] there are beside it. About shows [about], the app's updates in [appUpdates] (#78), and [report].
 */
@Composable
fun SettingsScreen(
    settings: Settings,
    onChoose: (Setting, value: Any) -> Unit,
    onTick: (TickList, item: Any, on: Boolean) -> Unit = { _, _, _ -> },
    sources: SourcesState = SourcesState(emptyList()),
    sourceActions: SourceActions = SourceActions(),
    start: SettingsCategory = SettingsCategory.BROWSING,
    checks: Map<String, SourceCheck> = emptyMap(),
    updates: UpdatesState = UpdatesState(),
    subtitles: SubtitleSettings = SubtitleSettings(),
    subtitleActions: SubtitleActions = SubtitleActions(),
    account: AccountSettings = AccountSettings(),
    fromPhone: FromPhone = FromPhone(),
    report: ReportBug = ReportBug(),
    appUpdates: AppUpdates = AppUpdates(),
    phones: PairedPhones = PairedPhones(),
    about: AboutSettings = AboutSettings(),
    // Account's Run setup again, and the row, for focus to come back to once setup is done.
    onRunSetup: () -> Unit = {},
    runSetup: FocusRequester = remember { FocusRequester() },
) = RememberFocus { focus ->
    val shown = rememberSaveable { mutableStateOf(start) }
    var subtitlesOpen by rememberSaveable { mutableStateOf(false) }
    if (subtitlesOpen) {
        SubtitlesPage(subtitles, subtitleActions) {
            // Back on Settings, focus goes back to the row that opened the page.
            focus.restoring = SUBTITLES_ENTRY_TAG
            subtitlesOpen = false
        }
    } else {
        SettingsPage(
            settings,
            focus,
            onChoose,
            onTick,
            sources,
            sourceActions,
            shown,
            checks,
            updates,
            subtitles,
            account,
            fromPhone,
            report,
            appUpdates,
            phones,
            about,
            onRunSetup,
            runSetup,
        ) {
            subtitlesOpen = true
        }
    }
}

@Composable
private fun SettingsPage(
    settings: Settings,
    focus: FocusMemory,
    onChoose: (Setting, value: Any) -> Unit,
    onTick: (TickList, item: Any, on: Boolean) -> Unit,
    sources: SourcesState,
    sourceActions: SourceActions,
    shownState: MutableState<SettingsCategory>,
    checks: Map<String, SourceCheck>,
    updates: UpdatesState,
    subtitles: SubtitleSettings,
    account: AccountSettings,
    fromPhone: FromPhone,
    report: ReportBug,
    appUpdates: AppUpdates,
    phones: PairedPhones,
    about: AboutSettings,
    onRunSetup: () -> Unit,
    runSetup: FocusRequester,
    openSubtitles: () -> Unit,
) {
    val colors = NeoTheme.colors
    val dimensions = NeoTheme.dimensions
    var shown by shownState
    var open by rememberSaveable { mutableStateOf<Setting?>(null) }
    // The setting whose panel just closed, to take focus back.
    var closed by remember { mutableStateOf<Setting?>(null) }
    var openTicks by rememberSaveable { mutableStateOf<TickList?>(null) }
    var closedTicks by remember { mutableStateOf<TickList?>(null) }
    val categories = remember { SettingsCategory.entries.associateWith { FocusRequester() } }
    val rows = remember { Setting.entries.associateWith { FocusRequester() } }
    val tickRows = remember { TickList.entries.associateWith { FocusRequester() } }
    // Opened on Sources, as from an episode with no sources, focus goes straight to Add a source (#606).
    val sourcesUi = remember { SourcesUi().apply { toAdd = shown == SettingsCategory.SOURCES } }
    val accountUi = remember { AccountUi() }
    val reportUi = remember { ReportUi() }
    val updatesUi = remember { UpdatesUi() }
    val phonesUi = remember { PhonesUi() }
    val aboutUi = remember { AboutUi() }
    val paired = !phones.state?.phones.isNullOrEmpty()
    // A way to add a source picked before Settings opened starts once the sources and paired phones are read.
    val readToAdd = sources.installed != null && (phones.state == null || phones.state.phones != null)
    LaunchedEffect(readToAdd) {
        val by = sourceActions.adding
        if (!readToAdd || by == null) return@LaunchedEffect
        sourcesUi.add(by, any = !sources.installed.isNullOrEmpty(), paired, sourceActions)
        sourceActions.onAdding()
    }
    LaunchedEffect(Unit) { focus.restoreOr { if (!sourcesUi.toAdd) categories.getValue(shown).requestFocus() } }
    LaunchedEffect(closed) {
        closed?.let { rows.getValue(it).requestFocus() }
        closed = null
    }
    LaunchedEffect(closedTicks) {
        closedTicks?.let { tickRows.getValue(it).requestFocus() }
        closedTicks = null
    }
    // While a deleted past report's Undo shows focused, its keys come first, as with the AniList notice.
    val pastNoticeKeys = remember { NoticeKeys() }
    Box(Modifier.fillMaxSize().onPreviewKeyEvent(pastNoticeKeys::onKey)) {
        AmbientBackdrop(popularArt())
        Text(
            stringResource(R.string.section_settings),
            style = NeoTheme.typography.display.copy(fontSize = 34.sp, lineHeight = 42.sp),
            color = colors.textPrimary,
            modifier = Modifier.padding(start = EdgeX, top = TitleTop),
        )
        // Focus coming in lands on the category shown, not the first. Opened from another screen, the first request can
        // be lost while that screen fades out, and focus then comes in from nowhere.
        Column(
            Modifier
                .padding(start = EdgeX, top = CategoriesTop)
                .width(CategoryWidth)
                .focusProperties { onEnter = { if (!sourcesUi.enterAdd()) categories.getValue(shown).requestFocus() } }
                .focusGroup(),
            verticalArrangement = Arrangement.spacedBy(CategoryGap),
        ) {
            val hidden =
                setOfNotNull(
                    SettingsCategory.PHONES.takeIf { phones.state == null },
                    SettingsCategory.ABOUT.takeIf { about.state == null },
                )
            (SettingsCategory.entries - hidden).forEach { category ->
                Category(
                    category,
                    count =
                        when (category) {
                            SettingsCategory.SOURCES -> updates.updates
                            SettingsCategory.ABOUT -> if (appUpdates.state?.available != null) 1 else 0
                            else -> 0
                        },
                    selected = category == shown,
                    onFocused = { shown = category },
                    modifier =
                        Modifier
                            .focusRequester(categories.getValue(category))
                            .remembersFocus("category-${category.name}")
                            .focusProperties {
                                right =
                                    when (category) {
                                        SettingsCategory.SOURCES -> {
                                            sourcesUi.entry(sources, checks, updates)
                                        }

                                        SettingsCategory.ACCOUNT -> {
                                            accountUi.entry(account)
                                        }

                                        SettingsCategory.PHONES -> {
                                            phonesUi.entry(phones)
                                        }

                                        SettingsCategory.ABOUT -> {
                                            report.past
                                                ?.takeIf { it.open }
                                                ?.rows
                                                ?.firstOrNull()
                                                ?.let { reportUi.pastRow(it.report.code) }
                                                ?: aboutUi.entry(appUpdates, updatesUi)
                                        }

                                        else -> {
                                            category.tickLists
                                                .firstOrNull()
                                                ?.takeUnless { category == SettingsCategory.BROWSING }
                                                ?.let(tickRows::getValue)
                                                ?: rows.getValue(category.settings.first())
                                        }
                                    }
                            },
                )
            }
        }
        // Moving to another category fades the last settings out quickly, then fades the new ones in as they rise a little,
        // so the two never show at once.
        val distance = CategoryRise.unlessMovingLess()
        val rise = with(LocalDensity.current) { distance.roundToPx() }
        val out = dimensions.durationPanelMillis / 3
        val inMillis = dimensions.durationPanelMillis - out
        AnimatedContent(
            targetState = shown,
            modifier =
                Modifier
                    .padding(start = PaneStart)
                    .width(PaneWidth)
                    .focusGroup(),
            transitionSpec = {
                (
                    fadeIn(tween(inMillis, delayMillis = out, easing = dimensions.easeStandard)) +
                        slideInVertically(tween(inMillis, delayMillis = out, easing = dimensions.easeStandard)) { rise }
                ).togetherWith(fadeOut(tween(out))).using(SizeTransform(clip = false))
            },
            label = "category",
        ) { category ->
            val toCategory = Modifier.focusProperties { left = categories.getValue(category) }
            // A setting with two values has no panel: selecting it switches to the other one.
            val settingRows: @Composable (List<Setting>) -> Unit = { shown ->
                shown.forEach { setting ->
                    SettingRow(
                        setting,
                        value = settings[setting],
                        onClick = { if (setting.hasPanel) open = setting else onChoose(setting, setting.other(settings[setting])) },
                        modifier = toCategory.focusRequester(rows.getValue(setting)).remembersFocus("setting-${setting.name}"),
                    )
                }
            }
            val tickListRow: @Composable (TickList) -> Unit = { list ->
                val text = list.text()
                NavRow(
                    stringResource(text.title),
                    stringResource(text.help),
                    tickSummary(list, settings),
                    tickListTag(list),
                    onClick = { openTicks = list },
                    modifier = toCategory.focusRequester(tickRows.getValue(list)).remembersFocus("ticklist-${list.name}"),
                )
            }
            when (category) {
                SettingsCategory.BROWSING -> {
                    SettingsGroups {
                        SettingsGroup(stringResource(R.string.section_home)) {
                            settingRows(listOf(Setting.SPOTLIGHT))
                            tickListRow(TickList.HOME_ROWS)
                            settingRows(listOf(Setting.OPEN_ON))
                        }
                        SettingsGroup(stringResource(R.string.settings_look)) { settingRows(LookSettings) }
                        SettingsGroup(stringResource(R.string.settings_shows)) { settingRows(ShowSettings) }
                    }
                }

                SettingsCategory.PHONES -> {
                    PairedPhonesPane(phones, phonesUi, categories.getValue(category))
                }

                SettingsCategory.ABOUT -> {
                    if (report.past?.open == true) {
                        PastReportsPane(report, reportUi, categories.getValue(category))
                    } else {
                        AboutPane(about, aboutUi, appUpdates, updatesUi, report, reportUi, categories.getValue(category))
                    }
                }

                SettingsCategory.SOURCES -> {
                    SourcesPane(sources, sourcesUi, categories.getValue(category), checks, sourceActions, updates, paired)
                }

                SettingsCategory.ACCOUNT -> {
                    SettingsGroups {
                        AccountList(account, accountUi, categories.getValue(category))
                        if (account.profile != null) {
                            SettingsGroup(stringResource(R.string.settings_account_watching)) {
                                settingRows(category.settings - Setting.CRASH_REPORTS)
                            }
                            // Keeps the next heading off the bottom edge until it's scrolled to, rather than cut in half.
                            Spacer(Modifier)
                        }
                        // Crash reports follow the app, not an account, so they have their own group and show signed
                        // out too.
                        SettingsGroup(stringResource(R.string.settings_account_this_app)) {
                            settingRows(listOf(Setting.CRASH_REPORTS))
                            // What crash reports send is in the privacy policy, a row away (#724).
                            if (about.state != null) LinkRow(AboutLink.PRIVACY, aboutUi, toCategory)
                            // Setup is about the whole app, so it sits with the other app-wide settings.
                            NavRow(
                                stringResource(R.string.settings_run_setup),
                                stringResource(R.string.settings_run_setup_help),
                                "",
                                RUN_SETUP_TAG,
                                onClick = onRunSetup,
                                modifier = toCategory.focusRequester(runSetup).remembersFocus(RUN_SETUP_TAG),
                            )
                        }
                    }
                }

                else -> {
                    SettingsGroups {
                        val playback = category == SettingsCategory.PLAYBACK
                        SettingsGroup(stringResource(if (playback) R.string.settings_playing else category.title)) {
                            category.tickLists.forEach { tickListRow(it) }
                            settingRows(category.settings)
                            if (category == SettingsCategory.SUBTITLES) {
                                NavRow(
                                    stringResource(R.string.settings_subtitles_open),
                                    stringResource(R.string.settings_subtitles_open_help),
                                    stringResource(R.string.subs_summary, lookName(subtitles.look), subtitles.size.percent),
                                    SUBTITLES_ENTRY_TAG,
                                    onClick = openSubtitles,
                                    modifier = toCategory.remembersFocus(SUBTITLES_ENTRY_TAG),
                                )
                            }
                        }
                        if (playback) {
                            SettingsGroup(stringResource(R.string.settings_playback_start)) { settingRows(PlayerDefaults) }
                        }
                    }
                }
            }
        }
        SlidingPanel(open) { setting, active, motion ->
            val close = {
                open = null
                closed = setting
            }
            ChoicesPanel(
                setting,
                value = settings[setting],
                active = active,
                onChoose = { value ->
                    onChoose(setting, value)
                    close()
                },
                onClose = close,
                modifier = motion,
            )
        }
        SlidingPanel(openTicks) { list, active, motion ->
            TickPanel(
                list,
                settings,
                onTick = { item, on -> onTick(list, item, on) },
                onClose = {
                    openTicks = null
                    closedTicks = list
                },
                active = active,
                modifier = motion,
            )
        }
        SourcesPanels(sources, sourcesUi, sourceActions, checks, updates, paired)
        FromPhonePanel(fromPhone)
        if (fromPhone.state?.onBoard == true) FromPhoneBoard(fromPhone)
        // Once Add from my phone closes, focus goes back to the button that led to it.
        val fromPhoneOpen = fromPhone.state != null
        var wasOpen by remember { mutableStateOf(false) }
        LaunchedEffect(fromPhoneOpen) {
            if (!fromPhoneOpen && wasOpen) sourcesUi.addedFrom.requestFocus()
            wasOpen = fromPhoneOpen
        }
        // Clear all in the reports you've sent asks first. Keep them takes focus back to Clear all.
        SlidingPanel(Unit.takeIf { report.past?.open == true && report.past.confirmingClear }) { _, active, _ ->
            ClearPastDialog(
                active,
                onKeep = {
                    reportUi.pastFocus = PastFocus.ClearAll
                    report.pastActions.onKeep()
                },
                onClear = {
                    reportUi.pastFocus = PastFocus.Cleared
                    report.pastActions.onClear()
                },
            )
        }
        // OK on a paired phone asks whether to forget it. Either answer puts focus back in the list.
        SlidingPanel(phones.state?.asking) { phone, active, _ ->
            RemovePhoneDialog(
                phone,
                active,
                onKeep = { phonesUi.keep(phones, phone.id) },
                onRemove = { phonesUi.remove(phones, phone) },
            )
        }
        AccountPanels(account, accountUi)
        AboutPanels(about, aboutUi)
        // Over About only, as a report that's been sent stays until it's closed.
        if (shown == SettingsCategory.ABOUT) {
            UpdatePanels(appUpdates, updatesUi)
            ReportPanels(report, reportUi, aboutUi)
            PastReportPanel(report, reportUi)
        }
        if (report.past?.open == true) PastReportNotice(report.past.deleted, report.pastActions.onUndo, pastNoticeKeys)
    }
}

/**
 * A panel for [open] that fades in with the screen dimming behind it and slides a little way in from the right, and
 * back out. It keeps showing what it was opened for while it goes, and is only [active] until then. [content] puts
 * the motion on the panel.
 */
@Composable
internal fun <T : Any> SlidingPanel(
    open: T?,
    content: @Composable BoxScope.(value: T, active: Boolean, motion: Modifier) -> Unit,
) {
    val dimensions = NeoTheme.dimensions
    var shownFor by remember { mutableStateOf(open) }
    if (open != null) shownFor = open
    val distance = PanelSlide.unlessMovingLess()
    val slideBy = with(LocalDensity.current) { distance.roundToPx() }
    val duration = tween<Float>(dimensions.durationPanelMillis, easing = dimensions.easeStandard)
    val slide = tween<IntOffset>(dimensions.durationPanelMillis, easing = dimensions.easeStandard)
    val fadeAway = tween<Float>(dimensions.durationPanelOutMillis, easing = dimensions.easeExit)
    val slideAway = tween<IntOffset>(dimensions.durationPanelOutMillis, easing = dimensions.easeExit)
    AnimatedVisibility(visible = open != null, modifier = Modifier.fillMaxSize(), enter = fadeIn(duration), exit = fadeOut(fadeAway)) {
        val value = shownFor ?: return@AnimatedVisibility
        val motion =
            Modifier.animateEnterExit(
                enter = slideInHorizontally(slide) { slideBy },
                exit = slideOutHorizontally(slideAway) { slideBy },
            )
        Box(Modifier.fillMaxSize()) { content(value, open != null, motion) }
    }
}

/**
 * A panel over the dimmed screen, named by [title] for TalkBack. Focus stays in it and Back calls [onClose] while it's
 * [active]; once it isn't, as while it slides away, it lets them go.
 */
@Composable
internal fun BoxScope.SidePanel(
    title: String,
    active: Boolean,
    onClose: () -> Unit,
    modifier: Modifier,
    tag: String = SETTINGS_PANEL_TAG,
    gap: Dp = ChoicePanelGap,
    width: Dp = PanelWidth,
    content: @Composable ColumnScope.() -> Unit,
) {
    // Ahead of the navigation's own, so Back closes the panel and stays on Settings.
    BackHandler(enabled = active, onBack = onClose)
    PanelDim()
    NeoPanel(
        modifier
            .testTag(tag)
            .semantics { paneTitle = title }
            .focusProperties { onExit = { if (active) cancelFocusChange() } }
            .focusGroup(),
        gap,
        width,
        content,
    )
}

/** A category: a soft fill when it's the one shown, white when focused. A [count] above 0 shows in a pink badge. */
@Composable
private fun Category(
    category: SettingsCategory,
    count: Int,
    selected: Boolean,
    onFocused: () -> Unit,
    modifier: Modifier,
) {
    val colors = NeoTheme.colors
    Surface(
        selected = selected,
        onClick = onFocused,
        modifier =
            modifier
                .testTag(settingsCategoryTag(category))
                .fillMaxWidth()
                .height(CategoryHeight)
                .onFocusChanged { if (it.isFocused) onFocused() },
        shape = SelectableSurfaceDefaults.shape(RoundedCornerShape(NeoTheme.dimensions.radiusCard)),
        colors =
            SelectableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = colors.textSecondary,
                selectedContainerColor = colors.glassMid,
                selectedContentColor = colors.textPrimary,
                focusedContainerColor = colors.focusFill,
                focusedContentColor = colors.focusText,
                focusedSelectedContainerColor = colors.focusFill,
                focusedSelectedContentColor = colors.focusText,
            ),
        scale = SelectableSurfaceDefaults.scale(focusedScale = 1f),
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = CategoryPadding),
            horizontalArrangement = Arrangement.spacedBy(CategoryIconGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(category.icon, contentDescription = null, modifier = Modifier.size(CategoryIcon))
            Text(
                stringResource(category.title),
                style = NeoTheme.typography.rowTitle,
                modifier = Modifier.weight(1f),
            )
            if (count > 0) {
                val said = pluralStringResource(R.plurals.sources_updates_count, count, count)
                Box(
                    Modifier
                        .background(colors.accentFill, CircleShape)
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                        .clearAndSetSemantics { contentDescription = said },
                ) {
                    Text(
                        count.toString(),
                        style = NeoTheme.typography.captionStrong,
                        color = colors.onAccent,
                    )
                }
            }
        }
    }
}

/** A setting: its name, with a help line under it while it has focus, and its value on the right. */
@Composable
private fun SettingRow(
    setting: Setting,
    value: Any,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val text = setting.text()
    val help = if (value == true && text.helpOn != null) stringResource(text.helpOn) else text.helpText()
    NavRow(stringResource(text.title), help, stringResource(text.label(value)), settingTag(setting), onClick, modifier, on = value == true)
}

/** A [NeoSettingRow] by the names Settings' panes use. */
@Composable
internal fun NavRow(
    title: String,
    help: String,
    value: String,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier,
    chevron: Boolean = value.isEmpty(),
    on: Boolean = false,
) = NeoSettingRow(title, help, onClick, modifier.testTag(tag), value, on, chevron)

/**
 * A setting's choices in a panel on the right, with focus on the current one. Focus stays in the panel until a choice
 * is selected, which calls [onChoose], or Back calls [onClose]. Once it isn't [active], as while it slides away, it
 * lets focus and Back go.
 */
@Composable
private fun BoxScope.ChoicesPanel(
    setting: Setting,
    value: Any,
    onChoose: (value: Any) -> Unit,
    onClose: () -> Unit,
    active: Boolean,
    modifier: Modifier,
) {
    val colors = NeoTheme.colors
    val choices = remember { setting.choices.associateWith { FocusRequester() } }
    val text = setting.text()
    LaunchedEffect(Unit) { choices.getValue(value).requestFocus() }
    SidePanel(stringResource(text.title), active, onClose, modifier) {
        PanelHeading(stringResource(text.title), text.panelHelp?.let { stringResource(it) } ?: text.helpText())
        // Longer lists, such as subtitle languages, scroll to the focused choice.
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(ChoicePanelGap),
        ) {
            setting.choices.forEach { choice ->
                Choice(
                    stringResource(text.label(choice)),
                    text.detail(choice)?.let { stringResource(it) },
                    selected = choice == value,
                    onClick = { onChoose(choice) },
                    modifier =
                        Modifier
                            .testTag(settingChoiceTag(setting, choice))
                            .focusRequester(choices.getValue(choice)),
                )
            }
        }
    }
}

/** One choice, with a check when it's the current one. */
@Composable
internal fun Choice(
    label: String,
    detail: String?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) = NeoOptionRow(label, onClick, modifier, help = detail, ticked = selected)

/** Settings with more than two values pick one in a panel. The rest flip on Select and show their state in the row. */
private val Setting.hasPanel get() = choices.size > 2

/** The value a two-valued setting switches to from [value]. */
private fun Setting.other(value: Any): Any = choices.first { it != value }

/**
 * A setting's name and help line, and [label] names each of its values. With a [helpCount], [help] is a plurals
 * resource filled in with it. [helpOn] replaces the help while it's on, [panelHelp] heads its panel, and [detail]
 * goes under a choice there.
 */
private class SettingText(
    @param:StringRes val title: Int,
    val help: Int,
    val helpCount: Int? = null,
    @param:StringRes val helpOn: Int? = null,
    @param:StringRes val panelHelp: Int? = null,
    val detail: (value: Any) -> Int? = { null },
    val label: (value: Any) -> Int,
)

@Composable
private fun SettingText.helpText() = if (helpCount == null) stringResource(help) else pluralStringResource(help, helpCount, helpCount)

/** For skipping an opening or ending: Ask, Skip on its own or Never. */
private fun skipText(
    @StringRes title: Int,
    @StringRes help: Int,
    @StringRes panelHelp: Int,
) = SettingText(
    title,
    help,
    panelHelp = panelHelp,
    detail = {
        when (it as SkipChoice) {
            SkipChoice.Ask -> R.string.settings_skip_ask_help
            SkipChoice.SkipOnItsOwn -> R.string.settings_skip_on_its_own_help
            SkipChoice.Never -> R.string.settings_skip_never_help
        }
    },
) {
    when (it as SkipChoice) {
        SkipChoice.Ask -> R.string.settings_skip_ask
        SkipChoice.SkipOnItsOwn -> R.string.settings_skip_on_its_own
        SkipChoice.Never -> R.string.settings_skip_never
    }
}

/** For a setting that's on or off, named [on] and [off]. */
private fun switchText(
    @StringRes title: Int,
    @StringRes help: Int,
    @StringRes on: Int,
    @StringRes off: Int,
) = SettingText(title, help) { if (it == true) on else off }

private fun Setting.text() =
    when (this) {
        Setting.UNAIRED_ANIME -> {
            switchText(
                R.string.settings_unaired_anime,
                R.string.settings_unaired_anime_help,
                R.string.settings_shown,
                R.string.settings_hidden,
            )
        }

        Setting.UPCOMING_EPISODES -> {
            switchText(
                R.string.settings_upcoming_episodes,
                R.string.settings_upcoming_episodes_help,
                R.string.settings_shown,
                R.string.settings_hidden,
            )
        }

        Setting.HIDE_SPOILERS -> {
            switchText(
                R.string.settings_hide_spoilers,
                R.string.settings_hide_spoilers_help,
                R.string.settings_on,
                R.string.settings_off,
            )
        }

        Setting.CRASH_REPORTS -> {
            SettingText(R.string.settings_crash_reports, R.string.settings_crash_reports_help) {
                if (it ==
                    true
                ) {
                    R.string.settings_on
                } else {
                    R.string.settings_off
                }
            }
        }

        Setting.SPOTLIGHT -> {
            SettingText(
                R.string.settings_spotlight,
                R.string.settings_spotlight_help,
                panelHelp = R.string.settings_spotlight_panel_help,
                detail = {
                    when (it as SpotlightChoice) {
                        SpotlightChoice.CHANGES -> R.string.settings_spotlight_changes_help
                        SpotlightChoice.STILL -> R.string.settings_spotlight_still_help
                        SpotlightChoice.OFF -> R.string.settings_spotlight_off_help
                    }
                },
            ) {
                when (it as SpotlightChoice) {
                    SpotlightChoice.CHANGES -> R.string.settings_spotlight_changes
                    SpotlightChoice.STILL -> R.string.settings_spotlight_still
                    SpotlightChoice.OFF -> R.string.settings_off
                }
            }
        }

        Setting.OPEN_ON -> {
            SettingText(R.string.settings_open_on, R.string.settings_open_on_help) {
                when (it as StartScreen) {
                    StartScreen.HOME -> R.string.section_home
                    StartScreen.DISCOVER -> R.string.section_discover
                    StartScreen.SCHEDULE -> R.string.section_schedule
                    StartScreen.YOUR_LIST -> R.string.settings_open_on_list
                }
            }
        }

        Setting.TITLE_ARTWORK -> {
            switchText(
                R.string.settings_title_artwork,
                R.string.settings_title_artwork_help,
                R.string.settings_on,
                R.string.settings_off,
            )
        }

        Setting.MOVE_LESS -> {
            switchText(R.string.settings_move_less, R.string.settings_move_less_help, R.string.settings_on, R.string.settings_off)
        }

        Setting.SUB_OR_DUB -> {
            SettingText(R.string.settings_sub_or_dub, R.string.settings_sub_or_dub_help) {
                when (it as SubOrDub) {
                    SubOrDub.SUB -> R.string.settings_sub
                    SubOrDub.DUB -> R.string.settings_dub
                    SubOrDub.BOTH -> R.string.settings_both
                }
            }
        }

        Setting.CHINESE_ANIMATION -> {
            switchText(
                R.string.settings_chinese_animation,
                R.string.settings_chinese_animation_help,
                R.string.settings_on,
                R.string.settings_off,
            )
        }

        Setting.SHORT_EPISODES -> {
            SettingText(R.string.settings_short_episodes, R.plurals.settings_short_episodes_help, ScheduleSettings.SHORT_EPISODE_MINUTES) {
                if (it == true) R.string.settings_on else R.string.settings_off
            }
        }

        Setting.CLOCK -> {
            SettingText(R.string.settings_clock, R.string.settings_clock_help) {
                when (it as ClockChoice) {
                    ClockChoice.DEVICE -> R.string.settings_clock_device
                    ClockChoice.HOURS_12 -> R.string.settings_clock_12
                    ClockChoice.HOURS_24 -> R.string.settings_clock_24
                }
            }
        }

        Setting.WEEK_START -> {
            SettingText(R.string.settings_week_start, R.string.settings_week_start_help) {
                if (it == WeekStart.SUNDAY) R.string.settings_sunday else R.string.settings_monday
            }
        }

        Setting.UPDATE_ANILIST -> {
            SettingText(
                R.string.settings_update_anilist,
                R.string.settings_update_anilist_help,
                panelHelp = R.string.settings_update_anilist_panel_help,
                detail = {
                    when (it as UpdateAniList) {
                        UpdateAniList.ALWAYS -> R.string.settings_update_anilist_always_help
                        UpdateAniList.ASK -> R.string.settings_update_anilist_ask_help
                        UpdateAniList.OFF -> R.string.settings_update_anilist_off_help
                    }
                },
            ) {
                when (it as UpdateAniList) {
                    UpdateAniList.ALWAYS -> R.string.settings_update_anilist_always
                    UpdateAniList.ASK -> R.string.settings_update_anilist_ask
                    UpdateAniList.OFF -> R.string.settings_off
                }
            }
        }

        Setting.PRIVATE_MODE -> {
            SettingText(
                R.string.settings_private_mode,
                R.string.settings_private_mode_help,
                helpOn = R.string.settings_private_mode_on_help,
            ) { if (it == true) R.string.settings_on else R.string.settings_off }
        }

        Setting.SKIP_OPENINGS -> {
            skipText(R.string.settings_skip_openings, R.string.settings_skip_openings_help, R.string.settings_skip_openings_panel_help)
        }

        Setting.SKIP_ENDINGS -> {
            skipText(R.string.settings_skip_endings, R.string.settings_skip_endings_help, R.string.settings_skip_endings_panel_help)
        }

        Setting.NEXT_EPISODE -> {
            SettingText(
                R.string.settings_next_episode,
                R.string.settings_next_episode_help,
                panelHelp = R.string.settings_next_episode_panel_help,
                detail = { if (it == NextEpisode.OFF) R.string.settings_next_episode_off_help else null },
            ) {
                when (it as NextEpisode) {
                    NextEpisode.AFTER_5 -> R.string.settings_next_episode_5
                    NextEpisode.AFTER_10 -> R.string.settings_next_episode_10
                    NextEpisode.AFTER_15 -> R.string.settings_next_episode_15
                    NextEpisode.OFF -> R.string.settings_off
                }
            }
        }

        Setting.REWIND -> {
            SettingText(R.string.settings_rewind, R.string.settings_rewind_help, panelHelp = R.string.settings_rewind_panel_help) {
                when (it as Rewind) {
                    Rewind.OFF -> R.string.settings_off
                    Rewind.S5 -> R.string.settings_rewind_5
                    Rewind.S10 -> R.string.settings_rewind_10
                    Rewind.S15 -> R.string.settings_rewind_15
                }
            }
        }

        Setting.AUDIO -> {
            SettingText(R.string.settings_audio, R.string.settings_audio_help) {
                when (it as AudioDefault) {
                    AudioDefault.SERVER -> R.string.settings_audio_server
                    AudioDefault.JAPANESE -> R.string.settings_audio_japanese
                    AudioDefault.ENGLISH -> R.string.settings_audio_english
                }
            }
        }

        Setting.SUBTITLES -> {
            SettingText(R.string.settings_default_subtitles, R.string.settings_default_subtitles_help) {
                if (it == SubtitlesDefault.ON) R.string.settings_on else R.string.settings_off
            }
        }

        Setting.SUBTITLE_LANGUAGE -> {
            SettingText(R.string.settings_subtitle_language, R.string.settings_subtitle_language_help) {
                when (it as SubtitleLanguage) {
                    SubtitleLanguage.SERVER -> R.string.settings_subtitle_language_server
                    SubtitleLanguage.ENGLISH -> R.string.settings_language_english
                    SubtitleLanguage.SPANISH -> R.string.settings_language_spanish
                    SubtitleLanguage.PORTUGUESE -> R.string.settings_language_portuguese
                    SubtitleLanguage.FRENCH -> R.string.settings_language_french
                    SubtitleLanguage.GERMAN -> R.string.settings_language_german
                    SubtitleLanguage.ITALIAN -> R.string.settings_language_italian
                    SubtitleLanguage.ARABIC -> R.string.settings_language_arabic
                    SubtitleLanguage.RUSSIAN -> R.string.settings_language_russian
                }
            }
        }

        Setting.QUALITY -> {
            SettingText(R.string.settings_quality, R.string.settings_quality_help, panelHelp = R.string.settings_quality_panel_help) {
                when (it as QualityDefault) {
                    QualityDefault.BEST -> R.string.settings_quality_best
                    QualityDefault.P1080 -> R.string.settings_quality_1080
                    QualityDefault.P720 -> R.string.settings_quality_720
                    QualityDefault.P480 -> R.string.settings_quality_480
                }
            }
        }

        Setting.STILL_WATCHING -> {
            SettingText(
                R.string.settings_still_watching,
                R.string.settings_still_watching_help,
                panelHelp = R.string.settings_still_watching_panel_help,
                detail = {
                    when (it as StillWatching) {
                        StillWatching.AFTER_2 -> R.string.settings_still_watching_2_help
                        StillWatching.AFTER_3 -> R.string.settings_still_watching_3_help
                        StillWatching.AFTER_5 -> R.string.settings_still_watching_5_help
                        StillWatching.NEVER -> R.string.settings_still_watching_never_help
                    }
                },
            ) {
                when (it as StillWatching) {
                    StillWatching.AFTER_2 -> R.string.settings_still_watching_2
                    StillWatching.AFTER_3 -> R.string.settings_still_watching_3
                    StillWatching.AFTER_5 -> R.string.settings_still_watching_5
                    StillWatching.NEVER -> R.string.settings_still_watching_never
                }
            }
        }
    }

/**
 * A tick list's items in a panel on the right, with focus on the first. Selecting an item calls [onTick] to tick or
 * untick it, and the panel stays open until Back calls [onClose]. The last format left ticked says it has to stay so,
 * and selecting it does nothing. Once it isn't [active], as while it slides away, it lets focus and Back go.
 */
@Composable
private fun BoxScope.TickPanel(
    list: TickList,
    settings: Settings,
    onTick: (item: Any, on: Boolean) -> Unit,
    onClose: () -> Unit,
    active: Boolean,
    modifier: Modifier,
) {
    val colors = NeoTheme.colors
    val first = remember { FocusRequester() }
    val text = list.text()
    val ticked = settings.ticked(list)
    LaunchedEffect(Unit) { first.requestFocus() }
    SidePanel(stringResource(text.title), active, onClose, modifier) {
        PanelHeading(stringResource(text.title), stringResource(text.panelHelp))
        Column(verticalArrangement = Arrangement.spacedBy(ChoicePanelGap)) {
            list.items.forEachIndexed { index, item ->
                val on = item in ticked
                val locked = settings.isLastTick(list, item)
                val itemText = tickItemText(item)
                TickRow(
                    stringResource(itemText.name),
                    help =
                        when {
                            locked -> stringResource(R.string.settings_keep_one_ticked)
                            itemText.help != null -> stringResource(itemText.help)
                            else -> null
                        },
                    warns = locked,
                    ticked = on,
                    onClick = { if (!locked) onTick(item, !on) },
                    modifier =
                        Modifier
                            .testTag(tickItemTag(list, item))
                            .then(if (index == 0) Modifier.focusRequester(first) else Modifier),
                )
            }
        }
    }
}

/** An item in a tick list: its name, a [help] line under it if it has one, and a tick box. */
@Composable
private fun TickRow(
    name: String,
    help: String?,
    warns: Boolean,
    ticked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val colors = NeoTheme.colors
    NeoRow(
        onClick,
        modifier
            .semantics {
                role = Role.Checkbox
                toggleableState = ToggleableState(ticked)
            },
    ) { focused ->
        Row(
            Modifier.heightIn(min = TickHeight).padding(horizontal = TickPadding, vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val content = LocalContentColor.current
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(name, style = NeoTheme.typography.label, maxLines = 1)
                if (help != null) {
                    val helpColor = if (warns && !focused) colors.warning else content.copy(alpha = 0.72f)
                    Text(help, style = NeoTheme.typography.caption, color = helpColor)
                }
            }
            TickBox(ticked, outline = content.copy(alpha = if (focused) 1f else 0.6f))
        }
    }
}

/** How a tick list's row sums up what's ticked: All, one or two names, a count, or Sub only for no extra releases. */
@Composable
private fun tickSummary(
    list: TickList,
    settings: Settings,
): String =
    when (val summary = list.summary(settings.ticked(list)).counted(list, settings)) {
        TickSummary.All -> {
            stringResource(R.string.settings_ticks_all)
        }

        TickSummary.None -> {
            stringResource(R.string.settings_releases_sub_only)
        }

        is TickSummary.Count -> {
            stringResource(R.string.settings_ticks_count, summary.ticked, summary.of)
        }

        is TickSummary.Names -> {
            val names = summary.items.map { stringResource(tickItemText(it).short) }
            if (names.size == 1) names.single() else stringResource(R.string.settings_ticks_names, names[0], names[1])
        }
    }

/** Rows on Home always says how many there are. */
private fun TickSummary.counted(
    list: TickList,
    settings: Settings,
) = if (list == TickList.HOME_ROWS) TickSummary.Count(settings.ticked(list).size, list.items.size) else this

/** A tick list's name, the help line on its row, and the one in its panel. */
private class TickListText(
    @param:StringRes val title: Int,
    @param:StringRes val help: Int,
    @param:StringRes val panelHelp: Int,
)

private fun TickList.text() =
    when (this) {
        TickList.RELEASES -> {
            TickListText(R.string.settings_releases, R.string.settings_releases_help, R.string.settings_releases_panel_help)
        }

        TickList.FORMATS -> {
            TickListText(R.string.settings_formats, R.string.settings_formats_help, R.string.settings_formats_panel_help)
        }

        TickList.HOME_ROWS -> {
            TickListText(R.string.settings_home_rows, R.string.settings_home_rows_help, R.string.settings_home_rows_panel_help)
        }
    }

/** An item's name in its panel, the [short] one a row sums it up with, and its help line if it has one. */
private class TickItemText(
    @param:StringRes val name: Int,
    @param:StringRes val short: Int = name,
    @param:StringRes val help: Int? = null,
)

private fun tickItemText(item: Any) =
    when (item) {
        is HomeRow -> {
            TickItemText(rowTitles.getValue(item))
        }

        ScheduleRelease.RAW -> {
            TickItemText(R.string.settings_release_raw, R.string.settings_release_raw_short, R.string.settings_release_raw_help)
        }

        ScheduleRelease.DUB -> {
            TickItemText(R.string.settings_release_dub, R.string.settings_dub, R.string.settings_release_dub_help)
        }

        ShowFormat.TV -> {
            TickItemText(R.string.settings_format_tv)
        }

        ShowFormat.TV_SHORT -> {
            TickItemText(R.string.settings_format_tv_short)
        }

        ShowFormat.ONA -> {
            TickItemText(R.string.settings_format_ona)
        }

        ShowFormat.MOVIE -> {
            TickItemText(R.string.settings_format_movie)
        }

        ShowFormat.OVA -> {
            TickItemText(R.string.settings_format_ova)
        }

        ShowFormat.SPECIAL -> {
            TickItemText(R.string.settings_format_special)
        }

        else -> {
            error("$item isn't in a tick list")
        }
    }
