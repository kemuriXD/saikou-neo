package ani.saikou.neo.tv.home

import android.app.ActivityManager
import android.content.Context
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import ani.saikou.neo.shared.catalogue.story
import ani.saikou.neo.shared.home.Logo
import ani.saikou.neo.shared.home.RestedShow
import ani.saikou.neo.shared.home.SPOTLIGHT_TURN
import ani.saikou.neo.tv.theme.LocalLook
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.ShowMeta
import ani.saikou.neo.tv.ui.ShowTitle
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import kotlinx.coroutines.currentCoroutineContext
import kotlin.math.floor

internal const val BACKDROP_ART_TAG = "backdrop-art"
internal const val BROWSE_ART_TAG = "browse-art"
internal const val FOCUSED_SHOW_TAG = "focused-show"
internal const val FOCUSED_SHOW_STORY_TAG = "focused-show-story"

private const val SPOTLIGHT_FADE_MILLIS = 500

// The spotlight's art grows by this much and slides left while its show is on.
private const val DRIFT = 0.04f

// Drawing the whole screen again for every frame is too much for TVs with less memory than this, such as Fire TV sticks.
private const val DRIFT_MEMORY_BYTES = 1_500_000_000L

private val BrowseArtWidth = 780.dp
private val BrowseArtHeight = 439.dp

// Half the size it's drawn at on a 1080p TV, which the shade over it hides.
private const val BROWSE_ART_PIXELS_WIDE = 960
private const val BROWSE_ART_PIXELS_HIGH = 540

/** The spotlight show's [art] behind everything, faded into the page on the left and at the bottom so text stays readable. */
@Composable
internal fun SpotlightBackdrop(
    art: String?,
    moving: Boolean,
    modifier: Modifier = Modifier,
) {
    val base = NeoTheme.colors.bgBase
    val drifts = rememberCanDrift() && !LocalLook.current.moveLess
    Box(
        modifier.fillMaxSize().background(base).drawWithCache {
            val side =
                Brush.horizontalGradient(
                    0f to base.copy(alpha = 0.97f),
                    0.36f to base.copy(alpha = 0.9f),
                    0.64f to base.copy(alpha = 0.4f),
                    0.9f to base.copy(alpha = 0f),
                )
            val floor =
                Brush.verticalGradient(
                    0f to base.copy(alpha = 0f),
                    0.4f to base.copy(alpha = 0.18f),
                    0.75f to base.copy(alpha = 0.88f),
                    1f to base,
                )
            onDrawWithContent {
                drawContent()
                drawRect(side)
                drawRect(floor)
            }
        },
    ) {
        // Faded here rather than by Coil, which doesn't fade art it already has in memory, as preloaded art is.
        Crossfade(
            targetState = art,
            animationSpec = tween(SPOTLIGHT_FADE_MILLIS, easing = NeoTheme.dimensions.easeStandard),
            label = "art",
        ) { shown ->
            val turn = rememberTurn(shown, moving && drifts && shown == art)
            AsyncImage(
                model = shown,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val scale = 1f + DRIFT * turn.floatValue
                            scaleX = scale
                            scaleY = scale
                            // It grows from its left edge, then half of that growth comes off on the left.
                            transformOrigin = TransformOrigin(0f, 0.5f)
                            translationX = -size.width * DRIFT * turn.floatValue / 2
                        }.testTag(BACKDROP_ART_TAG),
            )
        }
    }
}

/** True on a TV with the memory to redraw the whole screen for every frame. */
@Composable
private fun rememberCanDrift(): Boolean {
    val context = LocalContext.current
    return remember {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memory = ActivityManager.MemoryInfo().also(manager::getMemoryInfo)
        !manager.isLowRamDevice && memory.totalMem >= DRIFT_MEMORY_BYTES
    }
}

/**
 * How far through its turn in the spotlight the show of [key] is, from 0 to 1. It starts when [running] does and stays
 * where it is when that stops. With [steps] it changes only that many times, so what follows it redraws no more often.
 * With animations off in the TV's settings, it's at the end at once.
 */
@Composable
internal fun rememberTurn(
    key: Any?,
    running: Boolean,
    steps: Int? = null,
): FloatState {
    val turn = remember(key) { mutableFloatStateOf(0f) }
    LaunchedEffect(key, running) {
        if (!running) return@LaunchedEffect
        if (currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f) {
            turn.floatValue = 1f
            return@LaunchedEffect
        }
        turn.floatValue = 0f
        val length = SPOTLIGHT_TURN.inWholeMilliseconds.toFloat()
        var start = -1L
        while (turn.floatValue < 1f) {
            withInfiniteAnimationFrameMillis { now ->
                if (start < 0) start = now
                val at = ((now - start) / length).coerceIn(0f, 1f)
                turn.floatValue = if (steps == null) at else floor(at * steps) / steps
            }
        }
    }
    return turn
}

