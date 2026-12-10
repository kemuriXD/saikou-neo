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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.SelectableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import ani.saikou.neo.shared.about.DocumentPage
import ani.saikou.neo.shared.about.LegalDocument
import ani.saikou.neo.shared.account.AniListProfile
import ani.saikou.neo.shared.catalogue.ShowFormat
import ani.saikou.neo.shared.pairing.TvDiscord
import ani.saikou.neo.shared.playback.SkipChoice
import ani.saikou.neo.shared.settings.AudioDefault
import ani.saikou.neo.shared.settings.NextEpisode
import ani.saikou.neo.shared.settings.QualityDefault
import ani.saikou.neo.shared.settings.Rewind
import ani.saikou.neo.shared.settings.ScheduleRelease
import ani.saikou.neo.shared.settings.ScheduleSettings
import ani.saikou.neo.shared.settings.Setting
import ani.saikou.neo.shared.settings.Settings
import ani.saikou.neo.shared.settings.StillWatching
import ani.saikou.neo.shared.settings.SubOrDub
import ani.saikou.neo.shared.settings.SubtitleLanguage
import ani.saikou.neo.shared.settings.SubtitleSettings
import ani.saikou.neo.shared.settings.SubtitlesDefault
import ani.saikou.neo.shared.settings.TickList
import ani.saikou.neo.shared.settings.TickSummary
import ani.saikou.neo.shared.settings.UpdateAniList
import ani.saikou.neo.shared.settings.get
import ani.saikou.neo.shared.settings.isLastTick
import ani.saikou.neo.shared.settings.summary
import ani.saikou.neo.shared.settings.ticked
import ani.saikou.neo.shared.sources.SourceCheck
import ani.saikou.neo.shared.sources.SourcesState
import ani.saikou.neo.shared.sources.UpdatesState
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.player.lookName
import ani.saikou.neo.tv.signin.ProfileAvatar
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.FocusMemory
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.NoticeKeys
import ani.saikou.neo.tv.ui.RememberFocus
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

/** The groups on the left of Settings, each with a line on what it covers and its settings, after any tick lists. */
enum class SettingsCategory(
    @param:StringRes val title: Int,
    @param:StringRes val intro: Int,
    val settings: List<Setting>,
    val tickLists: List<TickList> = emptyList(),
) {
    BROWSING(
        R.string.settings_browsing,
        R.string.settings_browsing_intro,
        listOf(Setting.UNAIRED_ANIME, Setting.UPCOMING_EPISODES, Setting.HIDE_SPOILERS),
    ),
    SCHEDULE(
        R.string.settings_schedule,
        R.string.settings_schedule_intro,
        listOf(Setting.CHINESE_ANIMATION, Setting.SHORT_EPISODES),
        listOf(TickList.RELEASES, TickList.FORMATS),
    ),
    PLAYBACK(
        R.string.settings_playback,
        R.string.settings_playback_intro,
        listOf(
            Setting.SKIP_OPENINGS,
            Setting.SKIP_ENDINGS,
            Setting.NEXT_EPISODE,
            Setting.STILL_WATCHING,
            Setting.SUB_OR_DUB,
            Setting.REWIND,
        ),
    ),

    // Opens its own page for the look, then lists its settings.
    SUBTITLES(R.string.settings_subtitles, R.string.settings_subtitles_intro, listOf(Setting.SUBTITLES, Setting.SUBTITLE_LANGUAGE)),

    // Lists the installed sources rather than settings.
    SOURCES(R.string.settings_sources, R.string.settings_sources_intro, emptyList()),

    // Shows the AniList account, or Sign in with your phone. Signed in, these settings follow it (ADR 0053).
    ACCOUNT(
        R.string.settings_account,
        R.string.settings_account_intro,
        listOf(Setting.UPDATE_ANILIST, Setting.PRIVATE_MODE, Setting.CRASH_REPORTS),
    ),

    // The phones that can reach this TV, each with Remove (ADR 0044).
    PHONES(R.string.settings_phones, R.string.settings_phones_intro, emptyList()),

    // Sends a bug report (#99). Hidden in builds that can't send one.
    REPORT(R.string.settings_report, R.string.report_intro, emptyList()),

    // In-app updates (#78). Hidden in builds that don't check.
    UPDATES(R.string.settings_updates, R.string.settings_updates_intro, emptyList()),

    // The version and the documents that come with the app (#724).
    ABOUT(R.string.settings_about, R.string.settings_about_intro, emptyList()),
}

