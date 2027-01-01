package ani.saikou.neo.tv.details

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.catalogue.AnimeDetails
import ani.saikou.neo.shared.catalogue.Relation
import ani.saikou.neo.shared.details.ChiakiStep
import ani.saikou.neo.shared.details.watchOrder
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.home.PosterCard
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.theme.WindowScrolling
import ani.saikou.neo.tv.ui.NeoPill
import ani.saikou.neo.tv.ui.PillText
import ani.saikou.neo.tv.ui.outToTheScreenEdge
import ani.saikou.neo.tv.ui.remembersFocus

internal fun watchOrderTag(animeId: Int) = "watch-order-$animeId"

/** The pill that picks [list]. */
internal fun watchOrderListTag(list: WatchOrderList) = "watch-order-list-${list.name.lowercase()}"

/** Whose order Watch order shows. */
internal enum class WatchOrderList { ANILIST, CHIAKI }

// From the design: each step is a dot on a line with where it stands under it, over its poster.
private val DotSize = 15.dp
private val DotInset = 2.dp
private val DotRing = 2.dp
private val LineWidth = 3.dp
private val LabelGap = 7.dp
private val PosterTop = 13.dp
private val PillGap = 8.dp
private val OrderGap = 16.dp

// How far left of the first poster the path runs, and how much room it has above, so nothing focused is cut off.
private val PathInset = 16.dp

/** One step on the path, from either list. */
private data class PathStep(
    val card: AnimeCard,
    val here: Boolean,
    /** How it's related to this show. Null for this show, and when the list doesn't say. */
    val relation: Relation?,
    val optional: Boolean,
    val openable: Boolean,
)

/**
 * The series in order along a line, each step a poster with a dot over it that says where the viewer is with it. With
 * [chiaki] there are two lists, picked by a pill each: AniList's, the show and what AniList relates to it in the order
 * they came out, and Chiaki's whole series by air date, which shows first (ADR 0088). Without it, AniList's shows with no
 * pills. Moving along the pills picks their list. The line is in the accent up to this show, and so are the dots of the
 * shows in [watched], which is null while that's not known, as when signed out. Those then say how they're related. Up or
 * down into the path lands on the step after this show. Selecting another step that AniList has calls [onOpen].
 */
