package ani.saikou.neo.tv.details

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import ani.saikou.neo.shared.catalogue.AirDate
import ani.saikou.neo.tv.R
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.TimeZone
import kotlin.time.Duration.Companion.days

/** When an episode airs, [at] in epoch seconds: "Today, 14:00", "Thursday, 14:00" within a week, or else the date, such as "6 March". */
@Composable
internal fun airTime(at: Long): String {
    val context = LocalContext.current
    val locale = LocalLocale.current.platformLocale
    val date = Date(at * 1000)
    val soon = at * 1000 - System.currentTimeMillis() < 6.days.inWholeMilliseconds
    if (!soon) return remember(at, locale) { SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "dMMMM"), locale).format(date) }
    val zone = TimeZone.getDefault()
    val today = zone.dayOf(date.time) == zone.dayOf(System.currentTimeMillis())
    val day =
        if (today) stringResource(R.string.details_today) else remember(at, locale) { SimpleDateFormat("EEEE", locale).format(date) }
    return stringResource(R.string.details_day_and_time, day, DateFormat.getTimeFormat(context).format(date))
}

/** The whole date, such as "16 January 2026". */
@Composable
internal fun AirDate.inFull(): String {
    val locale = LocalLocale.current.platformLocale
    return remember(this, locale) { SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "dMMMMy"), locale).format(calendar().time) }
}

/** The date without its year while that's this year, such as "6 March", or else all of it. */
@Composable
internal fun AirDate.short(): String {
    val locale = LocalLocale.current.platformLocale
    if (year != Calendar.getInstance().get(Calendar.YEAR)) return inFull()
    return remember(this, locale) { SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "dMMMM"), locale).format(calendar().time) }
}

/** When a show starts, [at] in epoch seconds: "Starts today", "Starts Thursday" within a week, or "Starts 6 March". */
@Composable
internal fun startsText(at: Long): String {
    val locale = LocalLocale.current.platformLocale
    val now = System.currentTimeMillis()
    val zone = TimeZone.getDefault()
    val days = zone.dayOf(at * 1000) - zone.dayOf(now)
    if (days <= 0) return stringResource(R.string.details_starts_today)
    val pattern = if (days < 7) "EEEE" else DateFormat.getBestDateTimePattern(locale, "dMMMM")
    return stringResource(
        R.string.details_starts,
        remember(at, pattern, locale) { SimpleDateFormat(pattern, locale).format(Date(at * 1000)) },
    )
}

// The day [millis] falls on here, counted from 1970.
private fun TimeZone.dayOf(millis: Long): Long = Math.floorDiv(millis + getOffset(millis), 1.days.inWholeMilliseconds)