// Playback lists these under "When an episode starts", after its other settings.
private val PlayerDefaults = listOf(Setting.AUDIO, Setting.QUALITY)

// From the design, less the rail: the title sits on the safe area and both panes start 80 dp down. Categories are
// 220 dp wide from the margin, and the settings start 248 dp after it and run to the safe area.
private val PaneTop = 80.dp
private val CategoryWidth = 220.dp
private val SettingsOffset = 248.dp
private val CategoryHeight = 44.dp
private val CategoryPadding = 16.dp
private val CategoryGap = 4.dp
private val RowHeight = 62.dp
private val RowPadding = 18.dp
private val RowGap = 8.dp
private val RowRadius = 14.dp
private val RowSpacing = 14.dp
private val Chevron = 16.dp
private const val ROW_FOCUS_SCALE = 1.02f
private val FocusGlowColor = Color.White.copy(alpha = 0.3f)

// The choices panel is 360 dp wide on the right, over a dimmed screen, with a shadow off its left edge. Its choices
// are 64 dp tall with a 16 dp radio.
private val PanelWidth = 360.dp
private val PanelPaddingX = 24.dp
private val PanelGap = 10.dp
private val PanelShadow = 40.dp
private const val PANEL_SHADOW_ALPHA = 0.5f
private val ChoiceHeight = 64.dp
private val ChoicePadding = 16.dp
private val Radio = 16.dp

// A tick list's panel is a little wider, with 56 dp rows 6 dp apart.
private val TickPanelWidth = 376.dp
private val TickPanelGap = 12.dp
private val TickHeight = 56.dp
private val TickGap = 6.dp
private val TickPadding = 14.dp
private val TickRadius = 12.dp
private const val SCRIM_ALPHA = 0.55f

// A category's settings rise this far as they fade in.
private val CategoryRise = 12.dp

// The panel slides in a quarter of its width as it fades in.
private const val PANEL_SLIDE_PART = 4

