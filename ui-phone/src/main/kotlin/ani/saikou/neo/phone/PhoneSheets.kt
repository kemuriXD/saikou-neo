package ani.saikou.neo.phone

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ani.saikou.neo.phone.theme.PhoneColors
import ani.saikou.neo.phone.theme.PhoneDimensions
import kotlinx.coroutines.launch

/** Slides a sheet away, then does what the button was for. */
internal fun interface CloseSheet {
    fun then(action: () -> Unit)
}

/**
 * The design's sheet: a card that floats in from the screen's edges, over a dimmed screen. It scrolls when large text
 * makes it taller than the screen. A button in [content] leaves through the [CloseSheet], so the sheet slides away first.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PhoneSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.(CloseSheet) -> Unit,
) {
    val state = rememberBottomSheetState(SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    val scope = rememberCoroutineScope()
    var leaving by remember { mutableStateOf(false) }
    val close =
        CloseSheet { action ->
            if (leaving) return@CloseSheet
            leaving = true
            scope.launch {
                try {
                    state.hide()
                } finally {
                    action()
                }
            }
        }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = Color.Transparent,
        contentColor = PhoneColors.textPrimary,
        scrimColor = PhoneColors.scrim,
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0) },
    ) {
        val shape = RoundedCornerShape(PhoneDimensions.radiusSheet)
        Column(
            modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(PhoneDimensions.sheetInset)
                .clip(shape)
                .background(PhoneColors.sheet)
                .background(SheetSheen)
                .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
                .verticalScroll(rememberScrollState())
                .padding(start = 14.dp, end = 14.dp, top = 18.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(PhoneDimensions.space2),
        ) { content(close) }
    }
}

/** A sheet's [title] and [body]. With an [icon] it's a question, centred under the icon's tile. */
@Composable
internal fun SheetHeading(
    title: String,
    body: String? = null,
    @DrawableRes icon: Int? = null,
) {
    val centred = icon != null
    Column(
        Modifier.fillMaxWidth().padding(horizontal = PhoneDimensions.space2, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(if (centred) PhoneDimensions.space2 else PhoneDimensions.space1),
        horizontalAlignment = if (centred) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        icon?.let {
            Box(
                Modifier.size(60.dp).background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(PhoneDimensions.radiusXl)),
                contentAlignment = Alignment.Center,
            ) { Icon(painterResource(it), contentDescription = null, Modifier.size(26.dp)) }
        }
        val align = if (centred) TextAlign.Center else TextAlign.Start
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = align, modifier = Modifier.semantics { heading() })
        body?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = PhoneColors.textSecondary, textAlign = align) }
    }
}

/** A sheet's buttons, one above the other. */
@Composable
internal fun SheetActions(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(top = PhoneDimensions.space2),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

/** Asks before something that's hard to undo: the safe answer [keep] is the main button, and [act] is under it in red. */
@Composable
internal fun ConfirmSheet(
    @DrawableRes icon: Int,
    title: String,
    body: String,
    keep: String,
    act: String,
    onDismiss: () -> Unit,
    onAct: () -> Unit,
) {
    PhoneSheet(onDismiss) { close ->
        SheetHeading(title, body, icon)
        SheetActions {
            PhoneButton(onClick = { close.then(onDismiss) }, modifier = WIDE) { ButtonLabel(keep) }
            PhoneButton(onClick = { close.then(onAct) }, modifier = WIDE, look = ButtonLook.Danger) { ButtonLabel(act, icon) }
        }
    }
}

/** The corners and colours of a text field, for Material's OutlinedTextField. */
internal val FieldShape = RoundedCornerShape(PhoneDimensions.radiusField)

@Composable
internal fun fieldColors() =
    OutlinedTextFieldDefaults.colors(
        focusedContainerColor = PhoneColors.glassMid,
        unfocusedContainerColor = PhoneColors.glassLow,
        errorContainerColor = PhoneColors.glassLow,
        focusedBorderColor = PhoneColors.textSecondary,
        unfocusedBorderColor = PhoneColors.lineStrong,
        cursorColor = PhoneColors.accentFill,
        focusedLabelColor = PhoneColors.textSecondary,
        unfocusedLabelColor = PhoneColors.textTertiary,
        focusedSupportingTextColor = PhoneColors.textTertiary,
        unfocusedSupportingTextColor = PhoneColors.textTertiary,
    )

/** Light falling on the top of a sheet. */
private val SheetSheen =
    Brush.verticalGradient(
        0f to Color.White.copy(alpha = 0.09f),
        0.45f to Color.White.copy(alpha = 0.02f),
        1f to Color.Transparent,
    )
