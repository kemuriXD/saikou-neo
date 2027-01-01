package ani.saikou.neo.phone

import android.os.Build
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ani.saikou.neo.phone.theme.PhoneColors

/**
 * The bottom bar's tabs, in order. Each keeps its own back stack, which starts on [root]. A tab without one has no
 * screen yet, so the bar leaves it out: give it a [root] to switch it on.
 */
internal enum class PhoneTab(
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int,
    @param:DrawableRes val selectedIcon: Int,
    val root: PhoneScreen?,
) {
    Home(R.string.tab_home, R.drawable.icon_home, R.drawable.icon_home_filled, PhoneScreen.Home),
    Search(R.string.tab_search, R.drawable.icon_search, R.drawable.icon_search_filled, null),
    Tvs(R.string.tab_tvs, R.drawable.icon_tv, R.drawable.icon_tv_filled, null),
    Profile(R.string.tab_profile, R.drawable.icon_person, R.drawable.icon_person_filled, PhoneScreen.Account),
    ;

    companion object {
        /** The tabs the bar shows. */
        val shown = entries.filter { it.root != null }
    }
}

/** How much of the bottom of a screen the bar covers, with the system's own bar under it. Zero where there's no bar. */
@Suppress("CompositionLocalAllowlist") // Every page needs it, however deep it sits.
internal val LocalBarSpace = compositionLocalOf { 0.dp }

/** Keeps what this draws in [layer] too, so the bar can blur the part that's behind it. */
internal fun Modifier.behindBar(layer: GraphicsLayer): Modifier =
    drawWithContent {
        layer.record { this@drawWithContent.drawContent() }
        drawLayer(layer)
    }

/**
 * The bar that floats over the bottom of a tab. From Android 12 it blurs the screen in [behind]; older phones get a
 * nearly solid fill. It grows with the system's text size.
 */
@Composable
internal fun PhoneNavBar(
    selected: PhoneTab,
    onSelect: (PhoneTab) -> Unit,
    modifier: Modifier = Modifier,
    behind: GraphicsLayer? = null,
) {
    Box(
        modifier
            .fillMaxWidth()
            // At least 12 dp up, and clear of the system's buttons or gesture line.
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets(bottom = 12.dp)))
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .widthIn(max = MAX_WIDTH)
                .fillMaxWidth()
                .clip(BarShape)
                .barFill(behind)
                .border(1.dp, BarEdge, BarShape)
                .padding(6.dp)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            PhoneTab.shown.forEach { tab ->
                BarTab(tab, tab == selected, Modifier.weight(1f)) { onSelect(tab) }
            }
        }
    }
}

@Composable
private fun BarTab(
    tab: PhoneTab,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .heightIn(min = 52.dp)
            .clip(TabShape)
            .background(if (selected) PhoneColors.barSelected else Color.Transparent)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            painterResource(if (selected) tab.selectedIcon else tab.icon),
            contentDescription = null,
            Modifier.size(24.dp),
            tint = if (selected) PhoneColors.accentText else PhoneColors.textSecondary,
        )
        Text(
            stringResource(tab.label),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else null,
            color = if (selected) PhoneColors.textPrimary else PhoneColors.textSecondary,
            maxLines = 1,
        )
    }
}

@Composable
private fun Modifier.barFill(behind: GraphicsLayer?): Modifier {
    if (behind == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return background(PhoneColors.barSolid)
    val blurred = rememberGraphicsLayer()
    var at by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { at = it.positionInRoot() }.drawBehind {
        val radius = BLUR.toPx()
        blurred.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
        blurred.record { translate(-at.x, -at.y) { drawLayer(behind) } }
        drawRect(PhoneColors.bgBase)
        drawLayer(blurred)
        drawRect(PhoneColors.bar)
    }
}

private val MAX_WIDTH: Dp = 480.dp
private val BLUR = 15.dp
private val BarShape = RoundedCornerShape(32.dp)
private val TabShape = RoundedCornerShape(27.dp)
private val BarEdge = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.26f), Color.White.copy(alpha = 0.07f)))
