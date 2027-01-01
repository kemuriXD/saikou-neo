package ani.saikou.neo.tv.home

import android.content.Context
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import ani.saikou.neo.shared.catalogue.story
import ani.saikou.neo.shared.home.Logo
import ani.saikou.neo.shared.home.RestedShow
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.BlurTransformation
import ani.saikou.neo.tv.ui.ShowMeta
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.transformations

internal const val FOCUSED_PANEL_TAG = "focused-show-panel"
internal const val FOCUSED_PANEL_ART_TAG = "focused-show-panel-art"

private const val PANEL_FADE_MILLIS = 200
private const val PANEL_STORY_LINES = 3
private const val PANEL_TITLE_LINES = 2
private const val PANEL_GENRES = 3

/** Beside a grid of posters: the art, title, facts and start of the story of the show focus rests on. */
@Composable
internal fun FocusedShowPanel(
    rested: RestedShow?,
    modifier: Modifier = Modifier,
    yearKnown: Boolean = false,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    val dimensions = NeoTheme.dimensions
    val last = remember { arrayOfNulls<RestedShow>(1) }
    if (rested != null) last[0] = rested
    val current = last[0]
    // TalkBack reads the poster itself.
    Box(modifier.width(dimensions.cardWideWidth).testTag(FOCUSED_PANEL_TAG).semantics { hideFromAccessibility() }) {
        Crossfade(current?.card, animationSpec = tween(PANEL_FADE_MILLIS), label = "focused show") { card ->
            if (card == null) return@Crossfade
            // The art comes once it's looked up, and stays as the panel fades to the next show.
            var art by remember { mutableStateOf<String?>(null) }
            if (current?.card == card && current.logo != Logo.Loading && art != current.backdrop) art = current.backdrop
            Column {
                AsyncImage(
                    model = art,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier =
                        Modifier
                            .size(dimensions.cardWideWidth, dimensions.cardWideHeight)
                            .clip(RoundedCornerShape(dimensions.radiusLg))
                            .background(colors.bgHigh)
                            .testTag(FOCUSED_PANEL_ART_TAG),
                )
                Text(
                    card.displayTitle(),
                    style = typography.rowTitle,
                    color = colors.textPrimary,
                    maxLines = PANEL_TITLE_LINES,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 10.dp),
                )
                ShowMeta(card, Modifier.padding(top = 10.dp), short = true, yearKnown = yearKnown)
                if (card.genres.isNotEmpty()) {
                    Text(
                        card.genres.take(PANEL_GENRES).joinToString(" · "),
                        style = typography.caption,
                        color = colors.textTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
                remember(card) { card.story() }?.let {
                    Text(
                        it,
                        style = typography.caption,
                        color = colors.textSecondary,
                        maxLines = PANEL_STORY_LINES,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
            }
        }
    }
}

// Small, as it's blurred and then drawn over the whole screen.
private const val AMBIENT_PIXELS_WIDE = 96
private const val AMBIENT_PIXELS_HIGH = 54
private const val AMBIENT_BLUR = 8
private const val AMBIENT_ALPHA = 0.5f

/** Behind a grid: the [AmbientBackdrop] of the show focus rests on. */
@Composable
internal fun AmbientBackdrop(rested: RestedShow?) = AmbientBackdrop(rememberRestedArt(rested))

/** A blurred, dark copy of [picture] behind a screen, fading over when it changes. */
@Composable
internal fun AmbientBackdrop(picture: String?) {
    val base = NeoTheme.colors.bgBase
    val dimensions = NeoTheme.dimensions
    val context = LocalPlatformContext.current
    val art = rememberLoaded(picture) { ambientRequest(context, it) }
    Box(Modifier.fillMaxSize().background(base)) {
        Crossfade(
            art,
            animationSpec = tween(dimensions.durationBackdropMillis, easing = dimensions.easeStandard),
            label = "ambient",
        ) { shown ->
            AsyncImage(
                model = shown?.let { remember(it) { ambientRequest(context, it) } },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().alpha(AMBIENT_ALPHA),
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    0f to base.copy(alpha = 0.96f),
                    0.5f to base.copy(alpha = 0.84f),
                    1f to base.copy(alpha = 0.68f),
                ),
            ),
        )
    }
}

private fun ambientRequest(
    context: Context,
    url: String,
) = ImageRequest
    .Builder(context)
    .data(url)
    .size(AMBIENT_PIXELS_WIDE, AMBIENT_PIXELS_HIGH)
    .allowHardware(false)
    .transformations(BlurTransformation(AMBIENT_BLUR))
    .build()
