package ani.saikou.neo.tv.ui

import ani.saikou.neo.shared.account.ListDate
import java.util.Calendar

/** The date here. Calendar rather than java.time, which older Fire TVs don't have. */
internal fun today(): ListDate =
    Calendar.getInstance().run {
        ListDate(get(Calendar.YEAR), get(Calendar.MONTH) + 1, get(Calendar.DAY_OF_MONTH))
    }
