package ani.saikou.neo.tv.details

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.theme.WindowScrolling

internal const val DETAILS_STUDIO_ROW_TAG = "details-studio-row"

private val HeadingGap = 10.dp
private val RowsGap = 3.dp

// How far left of the first poster each row runs, and the room a row keeps over and under its posters.
private val RowInset = 16.dp
private val RowRoom = 16.dp

// What shows of a row along with its poster: the heading over it, and its title and facts under it.
private val RowHeading = 50.dp
private val RowCaption = 64.dp

/**
 * What AniList's users recommend for this show, and under it what the [studio] also made, which comes a little later.
 * Selecting a poster calls [onOpen], and See more at the end of the first row calls [onSeeMore]. The section is at most
 * [height] tall, and scrolls to the row focus is on.
 */
@Composable
internal fun RecommendationsSection(
    recommended: List<AnimeCard>,
    studio: List<AnimeCard>,
    onOpen: (animeId: Int) -> Unit,
    onSeeMore: (() -> Unit)?,
    height: Dp,
    modifier: Modifier = Modifier,
) = WindowScrolling(leading = RowHeading, trailing = RowCaption) {
    val scroll = rememberScrollState()
    Column(
        modifier.heightIn(max = height).verticalScroll(scroll),
        verticalArrangement = Arrangement.spacedBy(RowsGap),
    ) {
        PosterRow(R.string.details_recommended, recommended, "poster", onOpen, onSeeMore)
        if (studio.isNotEmpty()) {
            PosterRow(R.string.details_same_studio, studio, "studio", onOpen, null, Modifier.testTag(DETAILS_STUDIO_ROW_TAG))
        }
    }
}

@Composable
private fun PosterRow(
    @StringRes heading: Int,
    cards: List<AnimeCard>,
    focusKey: String,
    onOpen: (animeId: Int) -> Unit,
    onSeeMore: (() -> Unit)?,
    modifier: Modifier = Modifier,
) = Column(modifier) {
    Text(stringResource(heading), style = NeoTheme.typography.rowTitle, color = NeoTheme.colors.textPrimary)
    WindowScrolling(leading = RowInset, trailing = NeoTheme.dimensions.safeX) {
        PosterRowSection(
            cards,
            onOpen,
            // The row keeps more room over its posters than the heading needs.
            Modifier.layout { measurable, constraints ->
                val over = (RowRoom - HeadingGap).roundToPx()
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height - 2 * over) { placeable.place(0, -over) }
            },
            seeMore = onSeeMore,
            focusKey = focusKey,
            inset = RowInset,
        )
    }
}
