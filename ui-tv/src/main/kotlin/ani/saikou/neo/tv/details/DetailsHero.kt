package ani.saikou.neo.tv.details

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import ani.saikou.neo.shared.account.ListButtonState
import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.catalogue.story
import ani.saikou.neo.shared.details.DetailsState
import ani.saikou.neo.shared.details.premiere
import ani.saikou.neo.shared.details.scoreOutOfTen
import ani.saikou.neo.shared.home.Logo
import ani.saikou.neo.shared.playback.formatPlaybackTime
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.home.displayTitle
import ani.saikou.neo.tv.home.formatName
import ani.saikou.neo.tv.theme.LocalLook
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.ListButton
import ani.saikou.neo.tv.ui.MetaLine
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoButtonRow
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.ShowTitle
import ani.saikou.neo.tv.ui.logoRequest
import ani.saikou.neo.tv.ui.remembersFocus
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext

/**
 * The top of Details: the logo or the title in words, a line of facts, the start of the story, then the main button and
 * the list. [onMain] is null for a show with nothing to play yet, whose list button then has its words.
 */
@Composable
internal fun Hero(
    state: DetailsState.Loaded,
    onMain: (() -> Unit)?,
    mainFocus: FocusRequester,
    list: ListButtonState.Shown?,
    listFocus: FocusRequester,
    onList: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    val details = state.details
    val logo = state.logo
    // Unseen until the title is the logo or words for good, then all of it fades in at once, so nothing moves.
    var settled by remember(logo) { mutableStateOf(false) }
    val shown by animateFloatAsState(
        targetValue = if (settled) 1f else 0f,
        animationSpec = tween(NeoTheme.dimensions.durationBackdropMillis / 2),
        label = "hero",
    )
    val unseen = if (settled) Modifier else Modifier.semantics { hideFromAccessibility() }
    Column(
        modifier.testTag(DETAILS_HERO_TAG).graphicsLayer { alpha = shown }.then(unseen),
        verticalArrangement = Arrangement.spacedBy(HeroLineGap),
    ) {
        val title = details.card.displayTitle()
        val words: @Composable () -> Unit = {
            Text(
                text = title,
                style = typography.display,
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag(DETAILS_TITLE_TAG),
            )
        }
        ShowTitle(title, logo, DETAILS_LOGO_TAG, LOGO_WAIT_MILLIS, placeholder = words, onSettled = { settled = true }, text = words)
        val facts = state.heroFacts()
        val rating = scoreOutOfTen(state.ratings.headline)
        // On one line however long it is, so a fact never breaks in two.
        if (facts.isNotEmpty() || rating != null) {
            MetaLine(rating, facts, Modifier.wrapContentWidth(Alignment.Start, unbounded = true).testTag(DETAILS_META_TAG))
        }
        remember(details) { details.card.copy(description = details.description).story() }?.let {
            PreviewText(
                it,
                HERO_STORY_LINES,
                typography.bodyLarge,
                Modifier.width(HeroStoryWidth).testTag(DETAILS_STORY_TAG),
                colors.textSecondary,
                minLines = 1,
            )
        }
        if (onMain != null || list != null) {
            NeoButtonRow(Modifier.padding(top = ButtonsGap).wrapContentWidth(Alignment.Start, unbounded = true)) {
                onMain?.let {
                    val resume = state.resume
                    NeoButton(
                        text =
                            resume?.let { at ->
                                stringResource(
                                    R.string.details_resume,
                                    at.episode,
                                    formatPlaybackTime(at.resumeAtMs(at.episode) ?: 0),
                                )
                            } ?: stringResource(R.string.details_play, state.playsEpisode),
                        onClick = it,
                        icon = NeoIcons.Play,
                        modifier = Modifier.focusRequester(mainFocus).remembersFocus("main").testTag(DETAILS_MAIN_BUTTON_TAG),
                    )
                }
                list?.let {
                    ListButton(
                        it,
                        onClick = onList,
                        iconOnly = onMain != null,
                        modifier = Modifier.focusRequester(listFocus).remembersFocus("list"),
                    )
                }
            }
        }
    }
}

/** What the show is, when it's from, how many episodes it has and where it stands, such as "TV", "Winter 2026", "Airing". */
@Composable
internal fun DetailsState.Loaded.heroFacts(status: Boolean = true): List<String> {
    val card = details.card
    return listOfNotNull(
        card.formatName(),
        card.seasonName(),
        card.episodes?.takeIf { card.format != "MOVIE" }?.let { pluralStringResource(R.plurals.home_episodes, it, it) },
        if (premiere != null) {
            premiere?.let { startsText(it.airingAtEpochSeconds) }
        } else {
            statusNames[details.status]?.takeIf { status }?.let { stringResource(it) }
        },
    )
}

