package ani.saikou.neo.tv.details

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ani.saikou.neo.extension.api.Server
import ani.saikou.neo.shared.catalogue.AirDate
import ani.saikou.neo.shared.playback.ANSWER_WITHIN
import ani.saikou.neo.shared.playback.FailReason
import ani.saikou.neo.shared.playback.ServerEdition
import ani.saikou.neo.shared.playback.SourceAnswer
import ani.saikou.neo.shared.report.ReportCategory
import ani.saikou.neo.shared.settings.SubOrDub
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoDialog
import ani.saikou.neo.tv.ui.NeoDialogButtons
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.ReportThisButton

internal const val STREAMS_TRY_AGAIN_TAG = "streams-try-again"
internal const val STREAMS_BACK_TAG = "streams-back"
internal const val STREAMS_TYPE_LINK_TAG = "streams-type-link"
internal const val STREAMS_FROM_PHONE_TAG = "streams-add-source"
internal const val STREAMS_SEE_WHY_TAG = "streams-see-why"

/**
 * What can be done when nothing plays: ask again, go back to the episodes, or add a source in Settings. [onOpen] runs
 * each time the episode's servers open.
 */
internal data class StreamsActions(
    val onRetry: () -> Unit = {},
    val onBack: () -> Unit = {},
    val onAddFromPhone: () -> Unit = {},
    val onTypeLink: () -> Unit = {},
    val onOpen: () -> Unit = {},
)

// From the design.
private val TroubleWidth = 560.dp
private val ButtonsGap = 8.dp

/** No usable source is installed: what that means, and the two ways to add one. */
@Composable
internal fun BoxScope.NoSources(
    onAddFromPhone: () -> Unit,
    onTypeLink: () -> Unit,
    modifier: Modifier = Modifier,
) = Trouble(
    stringResource(R.string.streams_no_sources_title),
    stringResource(R.string.streams_no_sources_body),
    NeoIcons.Puzzle,
    modifier,
) { first ->
    NeoButton(
        stringResource(R.string.from_phone_card),
        onAddFromPhone,
        Modifier.focusRequester(first).testTag(STREAMS_FROM_PHONE_TAG),
        icon = NeoIcons.Phone,
    )
    NeoButton(
        stringResource(R.string.sources_type_link),
        onTypeLink,
        Modifier.testTag(STREAMS_TYPE_LINK_TAG),
        icon = NeoIcons.Link,
    )
}

/** Every one of the [sources] answered with nothing to play: Try again, or [onReasons] to see what each one said. */
@Composable
internal fun BoxScope.NothingPlays(
    sources: Int,
    episode: Int,
    film: Boolean,
    onRetry: () -> Unit,
    onReasons: () -> Unit,
    modifier: Modifier = Modifier,
) = Trouble(
    if (film) stringResource(R.string.streams_wont_play_film) else stringResource(R.string.streams_wont_play, episode),
    pluralStringResource(R.plurals.streams_nothing_plays, sources, sources),
    NeoIcons.Warning,
    modifier,
    NeoTheme.colors.warning,
) { first ->
    NeoButton(
        stringResource(R.string.streams_try_again),
        onRetry,
        Modifier.focusRequester(first).testTag(STREAMS_TRY_AGAIN_TAG),
        icon = NeoIcons.Reset,
    )
    NeoButton(stringResource(R.string.streams_see_why), onReasons, Modifier.testTag(STREAMS_SEE_WHY_TAG), icon = NeoIcons.Server)
    ReportThisButton(ReportCategory.PLAYBACK)
}

/** The sources only have [have], not the [missing] edition the setting asks for. Plain words and Back. */
@Composable
internal fun BoxScope.MissingEdition(
    episode: Int,
    missing: ServerEdition,
    have: ServerEdition,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) = Trouble(
    stringResource(R.string.streams_missing_title, editionName(missing), episode),
    stringResource(R.string.streams_missing_body, editionName(have)),
    NeoIcons.Audio,
    modifier,
) { first ->
    NeoButton(stringResource(R.string.streams_back), onBack, Modifier.focusRequester(first).testTag(STREAMS_BACK_TAG))
    // The sources may have the episode after all, under another title.
    ReportThisButton(ReportCategory.MATCHING)
}

/**
 * [episode] isn't out yet, so no source was asked: when it airs, if [airsOn] is known, and Back. Nothing went wrong, so
 * there's nothing to try again or report (#721).
 */
@Composable
internal fun BoxScope.NotOutYet(
    episode: Int,
    airsOn: AirDate?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) = Trouble(
    stringResource(R.string.streams_not_out_title, episode),
    airsOn?.let { stringResource(R.string.streams_not_out_body, it.format()) } ?: stringResource(R.string.streams_not_out_body_undated),
    NeoIcons.Schedule,
    modifier,
) { first ->
    NeoButton(stringResource(R.string.streams_back), onBack, Modifier.focusRequester(first).testTag(STREAMS_BACK_TAG))
}

/** A dialog on why an episode can't play. Its [buttons] get the requester for the one focus starts on. */
@Composable
private fun BoxScope.Trouble(
    title: String,
    body: String,
    icon: ImageVector,
    modifier: Modifier,
    tint: Color = NeoTheme.colors.textPrimary,
    buttons: @Composable (first: FocusRequester) -> Unit,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocus() }
    NeoDialog(title, modifier, body, icon, tint, TroubleWidth) {
        NeoDialogButtons(Modifier.padding(top = ButtonsGap)) { buttons(first) }
    }
}

/** Why a source that answered has nothing to pick under [subOrDub], such as "Didn't answer in 25 s" or "Only Dub here". */
@Composable
internal fun whyNothing(
    answer: SourceAnswer,
    title: String,
    subOrDub: SubOrDub,
): String =
    when (answer) {
        is SourceAnswer.Failed -> {
            failReasonText(answer.reason, title)
        }

        is SourceAnswer.Found -> {
            if (answer.servers.isNotEmpty()) {
                // The panel hid them all, so they were the edition it leaves out. Both leaves none out.
                val other = if (subOrDub == SubOrDub.DUB) ServerEdition.SUB else ServerEdition.DUB
                stringResource(R.string.streams_only_edition, editionName(other))
            } else {
                stringResource(R.string.streams_no_servers)
            }
        }

        SourceAnswer.Looking -> {
            ""
        }
    }

/** Why a source failed, in the words Choose a server and the player both use. [title] is the show's. */
@Composable
internal fun failReasonText(
    reason: FailReason,
    title: String,
): String =
    when (reason) {
        FailReason.NoAnswer -> {
            stringResource(R.string.streams_no_answer, ANSWER_WITHIN.inWholeSeconds.toInt())
        }

        FailReason.NotFound -> {
            stringResource(R.string.streams_not_found, title)
        }

        FailReason.Blocked -> {
            stringResource(R.string.streams_blocked)
        }

        FailReason.SourceDown -> {
            stringResource(R.string.streams_source_down)
        }

        FailReason.WontStart -> {
            stringResource(R.string.streams_wont_start)
        }

        FailReason.Offline -> {
            stringResource(R.string.streams_offline)
        }

        FailReason.LinkExpired -> {
            stringResource(R.string.streams_link_expired)
        }

        is FailReason.RateLimited -> {
            val seconds = reason.retryAfterSeconds
            when {
                seconds == null -> stringResource(R.string.streams_rate_limited)
                seconds < 60 -> stringResource(R.string.streams_rate_limited_seconds, seconds.toInt())
                else -> stringResource(R.string.streams_rate_limited_minutes, ((seconds + 59) / 60).toInt())
            }
        }
    }
