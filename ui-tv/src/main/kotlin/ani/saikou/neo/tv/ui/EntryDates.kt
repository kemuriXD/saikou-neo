package ani.saikou.neo.tv.ui

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalLocale
import ani.saikou.neo.shared.account.EntryDate
import ani.saikou.neo.shared.account.ListDate
import java.text.SimpleDateFormat
import java.util.Calendar

/** The date here. Calendar rather than java.time, which older Fire TVs don't have. */
internal fun today(): ListDate =
    Calendar.getInstance().run {
        ListDate(get(Calendar.YEAR), get(Calendar.MONTH) + 1, get(Calendar.DAY_OF_MONTH))
    }

/** A date from a list, as far as it goes: "16 Jan 2026", "Jan 2026" or "2026". */
@Composable
internal fun EntryDate.shown(): String =
    format(
        if (month == null) {
            "y"
        } else if (day == null) {
            "MMMy"
        } else {
            "dMMMy"
        },
    )

/** The name of this date's month, such as "January". */
@Composable
internal fun EntryDate.monthName(): String = format("LLLL")

@Composable
private fun EntryDate.format(fields: String): String {
    val locale = LocalLocale.current.platformLocale
    val at = Calendar.getInstance().apply { set(year ?: 1, (month ?: 1) - 1, day ?: 1, 0, 0, 0) }
    return SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, fields), locale).format(at.time)
}
