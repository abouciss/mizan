package app.daybook.domain.model

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate

enum class Frequency { Daily, Weekly, Monthly, Yearly }

/**
 * How a repeating task or event repeats. Always anchored to a start date, so occurrences are
 * computed from the schedule rather than from each other and never drift (a task
 * on the 31st comes back on the 31st, or the last day of shorter months).
 *
 * @param interval every [interval] days / weeks / months / years
 * @param weekdays for weekly rules, the days it falls on; empty means the start's weekday
 * @param until last possible date, inclusive
 */
data class RecurrenceRule(
    val frequency: Frequency,
    val interval: Int = 1,
    val weekdays: Set<DayOfWeek> = emptySet(),
    val until: LocalDate? = null,
) {
    init {
        require(interval in 1..365) { "Interval must be between 1 and 365." }
        require(weekdays.isEmpty() || frequency == Frequency.Weekly) { "Weekdays only apply to weekly rules." }
    }

    companion object {
        val Weekdays: Set<DayOfWeek> = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
    }
}