/**
 * Settings: categories on the left and the shown one's settings on the right, each with its value.
 * Resting on a category shows its settings; Right goes into them and Left comes back. Selecting a setting opens its
 * choices in a panel, and selecting one there calls [onChoose] with it. A tick list opens its items in a panel, where
 * selecting one calls [onTick] to tick or untick it. Sources lists the installed [sources], and adds and
 * removes them through [sourceActions], which also check them, with each source's check in [checks]. Subtitles opens
 * a page of its own for [subtitles], changed through [subtitleActions]. It opens on [start]. Sources shows how many
 * [updates] there are beside it. Updates, in builds that check, shows [appUpdates] (#78). About shows [about] and opens
 * its documents as a page of their own, as Account's privacy policy row does (#724).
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
    // The row a document was opened from, for focus to go back to.
    var documentFrom by rememberSaveable { mutableStateOf<String?>(null) }
    val document = about.state?.open
    if (document != null) {
        DocumentScreen(document, about.state.page ?: DocumentPage.Loading) {
            focus.restoring = documentFrom
            about.onClose()
        }
    } else if (subtitlesOpen) {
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
            { opened, from ->
                documentFrom = from
                about.onOpen(opened)
            },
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
    openDocument: (LegalDocument, from: String) -> Unit,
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
    val subtitlesEntry = remember { FocusRequester() }
    val accountUi = remember { AccountUi() }
    val reportUi = remember { ReportUi() }
    val updatesUi = remember { UpdatesUi() }
    val phonesUi = remember { PhonesUi() }
    val aboutEntry = remember { FocusRequester() }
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
    Box(Modifier.fillMaxSize().background(colors.ink).onPreviewKeyEvent(pastNoticeKeys::onKey)) {
        Text(
            stringResource(R.string.section_settings),
            style = ScreenTitle,
            color = colors.paper,
            modifier = Modifier.padding(start = dimensions.gridMargin, top = dimensions.safeY),
        )
        // Focus coming in lands on the category shown, not the first. Opened from another screen, the first request can
        // be lost while that screen fades out, and focus then comes in from nowhere.
        Column(
            Modifier
                .padding(start = dimensions.gridMargin, top = PaneTop)
                .width(CategoryWidth)
                .focusProperties { onEnter = { if (!sourcesUi.enterAdd()) categories.getValue(shown).requestFocus() } }
                .focusGroup(),
            verticalArrangement = Arrangement.spacedBy(CategoryGap),
        ) {
            val hidden =
                setOfNotNull(
                    SettingsCategory.PHONES.takeIf { phones.state == null },
                    SettingsCategory.REPORT.takeIf { report.state == null },
                    SettingsCategory.UPDATES.takeIf {
                        appUpdates.state ==
                            null
                    },
                    SettingsCategory.ABOUT.takeIf { about.state == null },
                )
            (SettingsCategory.entries - hidden).forEach { category ->
                Category(
                    category,
                    count =
                        when (category) {
                            SettingsCategory.SOURCES -> updates.updates
                            SettingsCategory.UPDATES -> if (appUpdates.state?.available != null) 1 else 0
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
                                        SettingsCategory.SUBTITLES -> {
                                            subtitlesEntry
                                        }

                                        SettingsCategory.ACCOUNT -> {
                                            accountUi.signIn
                                        }

                                        SettingsCategory.PHONES -> {
                                            phonesUi.entry(phones)
                                        }

                                        SettingsCategory.REPORT -> {
                                            reportUi.entry(report)
                                        }

                                        SettingsCategory.UPDATES -> {
                                            updatesUi.entry(appUpdates)
                                        }

                                        SettingsCategory.ABOUT -> {
                                            aboutEntry
                                        }

                                        else -> {
                                            category.tickLists.firstOrNull()?.let(tickRows::getValue)
                                                ?: category.settings.firstOrNull()?.let(rows::getValue)
                                                ?: sourcesUi.addSource
                                        }
                                    }
                            },
                )
            }
        }
        // Moving to another category fades the last settings out quickly, then fades the new ones in as they rise a little,
        // so the two never show at once.
        val rise = with(LocalDensity.current) { CategoryRise.roundToPx() }
        val out = dimensions.durationPanelMillis / 3
        val inMillis = dimensions.durationPanelMillis - out
        AnimatedContent(
            targetState = shown,
            modifier =
                Modifier
                    .padding(start = dimensions.gridMargin + SettingsOffset, end = dimensions.safeX, top = PaneTop)
                    .focusGroup(),
            transitionSpec = {
                (
                    fadeIn(tween(inMillis, delayMillis = out, easing = dimensions.easeStandard)) +
                        slideInVertically(tween(inMillis, delayMillis = out, easing = dimensions.easeStandard)) { rise }
                ).togetherWith(fadeOut(tween(out))).using(SizeTransform(clip = false))
            },
            label = "category",
        ) { category ->
            if (category == SettingsCategory.REPORT) {
                ReportPane(report, reportUi, categories.getValue(category))
                return@AnimatedContent
            }
            if (category == SettingsCategory.PHONES) {
                PairedPhonesPane(phones, phonesUi, categories.getValue(category))
                return@AnimatedContent
            }
            if (category == SettingsCategory.UPDATES) {
                UpdatesPane(appUpdates, updatesUi, categories.getValue(category))
                return@AnimatedContent
            }
            if (category == SettingsCategory.ABOUT) {
                AboutPane(about, aboutEntry, categories.getValue(category)) { openDocument(it, aboutDocumentTag(it)) }
                return@AnimatedContent
            }
            if (category == SettingsCategory.SOURCES) {
                SourcesPane(sources, sourcesUi, categories.getValue(category), checks, sourceActions, updates)
                return@AnimatedContent
            }
            // A setting with two values has no panel: selecting it switches to the other one.
            val settingRows: @Composable (List<Setting>) -> Unit = { shown ->
                shown.forEach { setting ->
                    SettingRow(
                        setting,
                        value = settings[setting],
                        onClick = { if (setting.hasPanel) open = setting else onChoose(setting, setting.other(settings[setting])) },
                        modifier =
                            Modifier
                                .focusRequester(rows.getValue(setting))
                                .remembersFocus("setting-${setting.name}")
                                .focusProperties { left = categories.getValue(category) },
                    )
                }
            }
            if (category == SettingsCategory.ACCOUNT) {
                // With MyAnimeList under the account, the watching rows can pass the bottom, so it scrolls like Playback.
                Column(
                    Modifier.padding(bottom = dimensions.safeY).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AccountPane(account, accountUi, categories.getValue(category))
                    if (account.profile != null) {
                        SettingsOverline(R.string.settings_account_watching)
                        settingRows(category.settings - Setting.CRASH_REPORTS)
                    }
                    // Crash reports follow the app, not the AniList account, so they have their own heading and show
                    // signed out too.
                    SettingsOverline(R.string.settings_account_this_app)
                    settingRows(listOf(Setting.CRASH_REPORTS))
                    // What crash reports send is in the privacy policy, a row away (#724).
                    if (about.state != null) {
                        NavRow(
                            stringResource(R.string.about_privacy),
                            stringResource(R.string.settings_crash_reports_privacy_help),
                            "",
                            CRASH_PRIVACY_TAG,
                            onClick = { openDocument(LegalDocument.PRIVACY, CRASH_PRIVACY_TAG) },
                            modifier = Modifier.remembersFocus(CRASH_PRIVACY_TAG).focusProperties { left = categories.getValue(category) },
                        )
                    }
                    // Setup is about the whole app, so it sits with the other app-wide settings, signed in or not.
                    NavRow(
                        stringResource(R.string.settings_run_setup),
                        stringResource(R.string.settings_run_setup_help),
                        "",
                        RUN_SETUP_TAG,
                        onClick = onRunSetup,
                        modifier =
                            Modifier
                                .focusRequester(runSetup)
                                .remembersFocus(RUN_SETUP_TAG)
                                .focusProperties { left = categories.getValue(category) },
                    )
                }
                return@AnimatedContent
            }
            // Playback has more rows than fit, so the list scrolls to the focused one, which stays above the safe area.
            Column(
                Modifier.padding(bottom = dimensions.safeY).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(RowGap),
            ) {
                Text(stringResource(category.intro), style = Intro, color = colors.textMuted, modifier = Modifier.padding(bottom = 6.dp))
                if (category == SettingsCategory.SUBTITLES) {
                    NavRow(
                        stringResource(R.string.settings_subtitles_open),
                        stringResource(R.string.settings_subtitles_open_help),
                        stringResource(R.string.subs_summary, lookName(subtitles.look), subtitles.size.percent),
                        SUBTITLES_ENTRY_TAG,
                        onClick = openSubtitles,
                        modifier =
                            Modifier
                                .focusRequester(subtitlesEntry)
                                .remembersFocus(SUBTITLES_ENTRY_TAG)
                                .focusProperties { left = categories.getValue(category) },
                    )
                }
                category.tickLists.forEach { list ->
                    val text = list.text()
                    NavRow(
                        stringResource(text.title),
                        stringResource(text.help),
                        tickSummary(list, settings),
                        tickListTag(list),
                        onClick = { openTicks = list },
                        modifier =
                            Modifier
                                .focusRequester(tickRows.getValue(list))
                                .remembersFocus("ticklist-${list.name}")
                                .focusProperties { left = categories.getValue(category) },
                    )
                }
                settingRows(category.settings)
                if (category == SettingsCategory.PLAYBACK) {
                    SettingsOverline(R.string.settings_playback_start)
                    settingRows(PlayerDefaults)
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
        SlidingPanel(appUpdates.state?.followed?.takeIf { updatesUi.choosingChannel }) { followed, active, motion ->
            val close = {
                updatesUi.choosingChannel = false
                updatesUi.backToChannel = true
            }
            UpdateChannelPanel(
                followed,
                onChoose = { channel ->
                    appUpdates.onFollow(channel)
                    close()
                },
                onClose = close,
                active = active,
                modifier = motion,
            )
        }
        SourcesPanels(sources, sourcesUi, sourceActions, checks)
        FromPhonePanel(fromPhone)
        if (fromPhone.state?.onBoard == true) FromPhoneBoard(fromPhone)
        // Once Add from my phone closes, focus goes back to it.
        val fromPhoneOpen = fromPhone.state != null
        var wasOpen by remember { mutableStateOf(false) }
        LaunchedEffect(fromPhoneOpen) {
            if (!fromPhoneOpen && wasOpen) sourcesUi.fromPhone.requestFocus()
            wasOpen = fromPhoneOpen
        }
        // Clear all in Past reports asks first. Keep them takes focus back to Clear all.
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
        // Remove on a paired phone asks first. Either answer puts focus back in the list.
        SlidingPanel(phones.state?.asking) { phone, active, _ ->
            RemovePhoneDialog(
                phone,
                active,
                onKeep = { phonesUi.keep(phones, phone.id) },
                onRemove = { phonesUi.remove(phones, phone) },
            )
        }
        // Closed in the same frame either way, so focus can move to Sign in or back to Sign out.
        SlidingPanel(Unit.takeIf { accountUi.asking && account.profile != null }) { _, active, _ ->
            SignOutDialog(
                active,
                onStay = {
                    accountUi.asking = false
                    accountUi.focusNext = accountUi.signOut
                },
                onSignOut = {
                    accountUi.asking = false
                    accountUi.focusNext = accountUi.signIn
                    account.onSignOut()
                },
            )
        }
        SlidingPanel(Unit.takeIf { accountUi.askingMal && account.profile != null && account.malUser != null }) { _, active, _ ->
            RemoveMalDialog(
                active,
                onKeep = {
                    accountUi.askingMal = false
                    accountUi.focusNext = accountUi.removeMal
                },
                onRemove = {
                    accountUi.askingMal = false
                    // The pill goes with it, so focus moves up to Sign out.
                    accountUi.focusNext = accountUi.signOut
                    account.onRemoveMal()
                },
            )
        }
        SlidingPanel(Unit.takeIf { accountUi.askingDiscord && account.profile != null && account.discord is TvDiscord.Connected }) {
            _,
            active,
            _,
            ->
            DisconnectDiscordDialog(
                active,
                onStay = {
                    accountUi.askingDiscord = false
                    accountUi.focusNext = accountUi.disconnectDiscord
                },
                onDisconnect = {
                    accountUi.askingDiscord = false
                    // The pill goes with it, so focus moves up to the row above.
                    accountUi.focusNext = if (account.malUser != null) accountUi.removeMal else accountUi.signOut
                    account.onDisconnectDiscord()
                },
            )
        }
        if (report.past?.open == true) PastReportNotice(report.past.deleted, report.pastActions.onUndo, pastNoticeKeys)
    }
}

/** A heading in capitals over a group of settings. */
@Composable
private fun SettingsOverline(
    @StringRes text: Int,
) = Text(
    stringResource(text).uppercase(),
    style = Overline,
    color = NeoTheme.colors.textFaint,
    modifier = Modifier.padding(top = 4.dp),
)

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
    val duration = tween<Float>(dimensions.durationPanelMillis, easing = dimensions.easeStandard)
    val slide = tween<IntOffset>(dimensions.durationPanelMillis, easing = dimensions.easeStandard)
    AnimatedVisibility(visible = open != null, modifier = Modifier.fillMaxSize(), enter = fadeIn(duration), exit = fadeOut(duration)) {
        val value = shownFor ?: return@AnimatedVisibility
        val motion =
            Modifier.animateEnterExit(
                enter = slideInHorizontally(slide) { it / PANEL_SLIDE_PART },
                exit = slideOutHorizontally(slide) { it / PANEL_SLIDE_PART },
            )
        Box(Modifier.fillMaxSize()) { content(value, open != null, motion) }
    }
}

