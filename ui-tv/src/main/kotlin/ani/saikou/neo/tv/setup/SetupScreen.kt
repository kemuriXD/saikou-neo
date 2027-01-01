package ani.saikou.neo.tv.setup

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import ani.saikou.neo.shared.account.AniListProfile
import ani.saikou.neo.shared.playback.SkipChoice
import ani.saikou.neo.shared.settings.NextEpisode
import ani.saikou.neo.shared.settings.SubOrDub
import ani.saikou.neo.shared.setup.OpeningsAndEndings
import ani.saikou.neo.shared.setup.SetupState
import ani.saikou.neo.shared.setup.SetupStep
import ani.saikou.neo.shared.sources.InstalledSource
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.home.AmbientBackdrop
import ani.saikou.neo.tv.home.SpotlightBackdrop
import ani.saikou.neo.tv.settings.NavRow
import ani.saikou.neo.tv.settings.RowTitle
import ani.saikou.neo.tv.settings.SourceBadge
import ani.saikou.neo.tv.signin.ProfileAvatar
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoButtonRow
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.popularArt
import java.io.File

internal const val SETUP_TAG = "setup"

// From the design (Figma "TV · Setup and sign-in"): a short message starts a third of the way down with the logo over it.
// A screen with rows in it starts at the top instead.
private val ContentStart = 80.dp
private val MessageTop = 161.dp
private val LongMessageTop = 125.dp
private val RowsTop = 48.dp
private val MessageWidth = 540.dp
private val RowWidth = 620.dp
private val MarkTop = 48.dp
private val MarkSize = 44.dp
private val DotsTop = 492.dp
private val DotSize = 8.dp
private val DotWide = 28.dp
private val ItemHeight = 68.dp
private val ItemShape = RoundedCornerShape(14.dp)
private const val SOURCES_SHOWN = 3

/**
 * What setup's choices and buttons do. [onNext] moves on, finishing setup on the last screen, [onSignIn] opens Your list,
 * [onBack] goes back a screen and is false on the first, and [onSkip] is Skip setup. [onFromPhone] opens the board a phone
 * sends sources to, and [onTypeCode] opens Add a source's panel.
 */
class SetupActions(
    val onSubOrDub: (SubOrDub) -> Unit = {},
    val onOpeningsAndEndings: (OpeningsAndEndings) -> Unit = {},
    val onNextEpisode: (NextEpisode) -> Unit = {},
    val onNext: () -> Unit = {},
    val onSignIn: () -> Unit = {},
    val onBack: () -> Boolean = { false },
    val onSkip: () -> Unit = {},
    val onFromPhone: () -> Unit = {},
    val onTypeCode: () -> Unit = {},
)

/**
 * First-run setup (#707, #840), over the whole screen: the welcome, How you watch, Add a source and All set, each with its
 * first button focused. Sign in on the welcome opens Your list, which shows the account once
 * signed in, or else [signIn]. Add a source has [addSource] over it, with the panels it opens, and nothing under that
 * while [boardOpen], the board a phone sends to. The message stays while [addingSource], so sources installing one at a
 * time all install. Focus stays in setup, and Back goes back a screen.
 */
