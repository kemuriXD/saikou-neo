package ani.saikou.neo.tv.ui

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import ani.saikou.neo.shared.settings.ClockChoice
import ani.saikou.neo.tv.theme.LocalLook
import java.text.SimpleDateFormat
import java.util.Date

/** The time of day at [at], such as "14:00" or "2:00 PM", on the clock chosen in Settings. */
@Composable
internal fun timeOfDay(at: Date): String {
    val skeleton =
        when (LocalLook.current.clock) {
            ClockChoice.DEVICE -> return DateFormat.getTimeFormat(LocalContext.current).format(at)
            ClockChoice.HOURS_12 -> "hm"
            ClockChoice.HOURS_24 -> "Hm"
        }
    val locale = LocalLocale.current.platformLocale
    return SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(at)
}

/** Whether [timeOfDay] counts to 24. */
@Composable
internal fun countsTo24(): Boolean =
    when (LocalLook.current.clock) {
        ClockChoice.DEVICE -> DateFormat.is24HourFormat(LocalContext.current)
        ClockChoice.HOURS_12 -> false
        ClockChoice.HOURS_24 -> true
    }
