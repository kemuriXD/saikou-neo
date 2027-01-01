package ani.saikou.neo.tv.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import ani.saikou.neo.shared.sources.ChoiceStatus
import ani.saikou.neo.shared.sources.FromPhoneNote
import ani.saikou.neo.shared.sources.FromPhoneState
import ani.saikou.neo.shared.sources.InstallOutcome
import ani.saikou.neo.shared.sources.PickedSources
import ani.saikou.neo.shared.sources.size
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.signin.BoardCode
import ani.saikou.neo.tv.signin.BoardTile
import ani.saikou.neo.tv.signin.CheckCodeBoard
import ani.saikou.neo.tv.signin.CodeBoard
import ani.saikou.neo.tv.signin.Note
import ani.saikou.neo.tv.signin.ProblemTile
import ani.saikou.neo.tv.signin.Status
import ani.saikou.neo.tv.signin.StatusBoard
import ani.saikou.neo.tv.signin.WorkingBar
import ani.saikou.neo.tv.signin.withBold
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoDialog
import ani.saikou.neo.tv.ui.NeoDialogButtons
import ani.saikou.neo.tv.ui.NeoIcons
import kotlinx.coroutines.delay
import java.net.IDN
import java.net.URI

internal const val FROM_PHONE_TAG = "from-phone"
internal const val FROM_PHONE_PANEL_TAG = "from-phone-panel"

/**
 * Add from my phone (ADR 0042, ADR 0058): its [state], or null while it's closed, and what its buttons do.
 * [onNewCode] gets a new code, [onMatch] is It matches on the TV for the code shown, and [onNoMatch] tells the phone the codes didn't
 * match. [onInstall] installs what arrived, and [onClose] leaves, dropping anything that hasn't been installed. Sources
 * opens it with [SourceActions.onFromPhone].
 */
class FromPhone(
    val state: FromPhoneState? = null,
    val onNewCode: () -> Unit = {},
    val onMatch: (shown: String) -> Unit = {},
    val onNoMatch: () -> Unit = {},
    val onInstall: () -> Unit = {},
    val onClose: () -> Unit = {},
)

/**
 * Lets OK through only when its press began on this screen. The TV's buttons act on OK's release, so without this, OK
 * held on Cancel as the phone moves things on would be let go on Install or It matches, which take focus.
 */
private class OwnPresses {
    private var down = false

    fun filter(event: KeyEvent): Boolean {
        if (event.key != Key.DirectionCenter && event.key != Key.Enter && event.key != Key.NumPadEnter) return false
        if (event.type == KeyEventType.KeyDown) {
            down = true
            return false
        }
        // A release whose press began elsewhere is kept from the button.
        val ours = down
        down = false
        return !ours
    }
}

/** Keeps every key from a panel nobody asked for until none has been pressed for [SETTLE_MILLIS]. */
private class Settling(
    settled: Boolean,
) {
    var settled by mutableStateOf(settled)
    var keys by mutableIntStateOf(0)
        private set

    fun filter(): Boolean {
        if (!settled) keys++
        return !settled
    }
}

internal const val SETTLE_MILLIS = 1_000L

/** Whether [this] shows on the board, rather than in the panel over Sources. */
internal val FromPhoneState.onBoard: Boolean
    get() = this !is FromPhoneState.Confirm && this !is FromPhoneState.Installing

/**
 * The board a phone connects to, over the whole screen like Sign in: the code to scan, then the check code, then what the
 * TV is waiting for or what went wrong. Focus stays on it, and Back leaves.
 */
@Composable
internal fun FromPhoneBoard(fromPhone: FromPhone) {
    val state = fromPhone.state ?: return
    BackHandler(onBack = fromPhone.onClose)
    val confirmed = (state as? FromPhoneState.CheckCode)?.confirmed
    val presses = remember(state::class, confirmed) { OwnPresses() }
    Box(
        Modifier
            .testTag(FROM_PHONE_TAG)
            .fillMaxSize()
            .onPreviewKeyEvent(presses::filter)
            .focusProperties { onExit = { cancelFocusChange() } }
            .focusGroup(),
    ) {
        // As on Sign in: each board's buttons are new, and the first takes focus.
        key(state::class, confirmed) { Board(state, fromPhone) }
    }
}

