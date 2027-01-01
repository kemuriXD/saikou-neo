package ani.saikou.neo.shared.library

import ani.saikou.neo.shared.account.EntryDate
import ani.saikou.neo.shared.account.ListDate
import ani.saikou.neo.shared.account.onEntry

public enum class DatePart { DAY, MONTH, YEAR }

/**
 * This date with its [part] moved [by] as many, never past [today]. Days run on into the next month, and a day the new
 * month doesn't have becomes its last. With no date yet, any move starts at [today].
 */
public fun EntryDate?.moved(
    part: DatePart,
    by: Int,
    today: ListDate,
): EntryDate {
    val from = this?.whole() ?: return today.onEntry
    val moved =
        when (part) {
            DatePart.DAY -> from.daysOn(by)
            DatePart.MONTH -> from.monthsOn(by)
            DatePart.YEAR -> from.monthsOn(by * MONTHS)
        }
    return moved.coerceIn(compareBy(ListDate::year, ListDate::month, ListDate::day), ListDate(FIRST_YEAR, 1, 1), today).onEntry
}

// AniList keeps some dates as only a year, or a year and a month.
internal fun EntryDate.whole(): ListDate? = year?.let { ListDate(it, month ?: 1, day ?: 1) }

private fun ListDate.daysOn(by: Int): ListDate {
    var at = copy(day = day + by)
    while (at.day < 1) at = at.copy(day = 1).monthsOn(-1).let { it.copy(day = at.day + daysIn(it.year, it.month)) }
    while (at.day > daysIn(at.year, at.month)) at = at.copy(day = 1).monthsOn(1).copy(day = at.day - daysIn(at.year, at.month))
    return at
}

private fun ListDate.monthsOn(by: Int): ListDate {
    val months = year * MONTHS + month - 1 + by
    val toYear = months.floorDiv(MONTHS)
    val toMonth = months.mod(MONTHS) + 1
    return ListDate(toYear, toMonth, day.coerceAtMost(daysIn(toYear, toMonth)))
}

private fun daysIn(
    year: Int,
    month: Int,
): Int =
    when (month) {
        2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }

private fun ListDate.coerceIn(
    order: Comparator<ListDate>,
    first: ListDate,
    last: ListDate,
): ListDate =
    if (order.compare(this, first) < 0) {
        first
    } else if (order.compare(this, last) > 0) {
        last
    } else {
        this
    }

private const val MONTHS = 12
private const val FIRST_YEAR = 1950
