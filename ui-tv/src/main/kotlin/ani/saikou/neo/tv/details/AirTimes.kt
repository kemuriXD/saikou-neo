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
import java.util.Date
import kotlin.time.Duration.Companion.days

/** When an episode airs, [at] in epoch seconds: "Thursday, 14:00" within a week, or else the date, such as "6 March". */
@Composable
internal fun airTime(at: Long): String {
    val context = LocalContext.current
    val locale = LocalLocale.current.platformLocale
    val date = Date(at * 1000)
    val soon = at * 1000 - System.currentTimeMillis() < 6.days.inWholeMilliseconds
    if (!soon) return remember(at, locale) { SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "dMMMM"), locale).format(date) }
    val day = remember(at, locale) { SimpleDateFormat("EEEE", locale).format(date) }
    return stringResource(R.string.details_day_and_time, day, DateFormat.getTimeFormat(context).format(date))
}

/** The whole date, such as "16 January 2026". */
@Composable
internal fun AirDate.inFull(): String {
    val locale = LocalLocale.current.platformLocale
    return remember(this, locale) { SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "dMMMMy"), locale).format(calendar().time) }
}
