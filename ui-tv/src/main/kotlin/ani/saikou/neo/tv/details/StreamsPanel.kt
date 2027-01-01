package ani.saikou.neo.tv.details

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import ani.saikou.neo.shared.playback.FailReason
import ani.saikou.neo.shared.playback.FoundServer
import ani.saikou.neo.shared.playback.PlayServer
import ani.saikou.neo.shared.playback.ServerEdition
import ani.saikou.neo.shared.playback.ServersState
import ani.saikou.neo.shared.playback.SourceAnswer
import ani.saikou.neo.shared.playback.SourceServers
import ani.saikou.neo.shared.playback.StreamsOutcome
import ani.saikou.neo.shared.playback.shownServerName
import ani.saikou.neo.shared.report.ReportCategory
import ani.saikou.neo.shared.settings.SubOrDub
import ani.saikou.neo.shared.sources.InstalledSource
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.ui.LocalReportThis
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.NeoOptionRow
import ani.saikou.neo.tv.ui.NeoPanel
import ani.saikou.neo.tv.ui.NeoPill
import ani.saikou.neo.tv.ui.PanelDim
import ani.saikou.neo.tv.ui.PanelHeading
import ani.saikou.neo.tv.ui.PillText
import ani.saikou.neo.tv.ui.keepsArrowsIn
import ani.saikou.neo.tv.ui.remembersFocus
import ani.saikou.neo.tv.ui.restoringFocus

internal const val STREAMS_PANEL_TAG = "streams-panel"
internal const val STREAMS_BEST_TAG = "streams-best"
internal const val STREAMS_REPORT_TAG = "streams-report"

internal fun sourceTag(sourceId: String) = "streams-source-$sourceId"

internal fun serverTag(
    sourceId: String,
    serverId: String,
) = "streams-server-$sourceId-$serverId"

/** The pill that shows [subOrDub]: All for both. */
internal fun editionTag(subOrDub: SubOrDub) = "streams-edition-${subOrDub.name.lowercase()}"

private val RowHeight = 62.dp
private val PillGap = 8.dp

/**
 * Where to play an episode from, over the page it was picked on: Best available, then every server the installed sources
 * have, in the order the sources are installed. A source still looking, or with nothing to play, has a row that says so,
 * and one that failed is asked again with [onRetry]. When nothing can play, a dialog says why and offers the next step
 * through [actions]. [title] names the show where a source couldn't find it, and [film] is for one with no episodes.
 *
 * Focus starts on Best available and stays in the panel. [played] is the server the player played last for this episode,
 * which takes focus once it shows. The page gives the panel focus with [focus]. Servers [failed] in the player are marked,
 * and can still be picked (#760).
 */
@Composable
internal fun StreamsPanel(
    state: ServersState,
    episode: Int,
    title: String,
    onPick: (InstalledSource, FoundServer) -> Unit,
    onEdition: (SubOrDub) -> Unit,
    onRetry: (InstalledSource) -> Unit,
    actions: StreamsActions,
    focus: FocusRequester,
    film: Boolean = false,
    played: PlayServer? = null,
    failed: Set<PlayServer> = emptySet(),
) {
    LaunchedEffect(Unit) { actions.onOpen() }
    // Set by See why, which shows each source's reason in place of the dialog.
    var reasons by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        val inside = Modifier.focusRequester(focus).keepsArrowsIn()
        when (val outcome = state.outcome.takeUnless { reasons && it == StreamsOutcome.NothingPlays }) {
            StreamsOutcome.NoSources -> {
                NoSources(actions.onAddFromPhone, actions.onTypeLink, inside)
            }

            StreamsOutcome.NothingPlays -> {
                NothingPlays(state.sources.size, episode, film, actions.onRetry, onReasons = { reasons = true }, inside)
            }

            is StreamsOutcome.MissingEdition -> {
                MissingEdition(episode, outcome.missing, outcome.have, actions.onBack, inside)
            }

            is StreamsOutcome.NotOutYet -> {
                NotOutYet(episode, outcome.airsOn, actions.onBack, inside)
            }

            null -> {
                PanelDim()
                NeoPanel(Modifier.keepsArrowsIn().testTag(STREAMS_PANEL_TAG)) {
                    val looking = state.sources.size - state.answered
                    PanelHeading(
                        if (film) stringResource(R.string.streams_title_film) else stringResource(R.string.streams_title, episode),
                        when {
                            looking > 0 -> pluralStringResource(R.plurals.streams_still_looking, looking, looking)
                            else -> stringResource(R.string.streams_order)
                        },
                    )
                    // Focus asked for by the page goes to the list, past the pills.
                    Servers(state, episode, title, onPick, onEdition, onRetry, played, failed, focus)
                }
            }
        }
    }
}

/** A row in the panel. [key] is its own, and [source] is the id of the source it's about. */
private sealed interface StreamRow {
    val key: String
    val source: String?

