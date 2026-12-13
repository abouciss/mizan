package app.daybook.domain

import app.daybook.domain.model.Frequency
import app.daybook.domain.model.RecurrenceRule
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/*
 * Recurrence calculations. Every date is computed from the series' start date and
 * the rule, never from the previous occurrence, so a series can't drift.
 */

/** Whether [date] is an occurrence of a series that started on [start]. */
fun RecurrenceRule.occursOn(date: LocalDate, start: LocalDate): Boolean {
    if (date < start || (until != null && date > until)) return false
    return when (frequency) {
        Frequency.Daily -> start.daysUntil(date) % interval == 0
        Frequency.Weekly -> {
            val days = weekdays.ifEmpty { setOf(start.dayOfWeek) }
            date.dayOfWeek in days && start.mondayOfWeek().daysUntil(date.mondayOfWeek()) / 7 % interval == 0
        }
        Frequency.Monthly -> {
            val months = start.monthsUntilCalendar(date)
            months % interval == 0 && date == start.plusMonthsClamped(months)
        }
        Frequency.Yearly -> {
            val years = date.year - start.year
            years % interval == 0 && date == start.plusMonthsClamped(years * 12)
        }
    }
}

/** The first occurrence strictly after [after], or null if the series has ended. */
fun RecurrenceRule.nextAfter(after: LocalDate, start: LocalDate): LocalDate? {
    val from = maxOf(after.plus(1, DateTimeUnit.DAY), start)
    return firstOnOrAfter(from, start)
}

/** The first occurrence on or after [from], or null if the series has ended. */
fun RecurrenceRule.firstOnOrAfter(from: LocalDate, start: LocalDate): LocalDate? {
    val candidate: LocalDate? = when (frequency) {
        Frequency.Daily -> {
            val offset = maxOf(0, start.daysUntil(from))
            val steps = (offset + interval - 1) / interval
            start.plus(steps * interval, DateTimeUnit.DAY)
        }
        // At most interval weeks + one week of days to scan.
        Frequency.Weekly -> generateSequence(maxOf(from, start)) { it.plus(1, DateTimeUnit.DAY) }
            .take(7 * interval + 7)
            .firstOrNull { occursOn(it, start) }
        Frequency.Monthly, Frequency.Yearly -> {
            val stepMonths = if (frequency == Frequency.Monthly) interval else interval * 12
            var steps = maxOf(0, start.monthsUntilCalendar(from) / stepMonths)
            var date = start.plusMonthsClamped(steps * stepMonths)
            while (date < from) {
                steps++
                date = start.plusMonthsClamped(steps * stepMonths)
            }
            date
        }
    }
    return candidate?.takeIf { until == null || it <= until }
}

/** All occurrences within [from]..[to] inclusive. */
fun RecurrenceRule.occurrencesBetween(from: LocalDate, to: LocalDate, start: LocalDate): List<LocalDate> =
    generateSequence(firstOnOrAfter(from, start)) { nextAfter(it, start) }
        .takeWhile { it <= to }
        .toList()

/**
 * Date of the occurrence that follows one scheduled on [occurrence] when it is
 * completed on [today]: the next scheduled date that is also not in the past, so
 * finishing a daily task three days late doesn't leave two overdue copies behind.
 */
fun RecurrenceRule.nextOccurrenceOnCompletion(occurrence: LocalDate, today: LocalDate, start: LocalDate): LocalDate? {
    val next = nextAfter(occurrence, start) ?: return null
    return if (next >= today) next else firstOnOrAfter(today, start)
}

/** Short description for lists and menus: "Every 2 weeks on Mon, Wed". */
fun RecurrenceRule.describe(start: LocalDate): String {
    val unit = when (frequency) {
        Frequency.Daily -> "day"
        Frequency.Weekly -> "week"
        Frequency.Monthly -> "month"
        Frequency.Yearly -> "year"
    }
    val every = if (interval == 1) "Every $unit" else "Every $interval ${unit}s"
    val base = when {
        frequency == Frequency.Weekly && interval == 1 && weekdays == RecurrenceRule.Weekdays -> "Every weekday"
        frequency == Frequency.Weekly -> {
            val days = weekdays.ifEmpty { setOf(start.dayOfWeek) }.sortedBy { it.isoDayNumber }
            "$every on " + days.joinToString(", ") { it.short }
        }
        frequency == Frequency.Monthly -> "$every on the ${ordinal(start.day)}"
        else -> every
    }
    return if (until != null) "$base until ${until.day} ${until.month.short}" else base
}

private fun ordinal(n: Int): String = n.toString() + when {
    n % 100 in 11..13 -> "th"
    n % 10 == 1 -> "st"
    n % 10 == 2 -> "nd"
    n % 10 == 3 -> "rd"
    else -> "th"
}

private fun LocalDate.mondayOfWeek(): LocalDate = minus(dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)

/** Whole calendar months from this date's month to [other]'s month (ignores the day). */
private fun LocalDate.monthsUntilCalendar(other: LocalDate): Int =
    (other.year - year) * 12 + (other.month.ordinal - month.ordinal)

/** Adds months, clamping the day to the month's length: 31 Jan + 1 month = 28/29 Feb. */
internal fun LocalDate.plusMonthsClamped(months: Int): LocalDate {
    val firstOfMonth = LocalDate(year, month, 1).plus(months, DateTimeUnit.MONTH)
    val length = firstOfMonth.daysUntil(firstOfMonth.plus(1, DateTimeUnit.MONTH))
    return LocalDate(firstOfMonth.year, firstOfMonth.month, minOf(day, length))
}
