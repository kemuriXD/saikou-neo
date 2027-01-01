package ani.saikou.neo.tv.settings

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ani.saikou.neo.shared.pairing.PairedPhoneRow
import ani.saikou.neo.shared.pairing.PairedPhonesState
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.ui.ListTile
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoButtonRow
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.NeoListRow
import ani.saikou.neo.tv.ui.NeoMessage
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Settings > Paired phones (ADR 0044): [state] lists the phones that can reach this TV, or is null where the TV can't
 * have any, which hides the category. OK on one asks whether to forget it, through [onAskRemove], then [onKeep] or [onRemove]. Pair a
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

internal fun phoneRowTag(id: String) = "phone-$id"

/** Where focus goes once the list or the question changes. */
internal sealed interface PhoneFocus {
    /** The phone at [index], or the one before it, once [gone] has left the list. */
    data class Row(
        val index: Int,
        val gone: String,
    ) : PhoneFocus

    /** Back to [id]'s row, once Keep it puts the question away. */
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

    /** The first phone, or Pair a phone when there are none. */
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

/**
 * Your phones, where OK on one asks whether to forget it, with Pair a phone under them. With none, a message on what a
 * paired phone is for and the same button.
 */
@Composable
internal fun PairedPhonesPane(
    phones: PairedPhones,
    ui: PhonesUi,
    category: FocusRequester,
) {
    val state = phones.state ?: return
    val rows = state.phones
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
    if (rows == null) return
    val toCategory = Modifier.focusProperties { left = category }
    // Always below the list, so another phone can pair without removing one (#730).
    val pair: @Composable () -> Unit = {
        NeoButton(
            stringResource(R.string.report_pair_phone),
            onClick = phones.onPairPhone,
            icon = NeoIcons.Qr,
            modifier = toCategory.testTag(PHONES_PAIR_TAG).focusRequester(ui.pair),
        )
    }
    if (rows.isEmpty()) {
        NeoMessage(
            NeoIcons.Phone,
            stringResource(R.string.settings_phones_empty_title),
            stringResource(R.string.settings_phones_empty_body),
            Modifier.padding(top = EmptyTop),
        ) { pair() }
        return
    }
    SettingsGroups {
        SettingsListGroup(
            stringResource(R.string.settings_phones_yours),
            buttons = { NeoButtonRow(Modifier.padding(top = 11.dp)) { pair() } },
        ) {
            rows.forEach { row ->
                key(row.id) {
                    NeoListRow(
                        row.name,
                        stringResource(R.string.settings_phones_paired, pairedDate(row.pairedAtEpochSeconds)),
                        onClick = { phones.onAskRemove(row.id) },
                        modifier = toCategory.focusRequester(ui.row(row.id)).testTag(phoneRowTag(row.id)),
                    ) { focused -> ListTile(NeoIcons.Phone, focused) }
                }
            }
        }
    }
}

/** The day it paired, with the year when that isn't this year. */
private fun pairedDate(epochSeconds: Long): String {
    val at = epochSeconds * 1000
    val year = { millis: Long -> Calendar.getInstance().apply { timeInMillis = millis }.get(Calendar.YEAR) }
    val pattern = if (year(at) == year(System.currentTimeMillis())) "d MMM" else "d MMM yyyy"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(at))
}

/** Forget this phone? In the middle of the dimmed screen, with Keep it focused first. */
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
        icon = NeoIcons.Phone,
        goIcon = NeoIcons.Remove,
    )
}
