package app.daybook.prototypes.swiss

import app.daybook.prototypes.Assignment
import app.daybook.prototypes.EventKind
import app.daybook.prototypes.SampleData
import app.daybook.prototypes.Task
import app.daybook.prototypes.minuteOfDay
import app.daybook.prototypes.shortName
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime

/* Derivations from SampleData for the Swiss screens. Nothing here invents facts. */

/** One line of the day's departures board. */
data class Departure(
    val start: LocalTime,
    val end: LocalTime?,
    val kind: RowKind,
    val title: String,
    val detail: String,
    val where: String?,
    val courseId: String?,
    val order: Int,
)

fun SampleData.departures(date: LocalDate = today): List<Departure> {
    val ev = eventsOn(date).filter { it.start != null }.map { e ->
        val kindName = when (e.kind) {
            EventKind.Class -> "Class"; EventKind.Lab -> "Lab"; EventKind.Section -> "Discussion section"
            EventKind.OfficeHours -> "Office hours"; EventKind.Appointment -> "Appointment"; EventKind.Exam -> "Exam"
        }
        val title = when (e.kind) { EventKind.Class -> course(e.courseId)?.name ?: e.title; else -> e.title }
        Departure(e.start!!, e.end, e.kind.rowKind(e.courseId), title, kindName, e.location, e.courseId, 0)
    }
    val st = planOn(date).map { s ->
        Departure(s.start, s.end, RowKind.Study, s.title, "Planned study · part ${s.part} of ${s.parts}", null, s.courseId, 1)
    }
    val dl = assignments.filter { it.due.date == date && !it.submitted && !it.isExam }.map { a ->
        Departure(a.due.time, null, RowKind.Deadline, a.title, "Assignment due", null, a.courseId, 2)
    }
    val tk = tasks.filter { it.due == date && it.dueTime != null && !it.done }.map { t ->
        Departure(t.dueTime!!, null, RowKind.Task, t.title, "Task due", null, t.courseId, 3)
    }
    return (ev + st + dl + tk).sortedWith(compareBy({ it.start }, { it.order }))
}

fun minutesBetween(a: LocalDateTime, b: LocalDateTime): Long =
    (b.date.toEpochDays() - a.date.toEpochDays()) * 1440L + (b.time.minuteOfDay - a.time.minuteOfDay)

/** "20 min", "2 h 50", "3 days". */
fun untilText(min: Long): String = when {
    min < 60 -> "$min min"
    min < 24 * 60 -> "${min / 60} h" + if (min % 60 != 0L) " ${(min % 60).toString().padStart(2, '0')}" else ""
    else -> { val d = min / 1440; "$d day" + if (d == 1L) "" else "s" }
}

/** Calendar days from today. */
fun SampleData.daysUntil(d: LocalDate): Long = d.toEpochDays() - today.toEpochDays()

fun LocalDate.short(): String = "${dayOfWeek.shortName} $day ${month.shortName}"

fun SampleData.code(courseId: String?): String = course(courseId)?.code ?: "Personal"

/** Assignments and exams still ahead, soonest first. */
fun SampleData.deadlinesAhead(): List<Assignment> =
    assignments.filter { !it.submitted && it.due > now }.sortedBy { it.due }

fun SampleData.weekLogged(): Int = studyLog.filter { it.weekStart == weekStart }.sumOf { it.minutes }

fun SampleData.plannedMinutes(date: LocalDate): Int = planOn(date).sumOf { it.end.minuteOfDay - it.start.minuteOfDay }

fun SampleData.tasksOfDay(): List<Task> = tasks.filter { it.due == today }

/** "2 h 50" style duration for figures; "45 min" under an hour. */
fun dur(min: Int): String = when {
    min < 60 -> "$min min"
    min % 60 == 0 -> "${min / 60} h"
    else -> "${min / 60} h ${(min % 60).toString().padStart(2, '0')}"
}

/** Compact duration used in tables: 1:30, 0:45. */
fun hm(min: Int): String = "${min / 60}:${(min % 60).toString().padStart(2, '0')}"