/**
 * A dialog on the right, [width] wide, over the dimmed screen and named by [title] for TalkBack. Focus stays in it
 * and Back calls [onClose] while it's [active]; once it isn't, as while it slides away, it lets them go.
 */
@Composable
internal fun BoxScope.SidePanel(
    title: String,
    width: Dp,
    active: Boolean,
    onClose: () -> Unit,
    modifier: Modifier,
    tag: String = SETTINGS_PANEL_TAG,
    gap: Dp = PanelGap,
    content: @Composable ColumnScope.() -> Unit,
) {
    // Ahead of the navigation's own, so Back closes the panel and stays on Settings.
    BackHandler(enabled = active, onBack = onClose)
    Box(Modifier.fillMaxSize().background(NeoTheme.colors.scrimPlayer.copy(alpha = SCRIM_ALPHA)))
    Row(modifier.align(Alignment.CenterEnd).fillMaxHeight()) {
        Box(
            Modifier
                .fillMaxHeight()
                .width(PanelShadow)
                .background(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = PANEL_SHADOW_ALPHA)))),
        )
        Column(
            Modifier
                .testTag(tag)
                .fillMaxHeight()
                .width(width)
                .background(NeoTheme.colors.surface)
                .padding(horizontal = PanelPaddingX, vertical = NeoTheme.dimensions.safeY)
                .semantics { paneTitle = title }
                .focusProperties { onExit = { if (active) cancelFocusChange() } }
                .focusGroup(),
            verticalArrangement = Arrangement.spacedBy(gap),
            content = content,
        )
    }
}

