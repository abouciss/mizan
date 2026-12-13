package app.daybook.prototypes.observatory

import app.daybook.prototypes.Event
import app.daybook.prototypes.EventKind
import app.daybook.prototypes.SampleData
import app.daybook.prototypes.hhmm
import app.daybook.prototypes.minusDays
import app.daybook.prototypes.shortName
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime

/* Time arithmetic and the direction's coordinate-style phrasing. */

/** En dash stands in for a minus sign: the bundled subsets carry no U+2212. */
const val MINUS = "–"

fun absMinutes(date: LocalDate, time: LocalTime): Long = date.toEpochDays() * 1440L + time.hour * 60 + time.minute
fun LocalDateTime.absMinutes(): Long = absMinutes(date, time)
val LocalTime.mod: Int get() = hour * 60 + minute

private fun two(n: Long) = n.toString().padStart(2, '0')

/** "T–06:20" inside a day, "T–3d 07h" beyond; "T+…" once passed. */
fun countdown(now: LocalDateTime, target: LocalDateTime): String {
    val diff = target.absMinutes() - now.absMinutes()
    val sign = if (diff >= 0) MINUS else "+"
    val m = kotlin.math.abs(diff)
    return if (m < 1440) "T$sign${two(m / 60)}:${two(m % 60)}" else "T$sign${m / 1440}d ${two((m % 1440) / 60)}h"
}

/** Whole days between two dates. */
fun daysBetween(a: LocalDate, b: LocalDate): Long = b.toEpochDays() - a.toEpochDays()

fun LocalDate.dm(): String = "$day ${month.shortName}"
fun LocalDate.wdm(): String = "${dayOfWeek.shortName} $day ${month.shortName}"

fun span(start: LocalTime?, end: LocalTime?): String = when {
    start == null -> "all day"
    end == null -> start.hhmm()
    else -> "${start.hhmm()}–${end.hhmm()}"
}

/** First day of term week 1, derived from the term week of the sample's Monday. */
fun termStart(data: SampleData): LocalDate = data.weekStart.minusDays((data.termWeek - 1) * 7)

/** Short label for an event on a chart: the course code, qualified by its kind. */
fun shortLabel(data: SampleData, e: Event): String {
    val code = data.course(e.courseId)?.code
    return when {
        code == null -> e.title
        e.kind == EventKind.Lab -> "$code lab"
        e.kind == EventKind.Section -> "$code sec"
        e.kind == EventKind.OfficeHours -> "Office hours"
        e.kind == EventKind.Exam -> "$code exam"
        else -> code
    }
}

fun kindName(k: EventKind): String = when (k) {
    EventKind.Class -> "Class"
    EventKind.Lab -> "Lab"
    EventKind.Section -> "Section"
    EventKind.OfficeHours -> "Office hours"
    EventKind.Appointment -> "Appointment"
    EventKind.Exam -> "Exam"
}
