package app.daybook.domain.planning

import app.daybook.domain.model.Assignment
import app.daybook.domain.model.EventKind
import app.daybook.domain.model.EventOccurrence
import app.daybook.domain.model.StudySession
import app.daybook.domain.model.StudyTotal
import app.daybook.domain.model.Task
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus

/*
 * Turns Daybook's records into planner input. Tasks, assignments and events stay their
 * own domain types; the planner only ever sees [WorkItem]s and [BusyTime]s.
 *
 * What gets planned:
 * - Assignments not yet submitted, estimated or not (an unestimated one is reported).
 * - Exams still ahead, with their prep estimate; one item per occurrence.
 * - Tasks only when they have both a due date and an estimate: most tasks are small
 *   to-dos, and giving one an estimate is how it asks for study time.
 *
 * What counts as busy: every timed event (all-day events don't block study hours), and
 * study sessions fixed at a time.
 */

/** Which record a work item stands for. */
sealed interface WorkSource {
    data class OfTask(val taskId: String) : WorkSource
    data class OfAssignment(val assignmentId: String) : WorkSource
    data class OfExam(val eventId: String, val occurrenceDate: LocalDate) : WorkSource
}

fun WorkSource.itemId(): String = when (this) {
    is WorkSource.OfTask -> "task:$taskId"
    is WorkSource.OfAssignment -> "assignment:$assignmentId"
    is WorkSource.OfExam -> "exam:$eventId:$occurrenceDate"
}

fun workSource(itemId: String): WorkSource? {
    val parts = itemId.split(":")
    return when (parts.firstOrNull()) {
        "task" -> parts.getOrNull(1)?.let { WorkSource.OfTask(it) }
        "assignment" -> parts.getOrNull(1)?.let { WorkSource.OfAssignment(it) }
        "exam" -> if (parts.size == 3) runCatching { WorkSource.OfExam(parts[1], LocalDate.parse(parts[2])) }.getOrNull() else null
        else -> null
    }
}

/** When work due on [date] (by [time], or by the end of the day) must be finished. */
fun deadlineOf(date: LocalDate, time: LocalTime?): LocalDateTime =
    if (time != null) LocalDateTime(date, time) else LocalDateTime(date.plus(1, DateTimeUnit.DAY), LocalTime(0, 0))

fun buildPlanningInput(
    now: LocalDateTime,
    tasks: List<Task>,
    assignments: List<Assignment>,
    occurrences: List<EventOccurrence>,
    sessions: List<StudySession>,
    totals: List<StudyTotal>,
    preferences: StudyPreferences,
    maxHorizonDays: Int = 120,
): PlanningInput {
    val byTask = totals.filter { it.taskId != null }.groupBy { it.taskId }.mapValues { (_, t) -> t.sumOf { it.minutes } }
    val byAssignment = totals.filter { it.assignmentId != null }.groupBy { it.assignmentId }.mapValues { (_, t) -> t.sumOf { it.minutes } }
    val byExam = totals.filter { it.examEventId != null }.groupBy { it.examEventId to it.examDate }.mapValues { (_, t) -> t.sumOf { it.minutes } }

    val items = buildList {
        for (t in tasks) {
            val due = t.dueDate ?: continue
            if (t.isCompleted || t.estimateMinutes == null) continue
            add(WorkItem(WorkSource.OfTask(t.id).itemId(), t.title, WorkKind.Task, deadlineOf(due, t.dueTime), t.estimateMinutes, t.priority, byTask[t.id] ?: 0, t.courseId))
        }
        for (a in assignments) {
            if (a.isSubmitted) continue
            add(WorkItem(WorkSource.OfAssignment(a.id).itemId(), a.title, WorkKind.Assignment, deadlineOf(a.dueDate, a.dueTime), a.estimateMinutes, a.priority, byAssignment[a.id] ?: 0, a.courseId))
        }
        for (o in occurrences) {
            if (o.kind != EventKind.Exam) continue
            // An all-day exam needs the work done before its day starts.
            val starts = o.start ?: LocalDateTime(o.slot.date, LocalTime(0, 0))
            if (starts <= now) continue
            val e = o.event
            add(WorkItem(WorkSource.OfExam(e.id, o.occurrenceDate).itemId(), o.title, WorkKind.Exam, starts, e.prepMinutes, e.prepPriority, byExam[e.id to o.occurrenceDate] ?: 0, e.courseId))
        }
    }

    val busy = buildList {
        for (o in occurrences) {
            val start = o.start ?: continue
            add(BusyTime(start, o.end ?: start, o.title))
        }
        for (s in sessions) {
            val start = s.start ?: continue
            val begins = LocalDateTime(s.date, start)
            val minutes = s.loggedMinutes ?: s.plannedMinutes
            add(BusyTime(begins, (begins.toMinute() + minutes).toLocalDateTime(), "Study"))
        }
    }

    val studied = sessions.filter { it.isLogged }.groupBy { it.date }.mapValues { (_, s) -> s.sumOf { it.loggedMinutes ?: 0 } }
    return PlanningInput(now, items, busy, preferences, studied, maxHorizonDays)
}
