package ani.saikou.neo.tv.details

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import ani.saikou.neo.shared.details.previewText
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.outerGlow

internal const val DETAILS_SYNOPSIS_TAG = "details-synopsis"

/** The start of the synopsis, with no box of its own until focus outlines it. Selecting it opens the reader. */
@Composable
internal fun SynopsisPreview(
    story: String,
    enabled: Boolean,
    onRead: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NeoTheme.colors
    val dimensions = NeoTheme.dimensions
    val shape = RoundedCornerShape(dimensions.radiusCard)
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val focus by animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = tween(dimensions.durationFocusMillis, easing = dimensions.easeStandard),
        label = "focus",
    )
    Surface(
        onClick = onRead,
        enabled = enabled,
        // The box grows and glows on its own layer, so the glow stays outside the border and grows with it.
        modifier =
            modifier
                .graphicsLayer {
                    val scale = 1f + (SYNOPSIS_FOCUS_SCALE - 1f) * focus
                    scaleX = scale
                    scaleY = scale
                }.outerGlow(colors.lift.copy(alpha = colors.lift.alpha * focus), dimensions.glowFocus, dimensions.radiusCard)
                .testTag(DETAILS_SYNOPSIS_TAG),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = colors.textSecondary,
                focusedContainerColor = Color.Transparent,
                focusedContentColor = colors.textPrimary,
                pressedContainerColor = Color.Transparent,
                pressedContentColor = colors.textPrimary,
                disabledContainerColor = Color.Transparent,
                disabledContentColor = colors.textSecondary,
            ),
        border =
            ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(SynopsisBorder, Color.Transparent), shape = shape),
                focusedBorder = Border(BorderStroke(SynopsisBorder, colors.focusFill), shape = shape),
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        interactionSource = interactions,
    ) {
        PreviewText(
            story,
            SYNOPSIS_PREVIEW_LINES,
            // Whole lines, so they make the box the design's height.
            NeoTheme.typography.body.copy(lineHeightStyle = FullLine),
            Modifier.padding(horizontal = SynopsisPaddingX, vertical = SynopsisPaddingY),
        )
    }
}

/**
 * The start of [story], on [lines] lines at most and [minLines] at least. The whole of it is measured with no line limit at
 * the width there is, and shown up to where its last line ends, with one ellipsis of its own, so one that stops on
 * AniList's "..." gets no second one (#765). A clipped layout can't say where that is: on a device its last line holds all
 * the text left over. Measured again whenever the width changes, as it can while the screen comes in.
 */
@Composable
internal fun PreviewText(
    story: String,
    lines: Int,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    minLines: Int = lines,
) {
    var preview by remember(story) { mutableStateOf<Preview?>(null) }
    val measurer = rememberTextMeasurer()
    Text(
        text = preview?.text ?: story,
        style = style,
        color = color,
        maxLines = lines,
        // It keeps its height when the preview stops at the end of a paragraph.
        minLines = minLines,
        // Should the preview itself not fit, the layout still ends it with an ellipsis.
        overflow = if (preview == null) TextOverflow.Clip else TextOverflow.Ellipsis,
        onTextLayout = { layout ->
            val input = layout.layoutInput
            val width = input.constraints.maxWidth
            if (preview?.width != width) {
                val whole = measurer.measure(story, input.style, constraints = Constraints(maxWidth = width))
                val text = if (whole.lineCount <= lines) story else previewText(story.substring(0, whole.getLineEnd(lines - 1)))
                preview = Preview(width, text)
            }
        },
        modifier = modifier,
    )
}

// The preview's text for the width it was measured at.
private data class Preview(
    val width: Int,
    val text: String,
)

private val FullLine = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
private const val SYNOPSIS_PREVIEW_LINES = 3
private const val SYNOPSIS_FOCUS_SCALE = 1.025f
private val SynopsisBorder = 2.dp

/** How far the box focus draws round the synopsis sits out from its text. */
internal val SynopsisPaddingX = 16.dp
private val SynopsisPaddingY = 8.dp
