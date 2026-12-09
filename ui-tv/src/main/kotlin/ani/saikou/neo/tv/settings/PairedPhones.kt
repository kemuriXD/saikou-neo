package ani.saikou.neo.tv.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import ani.saikou.neo.shared.pairing.PairedPhoneRow
import ani.saikou.neo.shared.pairing.PairedPhonesState
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoIcons
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Settings > Paired phones (ADR 0044): [state] lists the phones that can reach this TV, or is null where the TV can't
 * have any, which hides the category. Remove asks first, through [onAskRemove], then [onKeep] or [onRemove]. Pair a
 * phone, below the list, calls [onPairPhone]. [onShow] reads the list again each time it comes into view.
 */
class PairedPhones(
    val state: PairedPhonesState? = null,
    val onShow: () -> Unit = {},
    val onAskRemove: (id: String) -> Unit = {},
    val onKeep: () -> Unit = {},
    val onRemove: () -> Unit = {},
    val onPairPhone: () -> Unit = {},
)

internal const val PHONES_PAIR_TAG = "phones-pair"
internal const val PHONE_REMOVE_DIALOG_TAG = "phone-remove-dialog"

internal fun phoneRemoveTag(id: String) = "phone-remove-$id"

/** Where focus goes once the list or the question changes. */
internal sealed interface PhoneFocus {
    /** The Remove at [index], or the one before it, once [gone] has left the list. */
    data class Row(
        val index: Int,
        val gone: String,
    ) : PhoneFocus

    /** Back to [id]'s Remove, once Keep it puts the question away. */
    data class Kept(
        val id: String,
    ) : PhoneFocus
}

/** Focus targets in Paired phones, kept by Settings so the category can move right into the list. */
internal class PhonesUi {
    private val rows = HashMap<String, FocusRequester>()
    val pair = FocusRequester()
    var next: PhoneFocus? by mutableStateOf(null)

    fun row(id: String): FocusRequester = rows.getOrPut(id) { FocusRequester() }

    /** The first Remove, or Pair a phone when there are none. */
    fun entry(phones: PairedPhones): FocusRequester =
        phones.state
            ?.phones
            ?.firstOrNull()
            ?.let { row(it.id) } ?: pair

    fun keep(
        phones: PairedPhones,
        id: String,
    ) {
        next = PhoneFocus.Kept(id)
        phones.onKeep()
    }

    fun remove(
        phones: PairedPhones,
        asking: PairedPhoneRow,
    ) {
        val index = phones.state?.phones?.indexOf(asking) ?: 0
        next = PhoneFocus.Row(index.coerceAtLeast(0), asking.id)
        phones.onRemove()
    }
}

private val PhoneRowHeight = 68.dp
private val PhoneRowRadius = 14.dp
private val PhoneRowPadding = 18.dp
private val PaneWidth = 596.dp
private val FocusRoom = 24.dp

