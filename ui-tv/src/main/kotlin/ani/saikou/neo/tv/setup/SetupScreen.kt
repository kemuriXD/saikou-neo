package ani.saikou.neo.tv.setup

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
import ani.saikou.neo.tv.settings.NavRow
import ani.saikou.neo.tv.settings.RowTitle
import ani.saikou.neo.tv.settings.SourceBadge
import ani.saikou.neo.tv.signin.Body
import ani.saikou.neo.tv.signin.Eyebrow
import ani.saikou.neo.tv.signin.ProfileAvatar
import ani.saikou.neo.tv.signin.SignInBoard
import ani.saikou.neo.tv.signin.Small
import ani.saikou.neo.tv.signin.Title
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoButtonRow
import java.io.File

internal const val SETUP_TAG = "setup"

// From the boards (Figma "TV · Start and Home", First-run setup): How you watch and the done screens are 620 dp wide,
// with 596 dp rows: a choice is 62 dp tall, an account or source 68 dp.
private val WideMessage = 620.dp
private val RowWidth = 596.dp
private val ItemHeight = 68.dp
private val ItemShape = RoundedCornerShape(14.dp)
private const val SOURCES_SHOWN = 3

/**
 * What a setup screen puts on a board that waits for a phone, such as Sign in: its [eyebrow], its [title] and its
 * [buttons], whose first is given the focused modifier.
 */
class SetupChrome(
    val eyebrow: String,
    val title: String,
    val buttons: @Composable (first: Modifier) -> Unit,
)

/**
 * What setup's choices and buttons do. [onNext] is Continue and Later, finishing setup on the last screen, [onBack] goes
 * back a screen and is false on the first, and [onSkip] is Skip setup. [onTypeCode] opens Add a source's panel.
 */
class SetupActions(
    val onSubOrDub: (SubOrDub) -> Unit = {},
    val onOpeningsAndEndings: (OpeningsAndEndings) -> Unit = {},
    val onNextEpisode: (NextEpisode) -> Unit = {},
    val onNext: () -> Unit = {},
    val onBack: () -> Boolean = { false },
    val onSkip: () -> Unit = {},
    val onTypeCode: () -> Unit = {},
)

/**
 * First-run setup (#707), over the whole screen: How you watch, Your list and Add a source, each with its usual choice
 * focused so OK alone reaches Home. Your list shows the account once signed in, or else [signIn], the Sign in board
 * with the setup's [SetupChrome]. Add a source shows the sources once there are some, or else [addSource], the board
 * Add from my phone uses, with any panel it opens. That stays while [addingSource], so sources installing one at a time
 * all install. Focus stays in setup, and Back goes back a screen.
 */