/** AniList's statuses. A finished show says nothing, as most have. */
private val statusNames =
    mapOf(
        "RELEASING" to R.string.details_status_airing,
        "NOT_YET_RELEASED" to R.string.details_status_not_out,
        "HIATUS" to R.string.details_status_on_a_break,
        "CANCELLED" to R.string.details_status_cancelled,
    )

/** Such as "Fall 2026", or just the year when AniList doesn't give the season. */
@Composable
private fun AnimeCard.seasonName(): String? {
    val year = seasonYear ?: return null
    return seasonNames[season]?.let { stringResource(it, year) } ?: year.toString()
}

/** The top of the lifted page: the logo small, or the title in words on one line. */
@Composable
internal fun LiftedHeader(
    state: DetailsState.Loaded,
    modifier: Modifier = Modifier,
) = Box(modifier.height(HeaderHeight).testTag(DETAILS_HEADER_TAG), contentAlignment = Alignment.CenterStart) {
    val title = state.details.card.displayTitle()
    val logo = (state.logo as? Logo.Image)?.takeIf { LocalLook.current.titleArtwork }
    var failed by remember(logo) { mutableStateOf(false) }
    if (logo != null && !failed) {
        val context = LocalPlatformContext.current
        AsyncImage(
            model = remember(logo.url) { logoRequest(context, logo.url) },
            contentDescription = title,
            contentScale = ContentScale.Fit,
            alignment = Alignment.CenterStart,
            onError = { failed = true },
            modifier = Modifier.height(HeaderHeight).widthIn(max = HeaderLogoWidth).testTag(DETAILS_HEADER_LOGO_TAG),
        )
    } else {
        Text(
            text = title,
            style = NeoTheme.typography.headline,
            color = NeoTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag(DETAILS_COMPACT_TITLE_TAG),
        )
    }
}

/**
 * The show's art, faded in once it's known. It fills the screen behind the title, darkest on the left and at the bottom.
 * [lifted] goes from 0 to 1 as the page lifts, which takes the art up to the top right corner and dims it.
 */
@Composable
internal fun DetailsBackdrop(
    art: String?,
    lifted: () -> Float,
) {
    val base = NeoTheme.colors.bgBase
    val dimensions = NeoTheme.dimensions
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val scale = 1f - (1f - LIFTED_ART) * lifted()
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(1f, 0f)
            }.drawWithCache {
                fun List<Pair<Float, Float>>.stops() = map { (at, alpha) -> at to base.copy(alpha = alpha) }.toTypedArray()
                val side = Brush.horizontalGradient(*SideStops.stops())
                val floor = Brush.verticalGradient(*FloorStops.stops())
                val liftedSide = Brush.horizontalGradient(*LiftedSideStops.stops())
                val liftedFloor = Brush.verticalGradient(*LiftedFloorStops.stops())
                onDrawWithContent {
                    drawContent()
                    drawRect(side)
                    drawRect(floor)
                    val dim = lifted()
                    if (dim > 0f) {
                        drawRect(liftedSide, alpha = dim)
                        drawRect(liftedFloor, alpha = dim)
                    }
                }
            },
    ) {
        Crossfade(
            targetState = art,
            animationSpec = tween(dimensions.durationBackdropMillis, easing = dimensions.easeStandard),
            label = "art",
        ) {
            AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

// From the design: how dark the page is over the art, from the left edge to the right and from the top down.
private val SideStops = listOf(0f to 0.97f, 0.36f to 0.9f, 0.64f to 0.4f, 0.9f to 0f, 1f to 0f)
private val FloorStops = listOf(0f to 0f, 0.4f to 0.18f, 0.75f to 0.88f, 1f to 1f)

// Lifted, the art is 660 dp wide in the corner, and dim enough for the sections to read over it.
private const val LIFTED_ART = 660f / 960
private val LiftedSideStops = listOf(0f to 1f, 0.5f to 0.6f, 1f to 0.3f)
private val LiftedFloorStops = listOf(0f to 0.4f, 0.5f to 0.7f, 1f to 1f)

/** How dark the page is [across] the art, from 0 at the left edge to 1 at the right. */
internal fun detailsDimAcross(across: Float) = SideStops.alphaAt(across)

/** How dark the page is [down] the art, from 0 at the top to 1 at the bottom. */
internal fun detailsDimDown(down: Float) = FloorStops.alphaAt(down)

private fun List<Pair<Float, Float>>.alphaAt(at: Float): Float {
    val (start, end) = zipWithNext().first { (_, end) -> at <= end.first }
    return start.second + (end.second - start.second) * (at - start.first) / (end.first - start.first)
}

// From the design.
private val HeroLineGap = 12.dp
private val HeroStoryWidth = 410.dp
private const val HERO_STORY_LINES = 3
private val ButtonsGap = 8.dp
private val HeaderHeight = 46.dp
private val HeaderLogoWidth = 195.dp

// A first visit downloads the logo once the art is found. Not loaded by now, it stays words for the visit.
private const val LOGO_WAIT_MILLIS = 1_500L
