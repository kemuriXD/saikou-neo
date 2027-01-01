package ani.saikou.neo.tv.details

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ani.saikou.neo.shared.home.PickUp
import ani.saikou.neo.shared.home.WatchProgress
import ani.saikou.neo.shared.home.daysSince
import ani.saikou.neo.shared.library.Library
import ani.saikou.neo.shared.playback.formatPlaybackTime
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.ui.NeoDialog
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.NeoOptionRow
import ani.saikou.neo.tv.ui.keepsArrowsIn
import java.util.TimeZone

const val PICK_UP_TAG = "pick-up"
const val PICK_UP_ANILIST_TAG = "pick-up-anilist"
const val PICK_UP_THIS_TV_TAG = "pick-up-this-tv"

private val DialogWidth = 560.dp
private val ChoicesGap = 6.dp
private val ChoicesTop = 8.dp

/**
 * Asks where a show picks up when AniList and this TV disagree (ADR 0050): AniList's place first, with focus, then this
 * TV's. Back closes it with nothing changed.
 */
@Composable
internal fun PickUpDialog(
    asked: PickUp.Ask,
    onAniList: () -> Unit,
    onThisTv: () -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocus() }
    Box(Modifier.fillMaxSize().testTag(PICK_UP_TAG)) {
        NeoDialog(
            title = stringResource(R.string.details_pick_up_title),
            body = stringResource(R.string.details_pick_up_body),
            icon = NeoIcons.Play,
            width = DialogWidth,
            modifier = Modifier.keepsArrowsIn(),
        ) {
            Column(Modifier.padding(top = ChoicesTop), verticalArrangement = Arrangement.spacedBy(ChoicesGap)) {
                // AniList's place is its last episode watched, so it carries on with the one after.
                val listed = asked.aniList
                NeoOptionRow(
                    name = stringResource(R.string.details_pick_up_start, listed.episode + 1),
                    help = aniListDetail(listed),
                    value = stringResource(R.string.details_pick_up_anilist),
                    icon = NeoIcons.Library,
                    onClick = onAniList,
                    modifier = Modifier.focusRequester(first).testTag(PICK_UP_ANILIST_TAG),
                )
                val here = asked.thisTv
                val resumeAt = here.resumeAtMs(here.episode)
                val next = if (here.watchedToEnd) here.episode + 1 else here.episode
                NeoOptionRow(
                    name =
                        if (resumeAt != null) {
                            stringResource(R.string.details_pick_up_resume, here.episode)
                        } else {
                            stringResource(R.string.details_pick_up_start, next)
                        },
                    help = thisTvDetail(here, resumeAt, next - 1),
                    value = stringResource(R.string.details_pick_up_this_tv),
                    icon = NeoIcons.Tv,
                    onClick = onThisTv,
                    modifier = Modifier.testTag(PICK_UP_THIS_TV_TAG),
                )
            }
        }
    }
}

/** "Episode 7 marked watched on AniList, 2 days ago". */
@Composable
private fun aniListDetail(listed: WatchProgress): String {
    val watched = listed.episode
    val what =
        if (watched > 0) {
            stringResource(R.string.details_pick_up_listed, watched)
        } else {
            stringResource(R.string.details_pick_up_listed_none)
        }
    return withWhen(what, listed.savedAt)
}

/** "At 12:04, 2 days ago", or the episodes watched here for a place that isn't part-watched. */
@Composable
private fun thisTvDetail(
    here: WatchProgress,
    resumeAt: Long?,
    watched: Int,
): String {
    val what =
        when {
            resumeAt != null -> stringResource(R.string.details_pick_up_at, formatPlaybackTime(resumeAt))
            watched > 0 -> stringResource(R.string.details_pick_up_watched_here, watched)
            else -> stringResource(R.string.details_pick_up_watched_here_none)
        }
    return withWhen(what, here.savedAt)
}

/** [what], then how long ago [savedAt] was, in days where the viewer is. Just [what] when that's not known. */
@Composable
private fun withWhen(
    what: String,
    savedAt: Long?,
): String {
    savedAt ?: return what
    val nowMs = System.currentTimeMillis()
    val days = daysSince(savedAt, nowMs / 1000, TimeZone.getDefault().getOffset(nowMs) / 1000).coerceAtLeast(0)
    val ago =
        when (days) {
            0 -> stringResource(R.string.details_pick_up_today)
            1 -> stringResource(R.string.details_pick_up_yesterday)
            else -> pluralStringResource(R.plurals.details_pick_up_days_ago, days, days)
        }
    return stringResource(R.string.details_pick_up_when, what, ago)
}