    data class Best(
        val from: InstalledSource,
        val server: FoundServer,
    ) : StreamRow {
        override val key = STREAMS_BEST_TAG
        override val source = null
    }

    data class Server(
        val from: InstalledSource,
        val server: FoundServer,
        val failed: Boolean,
    ) : StreamRow {
        override val key = serverTag(from.id, server.id)
        override val source = from.id
    }

    /** A source with no server to show: it's still looking, or [entry] says why. */
    data class NoServers(
        val entry: SourceServers,
    ) : StreamRow {
        override val key = sourceTag(entry.source.id)
        override val source = entry.source.id
    }

    data object Report : StreamRow {
        override val key = STREAMS_REPORT_TAG
        override val source = null
    }
}

private fun ServersState.rows(
    failed: Set<PlayServer>,
    canReport: Boolean,
): List<StreamRow> {
    val rows =
        sources.flatMap { entry ->
            val marked = failed.filter { it.source.id == entry.source.id }.mapTo(mutableSetOf()) { it.server.id }
            groups(entry)
                .all
                .map { StreamRow.Server(entry.source, it, it.id in marked) }
                .ifEmpty { listOf(StreamRow.NoServers(entry)) }
        }
    val servers = rows.filterIsInstance<StreamRow.Server>()
    val best = (servers.firstOrNull { !it.failed } ?: servers.firstOrNull())?.let { StreamRow.Best(it.from, it.server) }
    val report = StreamRow.Report.takeIf { canReport && sources.any { it.answer is SourceAnswer.Failed } }
    return listOfNotNull(best) + rows + listOfNotNull(report)
}

@Composable
private fun ColumnScope.Servers(
    state: ServersState,
    episode: Int,
    title: String,
    onPick: (InstalledSource, FoundServer) -> Unit,
    onEdition: (SubOrDub) -> Unit,
    onRetry: (InstalledSource) -> Unit,
    played: PlayServer?,
    failed: Set<PlayServer>,
    focus: FocusRequester,
) {
    val report = LocalReportThis.current
    val rows = remember(state, failed, report) { state.rows(failed, canReport = report != null) }
    val keys = rows.map { it.key }
    val focusers = remember { mutableMapOf<String, FocusRequester>() }

    fun focusOf(key: String) = focusers.getOrPut(key) { FocusRequester() }
    val listState = rememberLazyListState()
    // The row with focus, or that had it until the list changed under it. Null on the pills.
    var at by remember { mutableStateOf<String?>(null) }
    var moved by remember { mutableStateOf(false) }
    // Coming back, the row that had focus takes it back itself.
    val restoring = restoringFocus()
    val cameBack = remember { restoring }
    val playedKey = played?.let { serverTag(it.source.id, it.server.id) }
    LaunchedEffect(keys, restoring) {
        if (restoring || rows.isEmpty()) return@LaunchedEffect
        if (cameBack && at in keys) moved = true
        val target =
            when {
                // Until the viewer moves, focus follows the server played last, or else Best available, as they turn up.
                !moved -> {
                    playedKey?.takeIf { it in keys } ?: rows.firstOrNull { it.source == played?.source?.id && played != null }?.key
                        ?: keys.first()
                }

                at == null || at in keys -> {
                    null
                }

                // The row went, as when a source asked again finds its servers.
                else -> {
                    rows.firstOrNull { it.source != null && at?.belongsTo(it.source) == true }?.key ?: keys.first()
                }
            }
        if (target == null || (target == at && moved)) return@LaunchedEffect
        listState.scrollToItem(keys.indexOf(target))
        // The list lays its rows out a frame after it's composed.
        withFrameNanos {}
        focusOf(target).requestFocus()
    }
    if (state.hasBothEditions) Pills(state.subOrDub, onEdition) { at = null }
    LazyColumn(
        state = listState,
        modifier =
            Modifier.focusRequester(focus).weight(1f, fill = false).onPreviewKeyEvent {
                if (it.type == KeyEventType.KeyDown) moved = true
                false
            },
        verticalArrangement = Arrangement.spacedBy(StreamRowGap),
    ) {
        items(rows, key = { it.key }) { row ->
            val rowModifier =
                Modifier
                    .focusRequester(focusOf(row.key))
                    .onFocusChanged { if (it.isFocused) at = row.key }
                    // Remembered, so leaving the player comes back to the server played.
                    .remembersFocus("${row.key}-$episode")
                    .testTag(row.key)
            when (row) {
                is StreamRow.Best -> {
                    NeoOptionRow(
                        name = stringResource(R.string.streams_best),
                        help = stringResource(R.string.streams_best_help),
                        icon = NeoIcons.Star,
                        onClick = { onPick(row.from, row.server) },
                        minHeight = RowHeight,
                        modifier = rowModifier,
                    )
                }

                is StreamRow.Server -> {
                    NeoOptionRow(
                        name = shownServerName(row.server.name, row.from.name) ?: stringResource(R.string.server_default),
                        help = serverHelp(row.server, row.from.name, row.failed),
                        icon = if (row.failed) NeoIcons.Warning else NeoIcons.Server,
                        onClick = { onPick(row.from, row.server) },
                        minHeight = RowHeight,
                        modifier = rowModifier,
                    )
                }

                is StreamRow.NoServers -> {
                    val answer = row.entry.answer
                    val again = answer.canAskAgain
                    NeoOptionRow(
                        name = row.entry.source.name,
                        help = row.entry.why(state, title, again),
                        icon = if (answer == SourceAnswer.Looking) NeoIcons.Waiting else NeoIcons.Warning,
                        onClick = { if (again) onRetry(row.entry.source) },
                        minHeight = RowHeight,
                        modifier = rowModifier,
                    )
                }

                StreamRow.Report -> {
                    NeoOptionRow(
                        name = stringResource(R.string.report_this),
                        icon = NeoIcons.Report,
                        onClick = { report?.open(ReportCategory.SOURCE, focusOf(row.key)) },
                        modifier = rowModifier,
                    )
                }
            }
        }
    }
}