@Composable
private fun Board(
    state: FromPhoneState,
    fromPhone: FromPhone,
) {
    val cancel: @Composable (Modifier) -> Unit = {
        NeoButton(stringResource(R.string.sign_in_cancel), onClick = fromPhone.onClose, modifier = it)
    }
    val back: @Composable () -> Unit = { NeoButton(stringResource(R.string.from_phone_back), onClick = fromPhone.onClose) }
    val again: @Composable (Int, Modifier) -> Unit = { text, first ->
        NeoButton(stringResource(text), onClick = fromPhone.onNewCode, modifier = first, icon = NeoIcons.Reset)
    }
    when (state) {
        is FromPhoneState.CheckCode -> {
            CheckCode(state, fromPhone, cancel)
        }

        FromPhoneState.Connecting -> {
            StatusBoard(
                stringResource(R.string.sign_in_connecting_title),
                stringResource(R.string.from_phone_connecting_body),
                above = { BoardTile(NeoIcons.Phone) },
                below = { WorkingBar() },
            ) { cancel(it) }
        }

        is FromPhoneState.Picking -> {
            StatusBoard(
                stringResource(R.string.from_phone_picking_title),
                stringResource(R.string.from_phone_picking_body),
                above = { BoardTile(NeoIcons.Phone) },
                below = { Status(stringResource(R.string.from_phone_waiting_sources)) },
            ) { cancel(it) }
        }

        is FromPhoneState.Expired -> {
            StatusBoard(
                stringResource(R.string.sign_in_expired_title),
                stringResource(R.string.sign_in_expired_body),
                above = { ProblemTile(NeoIcons.Waiting) },
            ) {
                again(R.string.sign_in_new_code, it)
                back()
            }
        }

        FromPhoneState.Stopped -> {
            StatusBoard(
                stringResource(R.string.from_phone_stopped_title),
                stringResource(R.string.from_phone_stopped_body),
                above = { ProblemTile(NeoIcons.Warning) },
            ) {
                again(R.string.sign_in_new_code, it)
                back()
            }
        }

        FromPhoneState.NoNetwork -> {
            StatusBoard(
                stringResource(R.string.sign_in_no_network_title),
                stringResource(R.string.from_phone_no_network_body),
                above = { ProblemTile(NeoIcons.WifiOff) },
            ) {
                again(R.string.sign_in_try_again, it)
                back()
            }
        }

        else -> {
            val waiting = state as? FromPhoneState.Waiting
            CodeBoard(
                stringResource(R.string.from_phone_title),
                listOf(
                    AnnotatedString(stringResource(R.string.sign_in_step_1)),
                    withBold(R.string.from_phone_step_2, stringResource(R.string.from_phone_send_a_source)),
                    AnnotatedString(stringResource(R.string.from_phone_step_3)),
                ),
                waiting?.let { BoardCode(it.qrText, it.code, it.secondsLeft) },
                note = { waiting?.note?.let { FromPhoneNoteLine(it) } },
            ) {
                again(R.string.sign_in_new_code, it)
                back()
            }
        }
    }
}

/** The numbers to check, which have to be matched here and on the phone. */
@Composable
private fun CheckCode(
    state: FromPhoneState.CheckCode,
    fromPhone: FromPhone,
    cancel: @Composable (Modifier) -> Unit,
) = CheckCodeBoard(
    state.checkCode,
    stringResource(R.string.from_phone_check_body),
    stringResource(if (state.confirmed) R.string.from_phone_waiting_confirm else R.string.from_phone_check_phone),
) {
    if (state.confirmed) {
        cancel(it)
    } else {
        NeoButton(
            stringResource(R.string.from_phone_it_matches),
            onClick = { fromPhone.onMatch(state.checkCode) },
            modifier = it,
            icon = NeoIcons.Tick,
        )
        // Different numbers mean someone else may be listening, so the phone hears it.
        NeoButton(
            stringResource(R.string.from_phone_different),
            onClick = {
                fromPhone.onNoMatch()
                fromPhone.onClose()
            },
            icon = NeoIcons.Cross,
        )
    }
}

/**
 * What the phone sent, in the middle of the dimmed screen: each source as the TV sees it, new, an update, already installed or not for this
 * app, and Install for the ones that can be, with No thanks. While they install, each says how it went, one at a time,
 * and once all have been tried, Done.
 *
 * From a [pairedPhone], named in the title, it opens over any screen without being asked for (#773). So it starts on
 * No thanks and ignores the remote until it's been still for a moment, as presses may be on their way to that screen.
 */
