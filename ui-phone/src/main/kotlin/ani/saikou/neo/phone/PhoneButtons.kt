package ani.saikou.neo.phone

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ani.saikou.neo.phone.theme.PhoneColors
import ani.saikou.neo.phone.theme.PhoneDimensions

/** How a button looks: one [Primary] on a screen, [Glass] beside it, [Quiet] for a way out, [Danger] to remove or sign out. */
internal enum class ButtonLook { Primary, Glass, Quiet, Danger }

/** The design's button: a 50 dp pill that grows with the system's text size. Fill it with a [ButtonLabel]. */
@Composable
internal fun PhoneButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    look: ButtonLook = ButtonLook.Primary,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val fill =
        when (look) {
            ButtonLook.Primary -> PhoneColors.focusFill
            ButtonLook.Glass, ButtonLook.Danger -> PhoneColors.glassMid
            ButtonLook.Quiet -> Color.Transparent
        }
    val text =
        when (look) {
            ButtonLook.Primary -> PhoneColors.focusText
            ButtonLook.Glass, ButtonLook.Quiet -> PhoneColors.textPrimary
            ButtonLook.Danger -> PhoneColors.error
        }
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = PhoneDimensions.button),
        enabled = enabled,
        shape = CircleShape,
        colors =
            ButtonDefaults.buttonColors(
                containerColor = fill,
                contentColor = text,
                disabledContainerColor = if (look == ButtonLook.Quiet) Color.Transparent else PhoneColors.glassLow,
                disabledContentColor = PhoneColors.textPrimary.copy(alpha = DISABLED_TEXT),
            ),
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 8.dp),
        content = content,
    )
}

/** A button's words, with its [icon] before them. */
@Composable
internal fun ButtonLabel(
    text: String,
    @DrawableRes icon: Int? = null,
) {
    if (icon != null) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(19.dp))
        Spacer(Modifier.width(8.dp))
    }
    Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
}

@Composable
internal fun ButtonLabel(
    @StringRes text: Int,
    @DrawableRes icon: Int? = null,
) = ButtonLabel(stringResource(text), icon)

/** A full-width button, as at the foot of a page or a sheet. */
internal val WIDE = Modifier.fillMaxWidth()

/** The design's switch. The row it's in does the toggling, so it only shows whether it's [on]. */
@Composable
internal fun PhoneSwitch(
    on: Boolean,
    enabled: Boolean = true,
) {
    Switch(
        checked = on,
        onCheckedChange = null,
        enabled = enabled,
        // Something in the knob keeps it at 24 dp both ways, where Material shrinks it when off.
        thumbContent = {},
        colors =
            SwitchDefaults.colors(
                checkedThumbColor = PhoneColors.focusFill,
                checkedTrackColor = PhoneColors.accentFill,
                checkedBorderColor = Color.Transparent,
                uncheckedThumbColor = PhoneColors.focusFill,
                uncheckedTrackColor = PhoneColors.glassHigh,
                uncheckedBorderColor = Color.Transparent,
                disabledUncheckedBorderColor = Color.Transparent,
            ),
    )
}

private const val DISABLED_TEXT = 0.5f
