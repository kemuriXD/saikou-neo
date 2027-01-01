package ani.saikou.neo.tv.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import ani.saikou.neo.tv.theme.NeoTheme

// From the design: the settings are 600 dp wide, and start level with the screen's title.
internal val PaneTop = 42.dp
internal val PaneWidth = 600.dp

// Where a message starts in a category with nothing in it yet.
internal val EmptyTop = 132.dp

private val GroupGap = 24.dp
private val GroupHeadingGap = 11.dp
private val ListGap = 8.dp

// A scrolling column clips what's in it, so it reaches this far past the pane for the shadow under what has focus.
private val FocusRoom = 24.dp

/** A category's groups, one under another. They scroll to what has focus when there are more than fit. */
@Composable
internal fun SettingsGroups(content: @Composable ColumnScope.() -> Unit) =
    Column(
        Modifier
            .wrapContentWidth(Alignment.Start, unbounded = true)
            .offset(x = -FocusRoom)
            .width(PaneWidth + FocusRoom * 2)
            .verticalScroll(rememberScrollState())
            .padding(start = FocusRoom, top = PaneTop, end = FocusRoom, bottom = NeoTheme.dimensions.safeY),
        verticalArrangement = Arrangement.spacedBy(GroupGap),
        content = content,
    )

/** A [title] over [content]. */
@Composable
internal fun SettingsSection(
    title: String,
    content: @Composable () -> Unit,
) = Column(verticalArrangement = Arrangement.spacedBy(GroupHeadingGap)) {
    GroupTitle(title)
    content()
}

/** A group's [title] over its rows, which share a card. */
@Composable
internal fun SettingsGroup(
    title: String,
    rows: @Composable ColumnScope.() -> Unit,
) = SettingsSection(title) {
    val shape = RoundedCornerShape(NeoTheme.dimensions.radiusLg)
    Column(Modifier.fillMaxWidth().background(NeoTheme.colors.row, shape).border(1.dp, NeoTheme.colors.lineSoft, shape), content = rows)
}

/** A group's [title] over the things in it, such as your sources, each a row of its own, and then its buttons. */
@Composable
internal fun SettingsListGroup(
    title: String,
    buttons: (@Composable () -> Unit)? = null,
    rows: @Composable ColumnScope.() -> Unit,
) = Column(verticalArrangement = Arrangement.spacedBy(GroupHeadingGap)) {
    GroupTitle(title)
    Column(verticalArrangement = Arrangement.spacedBy(ListGap), content = rows)
    buttons?.invoke()
}

@Composable
private fun GroupTitle(text: String) =
    Text(
        text,
        style = NeoTheme.typography.title.copy(fontWeight = FontWeight.Bold),
        color = NeoTheme.colors.textPrimary,
        modifier = Modifier.semantics { heading() },
    )