@Composable
internal fun BoxScope.FromPhonePanel(
    fromPhone: FromPhone,
    pairedPhone: String? = null,
) {
    val state = fromPhone.state?.takeUnless { it.onBoard }
    SlidingPanel(state) { shown, active, _ ->
        val picked =
            when (shown) {
                is FromPhoneState.Confirm -> shown.picked
                is FromPhoneState.Installing -> shown.picked
                else -> return@SlidingPanel
            }
        val statuses = (shown as? FromPhoneState.Confirm)?.statuses
        val toInstall = (shown as? FromPhoneState.Confirm)?.toInstall ?: 0
        val outcomes = (shown as? FromPhoneState.Installing)?.outcomes
        val going = outcomes != null && outcomes.any { it == null }
        val presses = remember(outcomes == null, going) { OwnPresses() }
        // One button always has focus: Install or Cancel, then a resting Installing, then Done.
        val first = remember { FocusRequester() }
        val settling = remember { Settling(settled = pairedPhone == null) }
        LaunchedEffect(settling.keys) {
            delay(SETTLE_MILLIS)
            settling.settled = true
        }
        val only = (picked as? PickedSources.FromList)?.sources?.singleOrNull()
        val title =
            when {
                pairedPhone == null -> stringResource(R.string.from_phone_panel_title)
                only != null -> stringResource(R.string.from_phone_panel_from_one, pairedPhone, only.name)
                else -> stringResource(R.string.from_phone_panel_from, pairedPhone)
            }
        // Ahead of the navigation's own. Back cancels before Install and closes once all are tried. While they install,
        // it waits. It gets here past the keys' filter when it's pressed before a button has focus.
        BackHandler(enabled = active) { if (!going && !settling.filter()) fromPhone.onClose() }
        NeoDialog(
            title,
            Modifier
                .testTag(FROM_PHONE_PANEL_TAG)
                .onPreviewKeyEvent { settling.filter() || presses.filter(it) }
                .focusProperties { onExit = { if (active) cancelFocusChange() } }
                .focusGroup(),
            body = panelBody(picked, outcomes, toInstall),
            icon = NeoIcons.Puzzle,
        ) {
            // The list scrolls under the buttons, and Up goes through each source, so all of them can be read.
            Column(
                Modifier.padding(top = 4.dp).heightIn(max = SentListHeight).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rows(picked).forEachIndexed { index, (name, version) ->
                    val meta =
                        when {
                            outcomes == null -> arrivingMeta(version, statuses?.getOrNull(index)).from(otherSite(picked, index))
                            else -> outcomeMeta(outcomes[index], outcomes.indexOfFirst { it == null } == index)
                        }
                    PhoneRow(name, meta.first, warn = meta.second)
                }
            }
            key(outcomes == null, going) {
                NeoDialogButtons(Modifier.padding(top = NeoTheme.dimensions.space3)) {
                    val focused = Modifier.focusRequester(first)
                    when {
                        outcomes == null && toInstall > 0 -> {
                            NeoButton(
                                pluralStringResource(R.plurals.from_phone_install, toInstall, toInstall),
                                onClick = fromPhone.onInstall,
                                icon = NeoIcons.Add,
                                modifier = if (pairedPhone == null) focused else Modifier,
                            )
                            NeoButton(
                                stringResource(R.string.from_phone_no_thanks),
                                onClick = fromPhone.onClose,
                                modifier = if (pairedPhone == null) Modifier else focused,
                            )
                        }

                        outcomes == null -> {
                            NeoButton(stringResource(R.string.sources_close), onClick = fromPhone.onClose, modifier = focused)
                        }

                        going -> {
                            NeoButton(stringResource(R.string.from_phone_installing_button), onClick = {}, modifier = focused)
                        }

                        else -> {
                            NeoButton(stringResource(R.string.from_phone_done), onClick = fromPhone.onClose, modifier = focused)
                        }
                    }
                }
                LaunchedEffect(Unit) { first.requestFocus() }
            }
        }
    }
}

/** Each source's name and version, or for a link to one APK, the file's name and site. */
@Composable
private fun rows(picked: PickedSources): List<Pair<String, String?>> =
    when (picked) {
        is PickedSources.FromList -> {
            picked.sources.map { it.name to it.version }
        }

        is PickedSources.OneApk -> {
            val file = pathEnd(picked.apk)
            val site = shortSite(host(picked.apk))
            listOf((if (file.isEmpty()) site else stringResource(R.string.from_phone_apk_from, file, site)) to null)
        }
    }

/** The site [link] is on, so the TV says where the code comes from. Look-alike letters show in their coded form. */
private fun host(link: String): String {
    val host = runCatching { URI(link).host }.getOrNull() ?: link.substringAfter("://").substringBefore('/')
    return runCatching { IDN.toASCII(host) }.getOrDefault(host)
}

/** A long site loses its start, since its end says whose it is. */
private fun shortSite(site: String): String = if (site.length <= MAX_HOST) site else "…" + site.takeLast(MAX_HOST)

/** The site the source at [index] downloads from when it isn't the list's, which the panel names above. */
private fun otherSite(
    picked: PickedSources,
    index: Int,
): String? =
    (picked as? PickedSources.FromList)?.let { list ->
        host(list.sources[index].apk).takeIf { it != host(list.list) }?.let(::shortSite)
    }

/** [this] with the [site] the source comes from, if there's one to name. */
@Composable
private fun Pair<String, Boolean>.from(site: String?): Pair<String, Boolean> =
    if (site == null || second) this else stringResource(R.string.from_phone_row_site, site, first) to false