// Whether this row's key is one of [source]'s.
private fun String.belongsTo(source: String?) = source != null && (this == sourceTag(source) || startsWith(serverTag(source, "")))

/** Whether any source has both Sub and Dub between them, so there's something to pick between. */
private val ServersState.hasBothEditions: Boolean
    get() {
        val editions = sources.flatMap { (it.answer as? SourceAnswer.Found)?.servers.orEmpty() }.map { it.edition == ServerEdition.DUB }
        return true in editions && false in editions
    }

/** A source that failed can be asked again, unless it said to wait, and so can one that had nothing. */
private val SourceAnswer.canAskAgain: Boolean
    get() =
        when (this) {
            SourceAnswer.Looking -> false
            is SourceAnswer.Failed -> waitSeconds == null
            is SourceAnswer.Found -> servers.isEmpty()
        }

/** "Looking…", or why there's nothing to pick, and that OK asks [again]. */
@Composable
private fun SourceServers.why(
    state: ServersState,
    title: String,
    again: Boolean,
): String {
    val why =
        when (val answer = answer) {
            SourceAnswer.Looking -> stringResource(R.string.streams_looking)
            is SourceAnswer.Failed -> failedText(answer, title)
            is SourceAnswer.Found -> whyNothing(answer, title, state.subOrDub)
        }
    return if (again) stringResource(R.string.streams_ask_again, why) else why
}

@Composable
private fun Pills(
    selected: SubOrDub,
    onEdition: (SubOrDub) -> Unit,
    onFocus: () -> Unit,
) {
    val description = stringResource(R.string.streams_show)
    Row(
        Modifier
            .padding(vertical = PillGap)
            .onFocusChanged { if (it.hasFocus) onFocus() }
            .focusGroup()
            .semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(PillGap),
    ) {
        for ((edition, label) in listOf(
            SubOrDub.BOTH to R.string.streams_all,
            SubOrDub.SUB to R.string.streams_sub,
            SubOrDub.DUB to R.string.streams_dub,
        )) {
            NeoPill(
                onClick = { onEdition(edition) },
                selected = selected == edition,
                modifier = Modifier.testTag(editionTag(edition)),
            ) { Text(stringResource(label), style = PillText) }
        }
    }
}

/** Why [answer] failed, counting down a rate limit's wait while there is one. */
@Composable
private fun failedText(
    answer: SourceAnswer.Failed,
    title: String,
): String {
    val reason = answer.reason
    return failReasonText(if (reason is FailReason.RateLimited) FailReason.RateLimited(answer.waitSeconds) else reason, title)
}

/**
 * Such as "1080p · Sub · 24 min · Source": a server's best quality, its edition, how long its video is and the source it's
 * from. One that [failed] in the player says so first.
 */
@Composable
private fun serverHelp(
    server: FoundServer,
    source: String,
    failed: Boolean,
): String =
    listOfNotNull(
        if (failed) stringResource(R.string.streams_failed) else null,
        server.qualities.firstOrNull()?.let { stringResource(R.string.streams_quality, it) },
        editionName(server.edition),
        server.runtimeMinutes?.let { stringResource(R.string.details_minutes, it) },
        source,
    ).joinToString(" · ")

@Composable
internal fun editionName(edition: ServerEdition) =
    stringResource(
        when (edition) {
            ServerEdition.SUB -> R.string.streams_sub
            ServerEdition.DUB -> R.string.streams_dub
            ServerEdition.HARD_SUB -> R.string.streams_hard_sub
        },
    )

private val StreamRowGap = 6.dp
