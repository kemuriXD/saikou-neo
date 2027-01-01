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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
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
import ani.saikou.neo.tv.ui.TvTextField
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
 * Left and Right from the field start from its cursor, which can have our keys beside it, just below. They're for the
 * sidebar and the results, so the keys don't take focus meanwhile.
 */
internal class PassingKeys {
    var passing = false
        private set

    fun pass(move: () -> Unit) {
        passing = true
        move()
        passing = false
    }
}

/**
 * The keys of our own, under the search [field]: letters, accents or symbols, then the numbers, which stay, the three sets to
 * choose from, and Space, Delete and Clear. [first] is the first key, and Up from the top row goes [up] to the field.
 */
@Composable
internal fun SearchKeys(
    first: FocusRequester,
    up: FocusRequester,
    onType: (key: Char) -> Unit,
    onDelete: () -> Unit,
    onClear: () -> Unit,
    passing: PassingKeys,
    modifier: Modifier = Modifier,
    field: @Composable () -> Unit,
) {
    val colors = NeoTheme.colors
    val reach = Modifier.focusProperties { canFocus = !passing.passing }
    var set by rememberSaveable { mutableStateOf(KeySet.LETTERS) }
    Column(modifier) {
        field()
        Spacer(Modifier.height(FieldGap))
        Column(verticalArrangement = Arrangement.spacedBy(KeyGap)) {
            set.keys.chunked(KEY_COLUMNS).forEachIndexed { index, row ->
                // Up from any key of the top row goes to the field, never across to the filters (#364).
                val top = if (index == 0) Modifier.focusProperties { this.up = up } else Modifier
                KeyRow {
                    row.forEachIndexed { column, key ->
                        val focus = if (index == 0 && column == 0) Modifier.focusRequester(first) else Modifier
                        Key(
                            key.toString(),
                            { onType(key) },
                            reach
                                .then(top)
                                .then(focus)
                                .testTag(keyTag(key))
                                .weight(1f),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(GroupGap))
        Column(verticalArrangement = Arrangement.spacedBy(KeyGap)) {
            NUMBERS.chunked(NUMBER_COLUMNS).forEach { row ->
                KeyRow { row.forEach { key -> Key(key.toString(), { onType(key) }, reach.testTag(keyTag(key)).weight(1f)) } }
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
                        reach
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
                Key(stringResource(R.string.search_space), { onType(' ') }, reach.weight(1f), colors.glassMid, style)
                Key(stringResource(R.string.search_delete), onDelete, reach.weight(1f), colors.glassMid, style)
                Key(stringResource(R.string.search_clear), onClear, reach.weight(1f), colors.glassMid, style)
            }
        }
    }
}

@Composable
private fun KeyRow(keys: @Composable RowScope.() -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(KeyGap), content = keys)

/**
 * What's typed so far. OK types in it with the TV's own keyboard, whose Search key calls [onSearch]. With no keyboard on
 * the TV, OK calls [onNoKeyboard].
 */
@Composable
internal fun SearchField(
    query: String,
    onText: (text: String) -> Unit,
    onSearch: () -> Unit,
    onNoKeyboard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NeoTheme.colors
    val style = NeoTheme.typography.labelLarge
    val text = rememberTextFieldState(query)
    val send by rememberUpdatedState(onText)
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(text) { snapshotFlow { text.text.toString() }.collect { send(it) } }
    // Our own keys and the recent searches change the query from outside, and only while the field doesn't have focus.
    LaunchedEffect(query, focused) {
        if (!focused && !text.text.contentEquals(query)) text.setTextAndPlaceCursorAtEnd(query)
    }
    TvTextField(
        text = text,
        label = stringResource(R.string.search_label),
        options = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
        onAction = onSearch,
        style = style.copy(color = colors.focusText),
        cursor = colors.accentFill,
        // Spaces alone don't make a query.
        inputTransformation = { if (asCharSequence().isBlank()) replace(0, length, "") },
        onNoKeyboard = onNoKeyboard,
        modifier = modifier.onFocusChanged { focused = it.isFocused }.testTag(SEARCH_FIELD_TAG),
    ) { _, inner ->
        val content = if (focused) colors.focusText else colors.textPrimary
        Row(
            Modifier
                .fillMaxWidth()
                .height(FieldHeight)
                .background(if (focused) colors.focusFill else colors.glassMid, CircleShape)
                .padding(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(NeoIcons.Search, contentDescription = null, tint = content, modifier = Modifier.size(17.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(
                        stringResource(R.string.search_label),
                        style = style,
                        color = if (focused) colors.focusTextMuted else colors.textSecondary,
                        maxLines = 1,
                    )
                } else if (!focused) {
                    // Without focus the field doesn't follow its cursor, and our keys type at the end.
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            query,
                            Modifier.weight(1f, fill = false),
                            style = style,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.StartEllipsis,
                        )
                        Box(Modifier.size(2.dp, 20.dp).background(colors.accentFill))
                    }
                }
                Box(Modifier.alpha(if (focused) 1f else 0f)) { inner() }
            }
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
