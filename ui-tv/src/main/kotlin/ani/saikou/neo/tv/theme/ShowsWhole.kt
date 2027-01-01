package ani.saikou.neo.tv.theme

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.relocation.BringIntoViewModifierNode
import androidx.compose.ui.relocation.bringIntoView

/**
 * Lists scroll to show all of this when something in it takes focus, such as a button in a space as tall as the cards
 * beside it, so the row rests where it does for a card.
 */
internal fun Modifier.showsWhole(): Modifier = this then ShowsWholeElement

private data object ShowsWholeElement : ModifierNodeElement<ShowsWholeNode>() {
    override fun create() = ShowsWholeNode()

    override fun update(node: ShowsWholeNode) = Unit

    override fun InspectorInfo.inspectableProperties() {
        name = "showsWhole"
    }
}

private class ShowsWholeNode :
    Modifier.Node(),
    BringIntoViewModifierNode {
    override suspend fun bringIntoView(
        childCoordinates: LayoutCoordinates,
        boundsProvider: () -> Rect?,
    ) = bringIntoView()
}