@Composable
fun SetupScreen(
    state: SetupState,
    actions: SetupActions,
    signIn: @Composable (SetupChrome) -> Unit,
    addSource: @Composable (SetupChrome) -> Unit,
    modifier: Modifier = Modifier,
    typeCode: FocusRequester = remember { FocusRequester() },
    addingSource: Boolean = false,
) {
    BackHandler { val _ = actions.onBack() }
    Box(
        modifier
            .testTag(SETUP_TAG)
            .fillMaxSize()
            .background(NeoTheme.colors.ink)
            .focusProperties { onExit = { cancelFocusChange() } }
            .focusRestorer()
            .focusGroup(),
    ) {
        val eyebrow = stringResource(R.string.setup_eyebrow, state.step.ordinal + 1, SetupStep.entries.size)
        val skip = @Composable { NeoButton(stringResource(R.string.setup_skip), onClick = actions.onSkip) }
        when (state.step) {
            SetupStep.HOW_YOU_WATCH -> {
                Screen(state.step, WideMessage) {
                    Heading(eyebrow, stringResource(R.string.setup_watch_title), stringResource(R.string.setup_watch_body))
                    HowYouWatch(state, actions, toButtons = it)
                    Buttons(it) {
                        NeoButton(stringResource(R.string.setup_continue), onClick = actions.onNext, modifier = it)
                        skip()
                    }
                }
            }

            SetupStep.YOUR_LIST -> {
                val account = state.account
                if (account == null) {
                    signIn(
                        SetupChrome(eyebrow, stringResource(R.string.setup_list_title)) {
                            NeoButton(stringResource(R.string.setup_later), onClick = actions.onNext, modifier = it)
                            skip()
                        },
                    )
                } else {
                    Screen(account, WideMessage) {
                        Heading(eyebrow, stringResource(R.string.setup_signed_in_title), stringResource(R.string.setup_signed_in_body))
                        Account(account)
                        ListHelp()
                        Buttons(it) {
                            NeoButton(stringResource(R.string.setup_continue), onClick = actions.onNext, modifier = it)
                            skip()
                        }
                    }
                }
            }

            SetupStep.ADD_A_SOURCE -> {
                val sources = state.sources
                // Add another shows the board again, with how many sources there were, until one more is in or Later.
                var another by remember { mutableStateOf<Int?>(null) }
                when {
                    sources == null -> {
                        SignInBoard(message = {}, panel = null)
                    }

                    // The board stays while sources install, as they install one at a time and leaving it stops them.
                    sources.isEmpty() || addingSource || another?.let { sources.size <= it } == true -> {
                        addSource(
                            SetupChrome(eyebrow, stringResource(R.string.setup_source_title)) {
                                NeoButton(
                                    stringResource(R.string.setup_later),
                                    onClick = { if (another != null) another = null else actions.onNext() },
                                    modifier = it,
                                )
                                NeoButton(
                                    stringResource(R.string.setup_type_a_code),
                                    onClick = actions.onTypeCode,
                                    modifier = Modifier.focusRequester(typeCode),
                                )
                                skip()
                            },
                        )
                    }

                    else -> {
                        Screen(sources.size, WideMessage) {
                            Heading(eyebrow, stringResource(R.string.setup_sources_title), stringResource(R.string.setup_sources_body))
                            Sources(sources)
                            Buttons(it) {
                                NeoButton(stringResource(R.string.setup_continue), onClick = actions.onNext, modifier = it)
                                NeoButton(stringResource(R.string.setup_add_another), onClick = { another = sources.size })
                                skip()
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * One of setup's own screens on the Sign in board's background, [width] wide. Its first button takes focus each time
 * [shown] changes, as on Sign in: focus is let go and taken a frame later, so the new button shows it.
 */
@Composable
private fun Screen(
    shown: Any,
    width: Dp,
    content: @Composable ColumnScope.(first: FocusRequester) -> Unit,
) {
    val first = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    SignInBoard(message = { key(shown) { content(first) } }, panel = null, messageWidth = width)
    LaunchedEffect(shown) {
        focusManager.clearFocus()
        withFrameNanos {}
        val _ = runCatching { first.requestFocus() }
    }
}

@Composable
private fun Heading(
    eyebrow: String,
    title: String,
    body: String,
) {
    val colors = NeoTheme.colors
    Text(eyebrow.uppercase(), style = Eyebrow, color = colors.accentText)
    Text(title, style = Title, color = colors.paper)
    Text(body, style = Body, color = colors.textMuted, modifier = Modifier.width(RowWidth))
}

@Composable
private fun Buttons(
    first: FocusRequester,
    content: @Composable (first: Modifier) -> Unit,
) = NeoButtonRow(Modifier.padding(top = 14.dp)) { content(Modifier.focusRequester(first)) }

/** Sub or dub, Openings and endings, and Next episode, which Left and Right (or OK) step through. */
@Composable
private fun HowYouWatch(
    state: SetupState,
    actions: SetupActions,
    toButtons: FocusRequester,
) {
    val settings = state.settings
    val openings = state.openingsAndEndings
    Column(Modifier.width(RowWidth), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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

/** The account this TV is signed in to: its picture or initial and name. */
@Composable
private fun Account(profile: AniListProfile) {
    Item {
        ProfileAvatar(profile, 40.dp, NeoTheme.typography.label)
        ItemText(profile.name, stringResource(R.string.setup_signed_in_detail))
    }
}

/** What Update AniList and Private mode do, in the words Settings uses, as both can stop the list from updating (#780). */
@Composable
private fun ListHelp() {
    val colors = NeoTheme.colors
    Column(Modifier.width(RowWidth).padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
            Text(pluralStringResource(R.plurals.setup_more_sources, more, more), style = Small, color = NeoTheme.colors.textMuted)
        }
    }
}

@Composable
private fun Item(content: @Composable () -> Unit) {
    Row(
        Modifier
            .width(RowWidth)
            .height(ItemHeight)
            .background(NeoTheme.colors.surfaceRaised, ItemShape)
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
        Text(name, style = RowTitle, color = NeoTheme.colors.paper, maxLines = 1)
        Text(detail, style = NeoTheme.typography.caption, color = NeoTheme.colors.textMuted, maxLines = 1)
    }
}
