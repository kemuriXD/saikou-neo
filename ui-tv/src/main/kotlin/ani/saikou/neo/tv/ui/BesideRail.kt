package ani.saikou.neo.tv.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusTargetModifierNode
import androidx.compose.ui.focus.Focusability
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.getFocusedRect
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.requestFocusForChildInRootBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement
import ani.saikou.neo.shared.account.AniListProfile
import kotlin.math.roundToInt

/**
 * A screen's [content] with the sidebar down its left, on [section]. Left from the screen's first column opens the
 * sidebar; Right, Back or selecting [section] again closes it, back to whatever had focus. Choosing another section calls
 * [onSelect], and so does [section] itself from a page further in than its [top] one.
 *
 * Only Left goes in, so Up and Down on the screen never land there. While it's open the screen can't take focus back by
 * itself, such as when it finishes loading.
 *
 * While the screen has a panel or a dialog open, the sidebar dims with the rest of it ([CoversScreen]).
 */
@Composable
internal fun BesideRail(
    section: Section,
    onSelect: (Section) -> Unit,
    profile: AniListProfile?,
    modifier: Modifier = Modifier,
    top: Boolean = true,
    // Settings has its own list down the left, so the sidebar only shows there while it's open.
    hidden: Boolean = false,
    // How the screen takes focus back, when it keeps track of that itself.
    onReturn: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val place = remember { ScreenPlace() }
    val screen = remember { FocusRequester() }
    val covers = remember { ScreenCovers() }
    val railAlpha by animateFloatAsState(if (covers.open > 0) COVERED_RAIL else 1f, label = "rail")
    val takeFocus = onReturn ?: { val _ = screen.requestFocus() }
    Box(modifier.focusGroup()) {
        Box(
            Modifier
                .focusProperties {
                    onEnter = { if (place.railOpen && !place.returning) cancelFocusChange() }
                    onExit = {
                        when (requestedFocusDirection) {
                            FocusDirection.Left -> place.keep()
                            FocusDirection.Up, FocusDirection.Down, FocusDirection.Right -> cancelFocusChange()
                        }
                    }
                }.focusRequester(screen)
                .then(ScreenPlaceElement(place)),
        ) { CompositionLocalProvider(LocalScreenCovers provides covers, content = content) }
        NeoRail(
            section = section,
            onSelect = onSelect,
            onClose = { place.goBack(takeFocus) },
            profile = profile,
            top = top,
            hidden = hidden,
            modifier =
                Modifier
                    .graphicsLayer { alpha = railAlpha }
                    .onFocusChanged {
                        place.railOpen = it.hasFocus
                        place.opening = false
                    }.focusProperties {
                        onEnter = {
                            // Android gives focus to the top left corner when what had it goes, and that's the screen's to take.
                            if (requestedFocusDirection == FocusDirection.Left) {
                                place.opening = true
                            } else if (!place.opening) {
                                cancelFocusChange()
                                takeFocus()
                            }
                        }
                    }.focusGroup(),
        )
    }
}

// From the design: how much of the sidebar shows beside an open panel.
private const val COVERED_RAIL = 0.5f

/** How many panels and dialogs a screen has open, for the sidebar beside it. */
private class ScreenCovers {
    var open by mutableIntStateOf(0)
}

private val LocalScreenCovers = staticCompositionLocalOf<ScreenCovers?> { null }

/** Dims the sidebar while this is shown. For what covers the screen beside it, such as a panel. */
@Composable
internal fun CoversScreen() {
    val covers = LocalScreenCovers.current ?: return
    DisposableEffect(covers) {
        covers.open++
        onDispose { covers.open-- }
    }
}

/** Where focus was on a screen when its sidebar opened. */
private class ScreenPlace {
    var railOpen = false

    /** Left is on its way into the sidebar, which then picks its own item. */
    var opening = false
    var returning = false
        private set
    var node: ScreenPlaceNode? = null
    private var focused: Rect? = null

    fun keep() {
        focused = node?.focusedRect()
    }

    /** Focuses what had focus, or what's [otherwise] first if it's gone. */
    fun goBack(otherwise: () -> Unit) {
        returning = true
        val rect = focused
        focused = null
        if (rect == null || node?.focusAt(rect) != true) {
            otherwise()
            // The place isn't found while the sidebar's focused item lies over it, so it's tried again with focus off that.
            if (rect != null) node?.focusAt(rect)
        }
        returning = false
    }
}

private data class ScreenPlaceElement(
    val place: ScreenPlace,
) : ModifierNodeElement<ScreenPlaceNode>() {
    override fun create() = ScreenPlaceNode(place)

    override fun update(node: ScreenPlaceNode) {
        node.place = place
    }
}

/** A focus group that can say where its focused item is, and focus the one at a place. */
private class ScreenPlaceNode(
    var place: ScreenPlace,
) : DelegatingNode() {
    private val group = delegate(FocusTargetModifierNode(focusability = Focusability.Never))

    override fun onAttach() {
        place.node = this
    }

    override fun onDetach() {
        if (place.node === this) place.node = null
    }

    fun focusedRect(): Rect? = group.getFocusedRect()

    fun focusAt(rect: Rect): Boolean =
        requestFocusForChildInRootBounds(rect.left.roundToInt(), rect.top.roundToInt(), rect.right.roundToInt(), rect.bottom.roundToInt())
}