internal val ScreenTitle
    @Composable get() = NeoTheme.typography.headline.copy(fontSize = 26.sp, lineHeight = 32.sp)

internal val PaneTitle
    @Composable get() = NeoTheme.typography.titleLarge.copy(fontSize = 22.sp, lineHeight = 28.sp)

// The whole line, so the settings under the intro start where the design has them.
internal val Intro
    @Composable get() = NeoTheme.typography.caption.copy(fontSize = 14.sp, lineHeight = 20.sp, lineHeightStyle = FullLine)

private val FullLine = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

private val Name
    @Composable get() = NeoTheme.typography.label.copy(fontWeight = FontWeight.SemiBold)

internal val Help
    @Composable get() = NeoTheme.typography.caption.copy(fontSize = 12.sp, lineHeight = 16.sp)

/** A category: a soft fill when it's the one shown, paper when focused. A [count] above 0 shows in a pink badge. */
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
        shape = SelectableSurfaceDefaults.shape(CircleShape),
        colors =
            SelectableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = colors.textMuted,
                selectedContainerColor = colors.fillTonal,
                selectedContentColor = colors.paper,
                focusedContainerColor = colors.focus,
                focusedContentColor = colors.onFocus,
                focusedSelectedContainerColor = colors.focus,
                focusedSelectedContentColor = colors.onFocus,
            ),
        scale = SelectableSurfaceDefaults.scale(focusedScale = 1f),
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = CategoryPadding), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(category.title),
                style = NeoTheme.typography.body.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
                modifier = Modifier.weight(1f),
            )
            if (count > 0) {
                val said = pluralStringResource(R.plurals.sources_updates_count, count, count)
                Box(
                    Modifier
                        .background(colors.pink, CircleShape)
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                        .clearAndSetSemantics { contentDescription = said },
                ) {
                    Text(
                        count.toString(),
                        style = NeoTheme.typography.caption.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                        color = colors.onFocus,
                    )
                }
            }
        }
    }
}

