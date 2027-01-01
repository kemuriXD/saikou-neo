package ani.saikou.neo.tv.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.takeOrElse
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.SelectableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import ani.saikou.neo.tv.theme.NeoTheme

// From the design's Components page: buttons are 44 dp pills and tabs 38 dp ones, 12 dp and 8 dp apart.
private val ButtonHeight = 44.dp
private val ButtonPadding = 22.dp
private val ButtonIconGap = 9.dp
private val ButtonIcon = 18.dp
private val IconButtonIcon = 20.dp
private val TabHeight = 38.dp

// A logo is drawn a little larger than an icon, as it carries its own tile.
private val ButtonLogo = 22.dp

/** How far a tab's label sits inside its pill. */
private val NeoTabPadding = 16.dp

internal val SectionTabHeight = TabHeight

/** The main action, such as "Resume episode 7": a pill with words and at most one icon. */
@Composable
fun NeoButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    // After the words, such as See more's arrow.
    trailingIcon: ImageVector? = null,
    // A picture in its own colours before the words, such as AniList's mark. Used instead of [icon].
    logo: Painter? = null,
) {
    NeoSurface(onClick, CircleShape, NeoTheme.dimensions.focusScale, modifier.height(ButtonHeight)) {
        Row(
            Modifier.fillMaxHeight().padding(horizontal = ButtonPadding),
            horizontalArrangement = Arrangement.spacedBy(ButtonIconGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            logo?.let { Image(it, contentDescription = null, modifier = Modifier.size(ButtonLogo)) }
            icon?.takeIf { logo == null }?.let { Icon(it, contentDescription = null, modifier = Modifier.size(ButtonIcon)) }
            // A long name, such as a server's, ends in an ellipsis rather than pushing the button off its dialog. The arrow
            // sits in room kept beside it, as a weight would leave the words no width in a row that scrolls.
            Box(contentAlignment = Alignment.CenterEnd) {
                Text(
                    text = text,
                    style = NeoTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (trailingIcon == null) Modifier else Modifier.padding(end = ButtonIconGap + ButtonIcon),
                )
                trailingIcon?.let { Icon(it, contentDescription = null, modifier = Modifier.size(ButtonIcon)) }
            }
        }
    }
}

/** Any other action, such as Add to list or Details: a round button with an icon that TalkBack reads out. */
@Composable
fun NeoIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    NeoSurface(onClick, CircleShape, NeoTheme.dimensions.focusScale, modifier.size(ButtonHeight)) {
        Box(Modifier.size(ButtonHeight), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = contentDescription, modifier = Modifier.size(IconButtonIcon))
        }
    }
}

/** Buttons side by side, the design's distance apart. */
@Composable
fun NeoButtonRow(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) = Row(
    modifier,
    horizontalArrangement = Arrangement.spacedBy(NeoTheme.dimensions.space3),
    verticalAlignment = Alignment.CenterVertically,
    content = content,
)

/** A dialog's or panel's choices, side by side. Ones that don't fit go on the next line. */
@Composable
fun NeoDialogButtons(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) = FlowRow(
    modifier,
    horizontalArrangement = Arrangement.spacedBy(NeoTheme.dimensions.space3),
    verticalArrangement = Arrangement.spacedBy(NeoTheme.dimensions.space3),
) { content() }

/**
 * The two choices of a confirm dialog or panel. Every one puts the safe choice, such as Keep or Stay signed in, first
 * and focuses it, with the [risky] one after it, so OK by habit never removes anything.
 */
@Composable
fun NeoConfirmButtons(
    safe: String,
    onSafe: () -> Unit,
    risky: String,
    onRisky: () -> Unit,
    modifier: Modifier = Modifier,
    riskyIcon: ImageVector? = null,
) {
    val safeFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { safeFocus.requestFocus() }
    NeoDialogButtons(modifier) {
        NeoButton(safe, onClick = onSafe, modifier = Modifier.focusRequester(safeFocus))
        NeoButton(risky, onClick = onRisky, icon = riskyIcon)
    }
}

/** A tab within a screen. The current one is a soft pill; the others are just their label. Focus fills either with white. */
@Composable
fun NeoTab(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = TabHeight,
    padding: Dp = NeoTabPadding,
    fontSize: TextUnit = TextUnit.Unspecified,
) {
    val colors = NeoTheme.colors
    val dimensions = NeoTheme.dimensions
    val focusedGlow = focusLift()
    Surface(
        selected = selected,
        onClick = onClick,
        modifier = modifier.height(height).semantics { role = Role.Tab },
        shape = SelectableSurfaceDefaults.shape(CircleShape),
        colors =
            SelectableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = colors.textTertiary,
                focusedContainerColor = colors.focusFill,
                focusedContentColor = colors.focusText,
                pressedContainerColor = colors.focusFill,
                pressedContentColor = colors.focusText,
                selectedContainerColor = colors.glassHigh,
                selectedContentColor = colors.textPrimary,
                focusedSelectedContainerColor = colors.focusFill,
                focusedSelectedContentColor = colors.focusText,
                pressedSelectedContainerColor = colors.focusFill,
                pressedSelectedContentColor = colors.focusText,
            ),
        scale =
            SelectableSurfaceDefaults.scale(
                focusedScale = dimensions.focusScale,
                focusedSelectedScale = dimensions.focusScale,
            ),
        glow =
            SelectableSurfaceDefaults.glow(
                focusedGlow = focusedGlow,
                focusedSelectedGlow = focusedGlow,
            ),
    ) {
        Box(Modifier.fillMaxHeight().padding(horizontal = padding), contentAlignment = Alignment.Center) {
            Text(
                text = text,
                style =
                    NeoTheme.typography.labelLarge.run { copy(fontSize = fontSize.takeOrElse { this.fontSize }) },
                maxLines = 1,
            )
        }
    }
}

/** A section of a screen, such as Details' Episodes. Focusing it opens it, so OK does nothing more. */
@Composable
fun NeoSectionTab(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
) = NeoTab(text, selected, onClick = {}, modifier = modifier)

/** What every button shares: glass at rest; white, a shadow and growth on focus. */
@Composable
internal fun NeoSurface(
    onClick: () -> Unit,
    shape: Shape,
    focusedScale: Float,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    val colors = NeoTheme.colors
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = colors.glassMid,
                contentColor = colors.textPrimary,
                focusedContainerColor = colors.focusFill,
                focusedContentColor = colors.focusText,
                pressedContainerColor = colors.focusFill,
                pressedContentColor = colors.focusText,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusedScale),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = focusLift()),
    ) {
        content()
    }
}