@Composable
fun SetupScreen(
    state: SetupState,
    actions: SetupActions,
    signIn: @Composable () -> Unit,
    addSource: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    typeCode: FocusRequester = remember { FocusRequester() },
    addingSource: Boolean = false,
    boardOpen: Boolean = false,
) {
    BackHandler { val _ = actions.onBack() }
    Box(
        modifier
            .testTag(SETUP_TAG)
            .fillMaxSize()
            .background(NeoTheme.colors.bgBase)
            .focusProperties { onExit = { cancelFocusChange() } }
            .focusRestorer()
            .focusGroup(),
    ) {
        when (state.step) {
            SetupStep.WELCOME -> {
                Message(state.step, stringResource(R.string.setup_welcome_title), stringResource(R.string.setup_welcome_body)) {
                    NeoButton(stringResource(R.string.setup_start), onClick = actions.onNext, modifier = it, icon = NeoIcons.Play)
                    val account = if (state.account == null) R.string.setup_sign_in else R.string.list_title
                    NeoButton(stringResource(account), onClick = actions.onSignIn, icon = NeoIcons.Profile)
                    NeoButton(stringResource(R.string.setup_skip), onClick = actions.onSkip)
                }
            }

            SetupStep.YOUR_LIST -> {
                val account = state.account
                if (account == null) signIn() else SignedIn(account, actions)
            }

            SetupStep.HOW_YOU_WATCH -> {
                Rows(state.step, state.step, stringResource(R.string.setup_watch_title), stringResource(R.string.setup_watch_body), {
                    HowYouWatch(state, actions, toButtons = it)
                }) {
                    NeoButton(stringResource(R.string.setup_continue), onClick = actions.onNext, modifier = it)
                    NeoButton(stringResource(R.string.setup_skip), onClick = actions.onSkip)
                }
            }

            SetupStep.ADD_A_SOURCE -> {
                if (!boardOpen) AddASource(state, actions, typeCode, addingSource)
                addSource()
            }

            SetupStep.ALL_SET -> {
                Message(state.step, stringResource(R.string.setup_done_title), stringResource(R.string.setup_done_body)) {
                    NeoButton(stringResource(R.string.setup_start_watching), onClick = actions.onNext, modifier = it, icon = NeoIcons.Play)
                }
            }
        }
    }
}

/** The account the TV just signed in to, with what can stop the list from updating. */
@Composable
private fun SignedIn(
    account: AniListProfile,
    actions: SetupActions,
) = Rows(
    null,
    account,
    stringResource(R.string.sign_in_done_title, account.name),
    stringResource(R.string.setup_signed_in_body),
    {
        Item {
            ProfileAvatar(account, 40.dp, NeoTheme.typography.label)
            ItemText(account.name, stringResource(R.string.setup_signed_in_detail))
        }
        ListHelp()
    },
) { NeoButton(stringResource(R.string.setup_continue), onClick = actions.onNext, modifier = it) }

/** Why the app needs a source and how to add one, or the sources there are. */
@Composable
private fun AddASource(
    state: SetupState,
    actions: SetupActions,
    typeCode: FocusRequester,
    addingSource: Boolean,
) {
    val sources = state.sources ?: return
    // Add another shows the message again, with how many sources there were, until one more is in or Do this later.
    var another by rememberSaveable { mutableStateOf<Int?>(null) }
    // It stays while sources install, as they install one at a time and leaving it stops them.
    if (sources.isEmpty() || addingSource || another?.let { sources.size <= it } == true) {
        Message(state.step, stringResource(R.string.setup_source_title), stringResource(R.string.setup_source_body), LongMessageTop) {
            NeoButton(stringResource(R.string.setup_from_phone), onClick = actions.onFromPhone, modifier = it, icon = NeoIcons.Phone)
            NeoButton(
                stringResource(R.string.setup_type_a_code),
                onClick = actions.onTypeCode,
                modifier = Modifier.focusRequester(typeCode),
                icon = NeoIcons.Keyboard,
            )
            NeoButton(stringResource(R.string.setup_later), onClick = { if (another != null) another = null else actions.onNext() })
        }
    } else {
        Rows(state.step, sources.size, stringResource(R.string.setup_sources_title), stringResource(R.string.setup_sources_body), {
            Sources(sources)
        }) {
            NeoButton(stringResource(R.string.setup_continue), onClick = actions.onNext, modifier = it)
            NeoButton(stringResource(R.string.setup_add_another), onClick = { another = sources.size }, icon = NeoIcons.Add)
        }
    }
}

