package app.daybook.feature.courses

import app.daybook.domain.EndOfDay
import app.daybook.domain.describe
import app.daybook.domain.formatDateTime
import app.daybook.domain.formatDue
import app.daybook.domain.formatDueRelative
import app.daybook.domain.GradePoint
import app.daybook.domain.GradeSummary
import app.daybook.domain.gradeEvolution
import app.daybook.domain.summarizeGrades
import app.daybook.domain.model.Grade
import app.daybook.domain.formatWeekday
import app.daybook.domain.formatTimeRange
import app.daybook.domain.model.Assignment
import app.daybook.domain.model.CalendarEvent
import app.daybook.domain.model.Course
import app.daybook.domain.model.EventKind
import app.daybook.domain.model.EventOccurrence
import app.daybook.domain.model.Frequency
import app.daybook.domain.model.StudySession
import app.daybook.domain.model.StudyTotal
import app.daybook.domain.model.Task
import app.daybook.domain.startOfWeek
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** When a course meets, from one of its recurring (or one-off) events: "Mon, Wed, Fri", "09:00–10:15", "Hall B". */
data class Meeting(val days: String, val time: String, val location: String?, val kind: EventKind)

/**
 * An assignment or exam of the course.
 *
 * @param loggedMinutes study logged against it so far
 * @param assignment the record, for assignments, so it can be submitted from here
 */
data class Coursework(
    val key: String,
    val title: String,
    val isExam: Boolean,
    val due: String,
    val overdue: Boolean,
    val done: Boolean,
    val estimateMinutes: Int?,
    val loggedMinutes: Int,
    val assignment: Assignment?,
)

/** Study logged per week, oldest first, ending with the current week. */
data class StudyWeeks(val weeks: List<Pair<LocalDate, Int>>) {
    val thisWeek: Int get() = weeks.lastOrNull()?.second ?: 0
    val total: Int get() = weeks.sumOf { it.second }

    /** Average over the finished weeks that came after the first one with any study. */
    val weeklyAverage: Int
        get() {
            val finished = weeks.dropLast(1).dropWhile { it.second == 0 }
            return if (finished.isEmpty()) 0 else finished.sumOf { it.second } / finished.size
        }
    val isEmpty: Boolean get() = total == 0
}

data class CourseDetail(
    val course: Course,
    val meetings: List<Meeting>,
    /** "Tomorrow 09:00 · Hall B", when a class or other event of the course is coming up. */
    val next: String?,
    /** Open coursework soonest first, then what's done, most recent first. */
    val coursework: List<Coursework>,
    /** Open tasks filed under the course, soonest first. */
    val tasks: List<Task>,
    val study: StudyWeeks,
    /** Grades, oldest first. */
    val grades: List<Grade> = emptyList(),
) {
    val upcoming: List<Coursework> get() = coursework.filterNot { it.done }
    val finished: List<Coursework> get() = coursework.filter { it.done }
    val gradeSummary: GradeSummary get() = summarizeGrades(grades)
    val gradeHistory: List<GradePoint> get() = gradeEvolution(grades)
}

/** How many weeks of study history the course page shows. */
const val StudyWeeksShown = 8

/**
 * Builds a course's page from its records.
 *
 * @param events the course's events (classes, appointments, exams)
 * @param occurrences the course's occurrences from now on, for the next class and upcoming exams
 * @param totals study logged per piece of work, across all courses
 */