/** Where the art behind rows goes at the top right, and how far it's faded out from the left and toward the bottom. */
internal class BrowseArt(
    val size: DpSize,
    val side: List<Pair<Float, Float>>,
    val floor: List<Pair<Float, Float>>,
) {
    companion object {
        val Home =
            BrowseArt(
                DpSize(BrowseArtWidth, BrowseArtHeight),
                side = listOf(0f to 1f, 0.4f to 0.55f, 1f to 0f),
                floor = listOf(0.3f to 0f, 0.65f to 0.72f, 1f to 1f),
            )

        // Darker, as the title and the genres are over it.
        val Discover =
            BrowseArt(
                DpSize(660.dp, 371.dp),
                side = listOf(0f to 1f, 0.5f to 0.55f, 1f to 0.1f),
                floor = listOf(0f to 0.3f, 0.5f to 0.7f, 1f to 1f),
            )
    }
}

/** Behind the rows: the art of the show focus rests on, at the top right, faded into the page on the left and below. */
@Composable
internal fun BoxScope.BrowseBackdrop(
    rested: RestedShow?,
    look: BrowseArt = BrowseArt.Home,
) = BrowseBackdrop(rememberRestedArt(rested), look)

/** The picture at [url] at the top right, faded into the page on the left and below. */
@Composable
internal fun BoxScope.BrowseBackdrop(
    url: String?,
    look: BrowseArt,
) {
    val base = NeoTheme.colors.bgBase
    val dimensions = NeoTheme.dimensions
    val context = LocalPlatformContext.current
    val art = rememberLoaded(url) { browseArtRequest(context, it) }
    Crossfade(
        targetState = art,
        modifier =
            Modifier
                .align(Alignment.TopEnd)
                .size(look.size)
                .drawWithCache {
                    fun List<Pair<Float, Float>>.stops() = map { (at, alpha) -> at to base.copy(alpha = alpha) }.toTypedArray()
                    val side = Brush.horizontalGradient(*look.side.stops())
                    val floor = Brush.verticalGradient(*look.floor.stops())
                    onDrawWithContent {
                        drawContent()
                        drawRect(side)
                        drawRect(floor)
                    }
                },
        animationSpec = tween(dimensions.durationBackdropMillis, easing = dimensions.easeStandard),
        label = "browse art",
    ) { shown ->
        AsyncImage(
            model = shown?.let { remember(it) { browseArtRequest(context, it) } },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().testTag(BROWSE_ART_TAG),
        )
    }
}

private fun browseArtRequest(
    context: Context,
    url: String,
) = ImageRequest
    .Builder(context)
    .data(url)
    .size(BROWSE_ART_PIXELS_WIDE, BROWSE_ART_PIXELS_HIGH)
    .build()

/**
 * The art of the last show that had its art looked up, so a screen keeps the picture it has while focus moves on. Null
 * for a show without any.
 */
@Composable
internal fun rememberRestedArt(rested: RestedShow?): String? {
    val last = remember { arrayOfNulls<String>(1) }
    if (rested != null && rested.logo != Logo.Loading) last[0] = rested.backdrop
    return last[0]
}

/** The last of the [url]s to have loaded with [request], so one picture can fade straight into the next. */
@Composable
internal fun rememberLoaded(
    url: String?,
    request: (String) -> ImageRequest,
): String? {
    var loaded by remember { mutableStateOf<String?>(null) }
    val context = LocalPlatformContext.current
    val currentRequest by rememberUpdatedState(request)
    LaunchedEffect(url) {
        if (url != null) SingletonImageLoader.get(context).execute(currentRequest(url))
        loaded = url
    }
    return loaded
}

// The logo fits this much, so the block is as tall for every show.
private val SmallLogo = DpSize(300.dp, 28.dp)
private val TitleHeight = 32.dp
private val StoryWidth = 390.dp
private const val STORY_LINES = 2
private const val TEXT_FADE_MILLIS = 200
private const val LOGO_WAIT_MILLIS = 1_000L

/** The show focus rests on in the rows: its logo or title, its facts and the start of its story. */
@Composable
internal fun FocusedShow(
    rested: RestedShow?,
    modifier: Modifier = Modifier,
) {
    val last = remember { arrayOfNulls<RestedShow>(1) }
    if (rested != null) last[0] = rested
    val current = last[0]
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    Crossfade(current?.card, modifier.testTag(FOCUSED_SHOW_TAG), tween(TEXT_FADE_MILLIS), label = "focused show") { card ->
        if (card == null) return@Crossfade
        var logo by remember { mutableStateOf<Logo>(Logo.Loading) }
        if (current?.card == card && current.logo != logo) logo = current.logo
        Column(Modifier.width(StoryWidth), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Box(Modifier.height(TitleHeight), contentAlignment = Alignment.CenterStart) {
                ShowTitle(card.displayTitle(), logo, "$FOCUSED_SHOW_TAG-logo", LOGO_WAIT_MILLIS, placeholder = {}, box = SmallLogo) {
                    Text(
                        card.displayTitle(),
                        style = typography.panelTitle,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            ShowMeta(card)
            remember(card) { card.story() }?.let {
                Text(
                    it,
                    style = typography.body,
                    color = colors.textSecondary,
                    maxLines = STORY_LINES,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag(FOCUSED_SHOW_STORY_TAG),
                )
            }
        }
    }
}