@Composable
internal fun WatchOrderSection(
    details: AnimeDetails,
    chiaki: List<ChiakiStep>?,
    watched: Set<Int>?,
    onOpen: (animeId: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dimensions = NeoTheme.dimensions
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    // Chiaki's list opens first when it's there, even if it comes after the tab does.
    var list by remember(chiaki != null) { mutableStateOf(if (chiaki != null) WatchOrderList.CHIAKI else WatchOrderList.ANILIST) }
    val steps =
        remember(details, chiaki, list) {
            if (list == WatchOrderList.CHIAKI && chiaki != null) {
                chiaki.map { PathStep(it.card, it.here, it.relation, it.optional, it.openable) }
            } else {
                details.watchOrder().map {
                    PathStep(it.card, here = it.relation == null, it.relation, optional = false, openable = it.relation != null)
                }
            }
        }
    val here = steps.indexOfFirst { it.here }
    val landing = remember { FocusRequester() }
    val landsOn = (here + 1).takeIf { it in 1..steps.lastIndex } ?: here.coerceAtLeast(0)
    Column(modifier) {
        Row(
            // The page has no margin on the right, so this row keeps its own.
            Modifier.fillMaxWidth().padding(end = dimensions.safeX),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (chiaki != null) {
                Text(
                    stringResource(R.string.details_watch_order_from),
                    style = typography.body,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(end = OrderGap),
                )
                val pills = remember { WatchOrderList.entries.associateWith { FocusRequester() } }
                // Coming into the pills lands on the list shown, so arriving doesn't swap it for another.
                Row(
                    Modifier.focusProperties { onEnter = { pills.getValue(list).requestFocus() } }.focusGroup(),
                    horizontalArrangement = Arrangement.spacedBy(PillGap),
                ) {
                    for ((choice, label) in listOf(
                        WatchOrderList.ANILIST to R.string.details_watch_order_anilist,
                        WatchOrderList.CHIAKI to R.string.details_watch_order_chiaki,
                    )) {
                        NeoPill(
                            onClick = { list = choice },
                            selected = list == choice,
                            modifier =
                                Modifier
                                    .focusRequester(pills.getValue(choice))
                                    .onFocusChanged { if (it.isFocused) list = choice }
                                    .testTag(watchOrderListTag(choice)),
                        ) { Text(stringResource(label), style = PillText) }
                    }
                }
                Spacer(Modifier.weight(1f))
            }
            Text(
                pluralStringResource(R.plurals.details_watch_order_entries, steps.size, steps.size),
                style = typography.body,
                color = colors.textSecondary,
            )
        }
        // Focus scrolls the path only as far as it must to keep the step inside the margins.
        WindowScrolling(leading = PathInset, trailing = dimensions.safeX) {
            LazyRow(
                modifier =
                    Modifier
                        .outToTheScreenEdge(PathInset)
                        .focusProperties {
                            onEnter = {
                                if (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down) {
                                    landing.requestFocus()
                                }
                            }
                        }.focusGroup(),
                contentPadding = PaddingValues(start = PathInset, top = OrderGap, end = dimensions.safeX, bottom = OrderGap),
                horizontalArrangement = Arrangement.spacedBy(dimensions.cardPosterGap),
            ) {
                // Chiaki can list two entries that AniList has as one, so the place counts too.
                itemsIndexed(steps, key = { index, step -> "$list-$index-${step.card.id}" }) { index, step ->
                    Step(
                        step = step,
                        watched = watched?.let { step.card.id in it },
                        passed = index < here,
                        last = index == steps.lastIndex,
                    ) {
                        PosterCard(
                            step.card,
                            onClick = { if (step.openable) onOpen(step.card.id) },
                            modifier =
                                Modifier
                                    .then(if (index == landsOn) Modifier.focusRequester(landing) else Modifier)
                                    .remembersFocus("step-$list-$index")
                                    .testTag(watchOrderTag(step.card.id)),
                        )
                    }
                }
            }
        }
    }
}

/**
 * One step: its dot, in the accent once [watched] and white for this show, where the viewer is with it, then its [poster].
 * The line on to the next step is in the accent once [passed].
 */
@Composable
private fun Step(
    step: PathStep,
    watched: Boolean?,
    passed: Boolean,
    last: Boolean,
    poster: @Composable () -> Unit,
) {
    val colors = NeoTheme.colors
    val dimensions = NeoTheme.dimensions
    Column(Modifier.width(dimensions.cardPosterWidth)) {
        val line = if (passed) colors.accentFill else colors.glassHigh
        val ring = colors.textSecondary
        val fill =
            when {
                step.here -> colors.textPrimary
                watched == true -> colors.accentFill
                else -> null
            }
        val page = colors.bgBase
        Box(
            Modifier.fillMaxWidth().height(DotSize).drawBehind {
                val middle = size.height / 2
                val end = if (last) size.width else size.width + dimensions.cardPosterGap.toPx()
                drawLine(line, Offset(0f, middle), Offset(end, middle), LineWidth.toPx())
                val centre = Offset(DotInset.toPx() + middle, middle)
                drawCircle(fill ?: page, middle, centre)
                if (fill == null) drawCircle(ring, middle - DotRing.toPx() / 2, centre, style = Stroke(DotRing.toPx()))
            },
        )
        val relation = step.relation
        Text(
            text =
                when {
                    step.here -> stringResource(R.string.details_you_are_here)
                    watched == true -> stringResource(R.string.details_episode_watched)
                    step.optional -> stringResource(R.string.details_watch_order_optional)
                    step.card.seasonYear == null -> stringResource(R.string.details_watch_order_undated)
                    watched == false -> stringResource(R.string.details_watch_order_not_watched)
                    relation != null -> stringResource(relationNames.getValue(relation))
                    else -> ""
                },
            style = NeoTheme.typography.caption,
            color = if (step.here) colors.textPrimary else colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = LabelGap, bottom = PosterTop),
        )
        poster()
    }
}