/** A screen that's only a [title], a [body] and its [buttons], under the logo. The first button takes focus. */
@Composable
private fun Message(
    step: SetupStep,
    title: String,
    body: String,
    top: Dp = MessageTop,
    buttons: @Composable RowScope.(first: Modifier) -> Unit,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    val first = rememberFirstFocus(step)
    SpotlightBackdrop(popularArt(), moving = false)
    Image(
        painterResource(R.drawable.saikou_neo_mark),
        contentDescription = null,
        modifier = Modifier.padding(start = ContentStart, top = MarkTop).size(MarkSize),
    )
    Column(Modifier.padding(start = ContentStart, top = top)) {
        Text(title, style = typography.display, color = colors.textPrimary, modifier = Modifier.width(MessageWidth))
        Text(
            body,
            style = typography.bodyLarge.copy(fontSize = 21.sp, lineHeight = 29.sp),
            color = colors.textSecondary,
            modifier = Modifier.padding(top = 16.dp, bottom = 28.dp).width(MessageWidth),
        )
        NeoButtonRow { buttons(Modifier.focusRequester(first)) }
    }
    Dots(step)
}

/** A screen with [rows] between its [title] and [body] and its [buttons]. The first button takes focus as [shown] changes. */
@Composable
private fun Rows(
    step: SetupStep?,
    shown: Any,
    title: String,
    body: String,
    rows: @Composable ColumnScope.(buttons: FocusRequester) -> Unit,
    buttons: @Composable RowScope.(first: Modifier) -> Unit,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    val first = rememberFirstFocus(shown)
    AmbientBackdrop(popularArt())
    Column(Modifier.padding(start = ContentStart, top = RowsTop).width(RowWidth), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = typography.display, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(body, style = typography.bodyLarge, color = colors.textSecondary, modifier = Modifier.padding(bottom = 10.dp))
        rows(first)
        key(shown) { NeoButtonRow(Modifier.padding(top = 12.dp)) { buttons(Modifier.focusRequester(first)) } }
    }
    step?.let { Dots(it) }
}

/** For a screen's first button, which takes focus as [shown] changes: focus is let go and taken a frame later, so it shows it. */
@Composable
private fun rememberFirstFocus(shown: Any): FocusRequester {
    val first = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(shown) {
        focusManager.clearFocus()
        withFrameNanos {}
        val _ = runCatching { first.requestFocus() }
    }
    return first
}

/** How far along setup is: a dot for each step, wider for this one. */
@Composable
private fun Dots(step: SetupStep) {
    val colors = NeoTheme.colors
    val steps = SetupStep.entries - SetupStep.YOUR_LIST
    val spoken = stringResource(R.string.setup_step, steps.indexOf(step) + 1, steps.size)
    Row(
        Modifier.padding(start = ContentStart, top = DotsTop).clearAndSetSemantics { contentDescription = spoken },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        steps.forEach {
            val current = it == step
            Box(
                Modifier
                    .size(if (current) DotWide else DotSize, DotSize)
                    .background(if (current) colors.textPrimary else colors.lineStrong, CircleShape),
            )
        }
    }
}

/** Sub or dub, Openings and endings, and Next episode, which Left and Right (or OK) step through. */
@Composable
private fun HowYouWatch(
    state: SetupState,
    actions: SetupActions,
    toButtons: FocusRequester,
) {
    val settings = state.settings
    val openings = state.openingsAndEndings
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Choice(
            stringResource(R.string.setup_sub_or_dub),
            stringResource(R.string.settings_sub_or_dub_help),
            SubOrDub.entries,
            settings.subOrDub,
            "setup-sub-or-dub",
            { subOrDubLabel(it) },
            actions.onSubOrDub,
        )
        val custom = openings is OpeningsAndEndings.Custom
        Choice(
            stringResource(R.string.setup_openings_and_endings),
            stringResource(
                if (custom) R.string.setup_openings_and_endings_custom_help else R.string.setup_openings_and_endings_help,
            ),
            state.openingsAndEndingsChoices,
            openings,
            "setup-openings-and-endings",
            { openingsLabel(it) },
            actions.onOpeningsAndEndings,
        )
        Choice(
            stringResource(R.string.setup_next_episode),
            stringResource(R.string.setup_next_episode_help),
            NextEpisode.entries,
            settings.nextEpisode,
            "setup-next-episode",
            { nextEpisodeLabel(it) },
            actions.onNextEpisode,
            // Straight down from the wide row would land on Skip setup.
            Modifier.focusProperties { down = toButtons },
        )
    }
}