fun buildCourseDetail(
    course: Course,
    events: List<CalendarEvent>,
    occurrences: List<EventOccurrence>,
    assignments: List<Assignment>,
    openTasks: List<Task>,
    sessions: List<StudySession>,
    totals: List<StudyTotal>,
    now: LocalDateTime,
    grades: List<Grade> = emptyList(),
): CourseDetail {
    val today = now.date
    val meetings = events
        .filter { it.kind != EventKind.Exam && it.start != null && (it.recurrence != null || it.date >= today) }
        .sortedWith(compareBy({ it.recurrence == null }, { it.start }))
        .map { e ->
            val days = e.recurrence?.let { rule ->
                if (rule.frequency == Frequency.Weekly && rule.interval == 1) {
                    rule.weekdays.ifEmpty { setOf(e.date.dayOfWeek) }.sortedBy { it.isoDayNumber }.joinToString(", ", transform = ::formatWeekday)
                } else rule.describe(e.date)
            } ?: formatDateTime(e.date, null, today)
            Meeting(days, formatTimeRange(e.start!!, e.end), e.location, e.kind)
        }

    val next = occurrences
        .filter { it.kind != EventKind.Exam && it.start != null && it.start!! > now }
        .minByOrNull { it.start!! }
        ?.let { o -> listOfNotNull(formatDue(o.date, o.start!!.time, today), o.location).joinToString(" · ") }

    val byAssignment = totals.filter { it.assignmentId != null }.groupBy { it.assignmentId }.mapValues { (_, t) -> t.sumOf { it.minutes } }
    val byExam = totals.filter { it.examEventId != null }.groupBy { it.examEventId to it.examDate }.mapValues { (_, t) -> t.sumOf { it.minutes } }

    val assignmentRows = assignments.map { a ->
        Coursework(
            key = "assignment:${a.id}",
            title = a.title,
            isExam = false,
            due = (if (a.isSubmitted) formatDue(a.dueDate, a.dueTime, today) else formatDueRelative(a.dueDate, a.dueTime, now)).orEmpty(),
            overdue = !a.isSubmitted && LocalDateTime(a.dueDate, a.dueTime ?: EndOfDay) < now,
            done = a.isSubmitted,
            estimateMinutes = a.estimateMinutes,
            loggedMinutes = byAssignment[a.id] ?: 0,
            assignment = a,
        )
    }
    val examRows = occurrences.filter { it.kind == EventKind.Exam }.map { o ->
        Coursework(
            key = "exam:${o.key}",
            title = o.title,
            isExam = true,
            due = formatDue(o.date, o.start?.time, today).orEmpty(),
            overdue = false,
            done = false,
            estimateMinutes = o.event.prepMinutes,
            loggedMinutes = byExam[o.event.id to o.occurrenceDate] ?: 0,
            assignment = null,
        )
    }
    val dueOf = (assignments.associate { "assignment:${it.id}" to LocalDateTime(it.dueDate, it.dueTime ?: EndOfDay) } +
        occurrences.filter { it.kind == EventKind.Exam }.associate { "exam:${it.key}" to (it.start ?: LocalDateTime(it.date, EndOfDay)) })
    val (open, done) = (assignmentRows + examRows).partition { !it.done }

    return CourseDetail(
        course = course,
        meetings = meetings,
        next = next,
        coursework = open.sortedBy { dueOf[it.key] } + done.sortedByDescending { dueOf[it.key] },
        tasks = openTasks.filter { it.courseId == course.id }.sortedWith(compareBy(nullsLast()) { it.dueDate }),
        study = studyWeeks(sessions, today),
        grades = grades,
    )
}

/** Logged minutes per ISO week for the last [StudyWeeksShown] weeks, this week included. */
fun studyWeeks(sessions: List<StudySession>, today: LocalDate): StudyWeeks {
    val thisWeek = today.startOfWeek()
    val first = thisWeek.minus((StudyWeeksShown - 1) * 7, DateTimeUnit.DAY)
    val byWeek = sessions
        .filter { it.isLogged && it.date >= first && it.date <= today }
        .groupBy { it.date.startOfWeek() }
        .mapValues { (_, s) -> s.sumOf { it.loggedMinutes ?: 0 } }
    return StudyWeeks((0 until StudyWeeksShown).map { i -> first.plus(i * 7, DateTimeUnit.DAY).let { it to (byWeek[it] ?: 0) } })
}