/** The last part of [link]'s path, decoded, leaving out any query. Hidden characters and long names are cut out. */
private fun pathEnd(link: String): String =
    runCatching { URI(link).path }
        .getOrNull()
        .orEmpty()
        .trimEnd('/')
        .substringAfterLast('/')
        .filterNot { it.isISOControl() || it.category in HIDDEN }
        .take(MAX_FILE_NAME)

// Room for three sources. More than that scroll.
private val SentListHeight = 184.dp

private val HIDDEN = setOf(CharCategory.FORMAT, CharCategory.LINE_SEPARATOR, CharCategory.PARAGRAPH_SEPARATOR)
private const val MAX_FILE_NAME = 40
private const val MAX_HOST = 32

@Composable
private fun panelBody(
    picked: PickedSources,
    outcomes: List<InstallOutcome?>?,
    toInstall: Int,
): String {
    val total = picked.size
    return when {
        outcomes == null && toInstall == 0 -> {
            stringResource(R.string.from_phone_nothing_to_install)
        }

        outcomes == null -> {
            val from = (picked as? PickedSources.FromList)?.list ?: (picked as PickedSources.OneApk).apk
            pluralStringResource(R.plurals.from_phone_sent, total, total, shortSite(host(from)))
        }

        outcomes.any { it == null } -> {
            stringResource(R.string.from_phone_installing, outcomes.indexOfFirst { it == null } + 1, total)
        }

        else -> {
            val done = outcomes.count { it is InstallOutcome.Installed }
            pluralStringResource(R.plurals.from_phone_installed, total, done, total)
        }
    }
}

/**
 * What arriving at [version] means here, from the TV's own [status]: new, an update, already installed or not for this
 * app. A link to one APK has neither, and is checked as it installs. True when it can't be installed.
 */
@Composable
private fun arrivingMeta(
    version: String?,
    status: ChoiceStatus?,
): Pair<String, Boolean> =
    when {
        version == null || status == null -> stringResource(R.string.from_phone_one_apk) to false
        status is ChoiceStatus.Update -> stringResource(R.string.sources_update, status.from, version) to false
        status == ChoiceStatus.AddAgain -> stringResource(R.string.from_phone_add_again, version) to false
        status == ChoiceStatus.Installed -> stringResource(R.string.from_phone_already) to true
        status is ChoiceStatus.CantUse -> stringResource(status.problem.short) to true
        else -> stringResource(R.string.from_phone_new, version) to false
    }

/** How one source went, or that it's installing or waiting its turn. True when it went wrong. */
@Composable
private fun outcomeMeta(
    outcome: InstallOutcome?,
    current: Boolean,
): Pair<String, Boolean> =
    when (outcome) {
        null -> stringResource(if (current) R.string.from_phone_row_installing else R.string.from_phone_row_waiting) to false
        is InstallOutcome.Installed -> stringResource(R.string.sources_installed_version, outcome.source.version) to false
        is InstallOutcome.CantUse -> stringResource(outcome.problem.short) to true
        InstallOutcome.AlreadyInstalled -> stringResource(R.string.from_phone_already) to false
        InstallOutcome.NotDownloaded -> stringResource(R.string.from_phone_not_downloaded) to true
        InstallOutcome.NotTheSource -> stringResource(R.string.from_phone_not_the_source) to true
    }

/** A source in the panel: its letter, name and how it stands. Focus can rest on it, so a long list scrolls. */
@Composable
private fun PhoneRow(
    name: String,
    meta: String,
    warn: Boolean,
) {
    val colors = NeoTheme.colors
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .background(if (focused) colors.lineSoft else colors.bgHigh, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SourceBadge(name, null, colors.bgRaised)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(name, style = RowTitle, color = colors.textPrimary, maxLines = 1)
            Text(meta, style = Small, color = if (warn) colors.warning else colors.textSecondary)
        }
    }
}

/** Why the last phone left the board, in this board's words rather than Sign in's. */
@Composable
private fun FromPhoneNoteLine(note: FromPhoneNote) {
    val reason =
        when (note) {
            FromPhoneNote.CodesDontMatch -> R.string.from_phone_note_no_match
            FromPhoneNote.ClosedOnPhone -> R.string.from_phone_note_closed
            FromPhoneNote.PhoneTookTooLong -> R.string.from_phone_note_phone_too_long
            FromPhoneNote.TvTookTooLong -> R.string.from_phone_note_tv_too_long
            FromPhoneNote.CouldntUse -> R.string.from_phone_note_couldnt_use
            FromPhoneNote.LostConnection -> R.string.from_phone_note_lost
        }
    Note(stringResource(reason), stringResource(R.string.from_phone_note_scan_again), lost = note == FromPhoneNote.LostConnection)
}