/** A setting: its name with a help line under it, and its value with an arrow on the right. */
@Composable
private fun SettingRow(
    setting: Setting,
    value: Any,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val text = setting.text()
    val help = if (value == true && text.helpOn != null) stringResource(text.helpOn) else text.helpText()
    NavRow(stringResource(text.title), help, stringResource(text.label(value)), settingTag(setting), onClick, modifier, setting.hasPanel)
}

/** A row with a [title] and [help] under it, and its [value] with an arrow on the right. */
@Composable
internal fun NavRow(
    title: String,
    help: String,
    value: String,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier,
    chevron: Boolean = true,
) {
    val colors = NeoTheme.colors
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        modifier =
            modifier
                .testTag(tag)
                .fillMaxWidth()
                .height(RowHeight)
                .onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(RowRadius)),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = colors.surface,
                contentColor = colors.paper,
                focusedContainerColor = colors.focus,
                focusedContentColor = colors.onFocus,
                pressedContainerColor = colors.focus,
                pressedContentColor = colors.onFocus,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = ROW_FOCUS_SCALE),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow(FocusGlowColor, NeoTheme.dimensions.glowFocus)),
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = RowPadding),
            horizontalArrangement = Arrangement.spacedBy(RowSpacing),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = Name)
                Text(help, style = Help, color = LocalContentColor.current.copy(alpha = 0.72f))
            }
            val valueColor = if (focused) colors.pinkDeep else colors.pink
            Text(
                value,
                style = NeoTheme.typography.label.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                color = valueColor,
            )
            if (chevron) Icon(NeoIcons.Chevron, contentDescription = null, tint = valueColor, modifier = Modifier.size(Chevron))
        }
    }
}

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
    SidePanel(stringResource(text.title), PanelWidth, active, onClose, modifier) {
        Text(stringResource(text.title), style = PaneTitle, color = colors.paper)
        Text(
            text.panelHelp?.let { stringResource(it) } ?: text.helpText(),
            style = NeoTheme.typography.caption.copy(lineHeight = 19.sp),
            color = colors.textMuted,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        // Longer lists, such as subtitle languages, scroll to the focused choice.
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(PanelGap),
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

/** One choice: a radio, filled when it's the current value, and its name. */
@Composable
internal fun Choice(
    label: String,
    detail: String?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val colors = NeoTheme.colors
    var focused by remember { mutableStateOf(false) }
    Surface(
        selected = selected,
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(ChoiceHeight).onFocusChanged { focused = it.isFocused },
        shape = SelectableSurfaceDefaults.shape(RoundedCornerShape(RowRadius)),
        colors =
            SelectableSurfaceDefaults.colors(
                containerColor = colors.surfaceRaised,
                contentColor = colors.paper,
                selectedContainerColor = colors.surfaceRaised,
                selectedContentColor = colors.paper,
                focusedContainerColor = colors.focus,
                focusedContentColor = colors.onFocus,
                focusedSelectedContainerColor = colors.focus,
                focusedSelectedContentColor = colors.onFocus,
            ),
        scale = SelectableSurfaceDefaults.scale(focusedScale = 1f),
        glow = SelectableSurfaceDefaults.glow(focusedGlow = Glow(FocusGlowColor, NeoTheme.dimensions.glowFocus)),
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = ChoicePadding),
            horizontalArrangement = Arrangement.spacedBy(RowSpacing),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The current value is a thick ring, ink when focused and pink otherwise; the others a thin one.
            val ring =
                when {
                    selected && focused -> colors.onFocus
                    selected -> colors.pink
                    focused -> colors.onFocusMuted
                    else -> colors.outline
                }
            Canvas(Modifier.size(Radio)) {
                val width = (if (selected) 5.dp else 2.dp).toPx()
                drawCircle(ring, radius = (size.minDimension - width) / 2, style = Stroke(width))
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(label, style = Name)
                detail?.let { Text(it, style = Help, color = LocalContentColor.current.copy(alpha = 0.72f)) }
            }
        }
    }
}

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
    SidePanel(stringResource(text.title), TickPanelWidth, active, onClose, modifier, gap = TickPanelGap) {
        Text(stringResource(text.title), style = PaneTitle, color = colors.paper)
        Text(stringResource(text.panelHelp), style = Intro, color = colors.textMuted)
        Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(TickGap)) {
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
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        modifier =
            modifier
                .semantics {
                    role = Role.Checkbox
                    toggleableState = ToggleableState(ticked)
                }.fillMaxWidth()
                .height(TickHeight)
                .onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(TickRadius)),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = colors.surfaceRaised,
                contentColor = colors.paper,
                focusedContainerColor = colors.focus,
                focusedContentColor = colors.onFocus,
                pressedContainerColor = colors.focus,
                pressedContentColor = colors.onFocus,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow(FocusGlowColor, NeoTheme.dimensions.glowFocus)),
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = TickPadding),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val content = LocalContentColor.current
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(name, style = Name, maxLines = 1)
                if (help != null) {
                    val helpColor = if (warns && !focused) colors.warning else content.copy(alpha = 0.72f)
                    Text(help, style = Help, color = helpColor, maxLines = 1)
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
    when (val summary = list.summary(settings.ticked(list))) {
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
    }

/** An item's name in its panel, the [short] one a row sums it up with, and its help line if it has one. */
private class TickItemText(
    @param:StringRes val name: Int,
    @param:StringRes val short: Int = name,
    @param:StringRes val help: Int? = null,
)

private fun tickItemText(item: Any) =
    when (item) {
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
