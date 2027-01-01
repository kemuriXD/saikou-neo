package ani.saikou.neo.tv.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.focusLift

internal const val SEARCH_FIELD_TAG = "search-field"

internal fun keyTag(key: Char) = "key-$key"

internal fun keySetTag(set: KeySet) = "key-set-${set.name}"

private val FieldHeight = 46.dp
private val FieldGap = 14.dp
private val KeyHeight = 38.5.dp
private val KeyGap = 6.dp

// Between the letters, the numbers and the keys that do something.
private val GroupGap = 13.5.dp
private const val KEY_COLUMNS = 6
private const val NUMBER_COLUMNS = 5
private const val NUMBERS = "1234567890"

/** What the top five rows of keys type. Titles use all three, so each set is one key away. */
internal enum class KeySet(
    val keys: String,
    val label: String,
    val spoken: Int,
) {
    LETTERS("abcdefghijklmnopqrstuvwxyz'-:!", "abc", R.string.search_letters),
    ACCENTS("àáâãäåæçèéêëìíîïñòóôõöøōßùúûüū", "é ñ ü", R.string.search_accents),
    SYMBOLS("!?:;,.'\"-_&@#%*+/=~()[]<>★☆♪♡×", "# & !", R.string.search_symbols),
}

/**
 * The query in its field over the keys: letters, accents or symbols, then the numbers, which stay, the three sets to
 * choose from, and Space, Delete and Clear. [first] is the first key.
 */
@Composable
internal fun SearchKeys(
    query: String,
    first: FocusRequester,
    onType: (key: Char) -> Unit,
    onDelete: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NeoTheme.colors
    var set by rememberSaveable { mutableStateOf(KeySet.LETTERS) }
    Column(modifier) {
        Field(query)
        Spacer(Modifier.height(FieldGap))
        Column(verticalArrangement = Arrangement.spacedBy(KeyGap)) {
            set.keys.chunked(KEY_COLUMNS).forEachIndexed { index, row ->
                // The field above only shows the query, so Up from the top row stays here rather than jumping across to
                // the filters (#364).
                val top = if (index == 0) Modifier.focusProperties { up = FocusRequester.Cancel } else Modifier
                KeyRow {
                    row.forEachIndexed { column, key ->
                        val focus = if (index == 0 && column == 0) Modifier.focusRequester(first) else Modifier
                        Key(key.toString(), { onType(key) }, top.then(focus).testTag(keyTag(key)).weight(1f))
                    }
                }
            }
        }
        Spacer(Modifier.height(GroupGap))
        Column(verticalArrangement = Arrangement.spacedBy(KeyGap)) {
            NUMBERS.chunked(NUMBER_COLUMNS).forEach { row ->
                KeyRow { row.forEach { key -> Key(key.toString(), { onType(key) }, Modifier.testTag(keyTag(key)).weight(1f)) } }
            }
        }
        Spacer(Modifier.height(GroupGap))
        Column(verticalArrangement = Arrangement.spacedBy(KeyGap)) {
            KeyRow {
                KeySet.entries.forEach { choice ->
                    val spoken = stringResource(choice.spoken)
                    Key(
                        choice.label,
                        { set = choice },
                        Modifier
                            .testTag(keySetTag(choice))
                            .semantics {
                                contentDescription = spoken
                                selected = choice == set
                            }.weight(1f),
                        fill = colors.glassMid,
                        style = NeoTheme.typography.label,
                        chosen = choice == set,
                    )
                }
            }
            KeyRow {
                val style = NeoTheme.typography.label
                Key(stringResource(R.string.search_space), { onType(' ') }, Modifier.weight(1f), colors.glassMid, style)
                Key(stringResource(R.string.search_delete), onDelete, Modifier.weight(1f), colors.glassMid, style)
                Key(stringResource(R.string.search_clear), onClear, Modifier.weight(1f), colors.glassMid, style)
            }
        }
    }
}

@Composable
private fun KeyRow(keys: @Composable RowScope.() -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(KeyGap), content = keys)

/** What's typed so far, with the cursor after it. The end of a long search stays in view. */
@Composable
private fun Field(query: String) {
    val colors = NeoTheme.colors
    Row(
        Modifier
            .testTag(SEARCH_FIELD_TAG)
            .fillMaxWidth()
            .height(FieldHeight)
            .background(colors.glassMid, CircleShape)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(NeoIcons.Search, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(17.dp))
        if (query.isEmpty()) {
            Text(stringResource(R.string.search_label), style = NeoTheme.typography.labelLarge, color = colors.textSecondary, maxLines = 1)
        } else {
            Text(
                query,
                Modifier.weight(1f, fill = false),
                style = NeoTheme.typography.labelLarge,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.StartEllipsis,
            )
            Box(Modifier.size(2.dp, 20.dp).background(colors.accentFill))
        }
    }
}

/** One key: glass at rest; white, with a glow and growth, on focus. The [chosen] set has a line round it. */
@Composable
private fun Key(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier,
    fill: Color = NeoTheme.colors.glassLow,
    style: TextStyle = NeoTheme.typography.rowTitle,
    chosen: Boolean = false,
) {
    val colors = NeoTheme.colors
    val dimensions = NeoTheme.dimensions
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.height(KeyHeight),
        shape = ClickableSurfaceDefaults.shape(shape),
        border =
            ClickableSurfaceDefaults.border(
                border = if (chosen) Border(BorderStroke(1.5.dp, colors.lineStrong), shape = shape) else Border.None,
            ),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = fill,
                contentColor = colors.textPrimary,
                focusedContainerColor = colors.focusFill,
                focusedContentColor = colors.focusText,
                pressedContainerColor = colors.focusFill,
                pressedContentColor = colors.focusText,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = dimensions.focusScale),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = focusLift()),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(label, style = style, maxLines = 1) }
    }
}