/** The list of paired phones, each with Remove, or a card saying there are none, then Pair a phone. */
@Composable
internal fun PairedPhonesPane(
    phones: PairedPhones,
    ui: PhonesUi,
    category: FocusRequester,
) {
    val state = phones.state ?: return
    val rows = state.phones
    val colors = NeoTheme.colors
    LaunchedEffect(Unit) { phones.onShow() }
    LaunchedEffect(rows, state.asking) {
        if (state.asking != null || rows == null) return@LaunchedEffect
        val target =
            when (val next = ui.next) {
                is PhoneFocus.Kept -> {
                    rows.firstOrNull { it.id == next.id }?.let { ui.row(it.id) }
                }

                is PhoneFocus.Row -> {
                    if (rows.any { it.id == next.gone }) return@LaunchedEffect
                    rows.getOrNull(next.index.coerceAtMost(rows.lastIndex))?.let { ui.row(it.id) } ?: ui.pair
                }

                null -> {
                    return@LaunchedEffect
                }
            }
        ui.next = null
        val _ = runCatching { (target ?: category).requestFocus() }
    }
    val toCategory = Modifier.focusProperties { left = category }
    Column(
        // The scroll clips, so it reaches past the pane on the left and below by FocusRoom and the content moves back in:
        // a focused button's glow then isn't cut off, and everything still lines up with the other categories.
        Modifier
            .wrapContentWidth(Alignment.Start, unbounded = true)
            .offset(x = -FocusRoom)
            .width(PaneWidth + FocusRoom)
            .padding(bottom = NeoTheme.dimensions.safeY)
            .verticalScroll(rememberScrollState())
            .padding(start = FocusRoom, bottom = FocusRoom),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(R.string.settings_phones_intro),
            style = Intro,
            color = colors.textMuted,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        if (rows == null) return@Column
        if (rows.isEmpty()) {
            Column(
                Modifier.fillMaxWidth().background(colors.surfaceRaised, RoundedCornerShape(PhoneRowRadius)).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(stringResource(R.string.settings_phones_empty_title), style = Intro, color = colors.paper)
                Text(stringResource(R.string.settings_phones_empty_body), style = Intro, color = colors.textMuted)
            }
        }
        rows.forEach { row ->
            key(row.id) {
                PhoneRow(
                    row,
                    onRemove = { phones.onAskRemove(row.id) },
                    focus = ui.row(row.id),
                    category = category,
                )
            }
        }
        // Always below the list, so another phone can pair without removing one (#730).
        NeoButton(
            stringResource(R.string.report_pair_phone),
            onClick = phones.onPairPhone,
            icon = NeoIcons.Phone,
            modifier = toCategory.padding(top = 8.dp).testTag(PHONES_PAIR_TAG).focusRequester(ui.pair),
        )
    }
}

/** A phone as a row: its name, then when it paired, with Remove at the end. Focus goes to Remove, and the row lifts. */
@Composable
private fun PhoneRow(
    row: PairedPhoneRow,
    onRemove: () -> Unit,
    focus: FocusRequester,
    category: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val colors = NeoTheme.colors
    val paired = stringResource(R.string.settings_phones_paired, pairedDate(row.pairedAtEpochSeconds))
    var focused by remember { mutableStateOf(false) }
    val lift by animateColorAsState(if (focused) colors.surfaceRaised else colors.surface, label = "phone-row")
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = PhoneRowHeight)
            .background(lift, RoundedCornerShape(PhoneRowRadius))
            .padding(horizontal = PhoneRowPadding, vertical = 8.dp)
            .onFocusChanged { focused = it.hasFocus },
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(NeoIcons.Phone, contentDescription = null, tint = colors.textMuted, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f).clearAndSetSemantics {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(row.name, style = RowTitle, color = colors.paper, maxLines = 1)
            Text(paired, style = Small, color = colors.textMuted, maxLines = 1)
        }
        val remove = stringResource(R.string.settings_phones_remove)
        RowPill(
            remove,
            NeoIcons.Remove,
            "${row.name}, $paired. $remove",
            onRemove,
            Modifier.focusProperties { left = category }.focusRequester(focus).testTag(phoneRemoveTag(row.id)),
        )
    }
}

/** The day it paired, with the year when that isn't this year. */
private fun pairedDate(epochSeconds: Long): String {
    val at = epochSeconds * 1000
    val year = { millis: Long -> Calendar.getInstance().apply { timeInMillis = millis }.get(Calendar.YEAR) }
    val pattern = if (year(at) == year(System.currentTimeMillis())) "d MMM" else "d MMM yyyy"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(at))
}

/** Remove this phone? In the middle of the dimmed screen, with Keep it focused first. */
@Composable
internal fun BoxScope.RemovePhoneDialog(
    phone: PairedPhoneRow,
    active: Boolean,
    onKeep: () -> Unit,
    onRemove: () -> Unit,
) {
    ConfirmDialog(
        title = stringResource(R.string.settings_phones_remove_title, phone.name),
        body = stringResource(R.string.settings_phones_remove_body),
        stay = stringResource(R.string.settings_phones_keep),
        go = stringResource(R.string.settings_phones_remove),
        active = active,
        onStay = onKeep,
        onGo = onRemove,
        tag = PHONE_REMOVE_DIALOG_TAG,
    )
}