/** A row whose [value] is one of [choices]: Right and OK pick the next, Left the one before, going round. */
@Composable
private fun <T> Choice(
    title: String,
    help: String,
    choices: List<T>,
    value: T,
    tag: String,
    label: @Composable (T) -> String,
    onChoose: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val at = choices.indexOf(value).coerceAtLeast(0)
    val step = { by: Int -> onChoose(choices[(at + by).mod(choices.size)]) }
    NavRow(
        title,
        help,
        stringResource(R.string.setup_choice, label(value)),
        tag,
        onClick = { step(1) },
        modifier =
            modifier.onPreviewKeyEvent {
                val by =
                    when (it.key) {
                        Key.DirectionLeft -> -1
                        Key.DirectionRight -> 1
                        else -> return@onPreviewKeyEvent false
                    }
                if (it.type == KeyEventType.KeyDown) step(by)
                true
            },
        chevron = false,
    )
}

@Composable
private fun subOrDubLabel(choice: SubOrDub) =
    stringResource(
        when (choice) {
            SubOrDub.SUB -> R.string.settings_sub
            SubOrDub.DUB -> R.string.settings_dub
            SubOrDub.BOTH -> R.string.settings_both
        },
    )

@Composable
private fun openingsLabel(choice: OpeningsAndEndings) =
    stringResource(
        when (choice) {
            is OpeningsAndEndings.Custom -> {
                R.string.setup_custom
            }

            is OpeningsAndEndings.Both -> {
                when (choice.choice) {
                    SkipChoice.Ask -> R.string.setup_ask
                    SkipChoice.SkipOnItsOwn -> R.string.setup_skip_on_their_own
                    SkipChoice.Never -> R.string.setup_play_them
                }
            }
        },
    )

@Composable
private fun nextEpisodeLabel(choice: NextEpisode) =
    choice.seconds?.let { stringResource(R.string.setup_after_seconds, it) } ?: stringResource(R.string.settings_off)

/** What Update AniList and Private mode do, in the words Settings uses, as both can stop the list from updating (#780). */
@Composable
private fun ListHelp() {
    val colors = NeoTheme.colors
    Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(
            R.string.settings_update_anilist to R.string.settings_update_anilist_help,
            R.string.settings_private_mode to R.string.settings_private_mode_help,
        ).forEach { (name, help) ->
            Column {
                Text(stringResource(name), style = NeoTheme.typography.label, color = colors.textPrimary)
                Text(stringResource(help), style = NeoTheme.typography.caption, color = colors.textSecondary)
            }
        }
    }
}

/** The added sources, the first few of them with a line for the rest. */
@Composable
private fun Sources(sources: List<InstalledSource>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        sources.take(SOURCES_SHOWN).forEach { source ->
            Item {
                SourceBadge(source.name, source.icon?.let(::File))
                ItemText(source.name, stringResource(R.string.sources_version, source.version))
            }
        }
        val more = sources.size - SOURCES_SHOWN
        if (more > 0) {
            Text(
                pluralStringResource(R.plurals.setup_more_sources, more, more),
                style = NeoTheme.typography.body,
                color = NeoTheme.colors.textSecondary,
            )
        }
    }
}

@Composable
private fun Item(content: @Composable () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(ItemHeight)
            .background(NeoTheme.colors.glassLow, ItemShape)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@Composable
private fun ItemText(
    name: String,
    detail: String,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(name, style = RowTitle, color = NeoTheme.colors.textPrimary, maxLines = 1)
        Text(detail, style = NeoTheme.typography.caption, color = NeoTheme.colors.textSecondary, maxLines = 1)
    }
}
