package app.daybook.feature.today

import app.daybook.domain.DayPlan
import app.daybook.domain.Deadline
import app.daybook.domain.formatDuration
import app.daybook.domain.isoWeekNumber
import app.daybook.domain.minutesOfDay
import app.daybook.domain.model.EventKind
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime

enum class AgendaKind { Class, Appointment, Exam, Study, Deadline }

/**
 * Something on today's timeline, in minutes of the day. A deadline is an instant:
 * [endMinute] equals [startMinute].
 *
 * @param detail where it is, or which part of the work a study session is ("2/4")
 */
data class AgendaItem(
    val key: String,
    val kind: AgendaKind,
    val title: String,
    val courseId: String?,
    val startMinute: Int,
    val endMinute: Int,
    val detail: String?,
    val past: Boolean,
    val current: Boolean,
)

/** A planned study session for today, as the plan has it. */
data class StudyBlock(
    val key: String,
    val title: String,
    val courseId: String?,
    val start: LocalTime,
    val end: LocalTime,
    val part: Int,
    val parts: Int,
)

/**
 * Today at a glance: the day's timed items for the timeline, what has no time, and the
 * facts the header sums up.
 */
data class DayAgenda(
    /** Classes, appointments, exams, planned study and timed deadlines, by start. */
    val items: List<AgendaItem>,
    /** Titles of today's all-day events. */
    val allDay: List<String>,
    val weekNumber: Int,
    val classes: Int,
    val studyMinutes: Int,
) {
    /** "Week 51 · 3 classes · 2h 30m of study planned"; parts with nothing to say are left out. */
    val summary: String
        get() = listOfNotNull(
            "Week $weekNumber",
            classes.takeIf { it > 0 }?.let { if (it == 1) "1 class" else "$it classes" },
            studyMinutes.takeIf { it > 0 }?.let { "${formatDuration(it)} of study planned" },
        ).joinToString(" · ")
}

fun buildDayAgenda(plan: DayPlan, study: List<StudyBlock>, now: LocalDateTime): DayAgenda {
    val nowMinute = if (now.date == plan.date) now.time.minutesOfDay() else -1
    fun item(key: String, kind: AgendaKind, title: String, courseId: String?, start: Int, end: Int, detail: String?) =
        AgendaItem(
            key, kind, title, courseId, start, end, detail,
            past = if (end > start) end <= nowMinute else start < nowMinute,
            current = start <= nowMinute && nowMinute < end,
        )

    val events = plan.schedule.filter { it.start != null }.map { o ->
        val start = o.start!!.time.minutesOfDay()
        // An event running past midnight ends, for today's purposes, at midnight.
        val end = o.end?.takeIf { it.date == plan.date }?.time?.minutesOfDay() ?: (24 * 60)
        val kind = when (o.kind) {
            EventKind.Class -> AgendaKind.Class
            EventKind.Appointment -> AgendaKind.Appointment
            EventKind.Exam -> AgendaKind.Exam
        }
        item("event:${o.key}", kind, o.title, o.event.courseId, start, maxOf(end, start + 1), o.location)
    }
    val sessions = study.map { s ->
        item("study:${s.key}", AgendaKind.Study, s.title, s.courseId, s.start.minutesOfDay(), s.end.minutesOfDay(), s.parts.takeIf { it > 1 }?.let { "${s.part}/$it" })
    }
    val deadlines = (plan.overdue + plan.dueToday)
        .filter { it.dueDate == plan.date && it.dueTime != null }
        .map { d ->
            val minute = d.dueTime!!.minutesOfDay()
            val courseId = when (d) {
                is Deadline.OfTask -> d.task.courseId
                is Deadline.OfAssignment -> d.assignment.courseId
            }
            item("due:${d.id}", AgendaKind.Deadline, d.title, courseId, minute, minute, null)
                .let { if (d.isDone) it.copy(past = true) else it }
        }

    return DayAgenda(
        items = (events + sessions + deadlines).sortedWith(compareBy<AgendaItem> { it.startMinute }.thenBy { it.kind.ordinal }),
        allDay = plan.schedule.filter { it.start == null }.map { it.title },
        weekNumber = isoWeekNumber(plan.date),
        classes = plan.schedule.count { it.kind == EventKind.Class },
        studyMinutes = study.sumOf { it.end.minutesOfDay() - it.start.minutesOfDay() },
    )
}
