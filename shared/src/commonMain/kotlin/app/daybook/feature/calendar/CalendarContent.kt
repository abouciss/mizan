package app.daybook.feature.calendar

import app.daybook.domain.CalendarView
import app.daybook.domain.EndOfDay
import app.daybook.domain.Deadline
import app.daybook.domain.PlacedEvent
import app.daybook.domain.datesBetween
import app.daybook.domain.findConflicts
import app.daybook.domain.formatTime
import app.daybook.domain.formatTimeRange
import app.daybook.domain.isOverdue
import app.daybook.domain.layoutDay
import app.daybook.domain.model.Assignment
import app.daybook.domain.model.EventOccurrence
import app.daybook.domain.model.Task
import app.daybook.domain.viewerDays
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone

/*
 * What the calendar shows, day by day, already arranged: events laid out in the time
 * grid, and the tasks and assignments due that day alongside them. Events and
 * deadlines stay separate types; they only meet here, in a day.
 */

/** Selection keys are prefixed by type, so an event, a task and an assignment never collide. */
internal fun eventKey(o: EventOccurrence) = "event:${o.key}"
internal fun eventKey(eventId: String, occurrenceDate: LocalDate) = "event:$eventId:$occurrenceDate"
internal fun taskKey(id: String) = "task:$id"
internal fun assignmentKey(id: String) = "assignment:$id"

/** A task or assignment due on a day, as the calendar lists it. */
data class DeadlineItem(
    val deadline: Deadline,
    /** "17:00", or null when due by the end of the day. */
    val time: String?,
    val overdue: Boolean,
    val courseName: String?,
) {
    val key: String
        get() = when (deadline) {
            is Deadline.OfTask -> taskKey(deadline.id)
            is Deadline.OfAssignment -> assignmentKey(deadline.id)
        }
}

data class CalendarDay(
    val date: LocalDate,
    val isToday: Boolean,
    /** False for the leading and trailing days of other months in a month grid. */
    val inPeriod: Boolean,
    val allDay: List<EventOccurrence>,
    /** Timed events that start or continue on this day, by start. */
    val timed: List<EventOccurrence>,
    /** [timed] laid out in columns, for the time grid. */
    val placed: List<PlacedEvent>,
    val deadlines: List<DeadlineItem>,
)

/** Everything one view shows; [from]..[to] is the range it was read for. */
data class CalendarContent(
    val from: LocalDate,
    val to: LocalDate,
    val days: List<CalendarDay>,
    val occurrences: List<EventOccurrence>,
    val tasks: List<Task>,
    val assignments: List<Assignment>,
    /** Occurrence key → what it overlaps. */
    val conflicts: Map<String, List<EventOccurrence>>,
)

fun buildCalendarContent(
    view: CalendarView,
    anchor: LocalDate,
    from: LocalDate,
    to: LocalDate,
    occurrences: List<EventOccurrence>,
    tasks: List<Task>,
    assignments: List<Assignment>,
    courseNames: Map<String, String>,
    now: LocalDateTime,
): CalendarContent {
    val byDay = occurrences
        .flatMap { o -> o.viewerDays().map { day -> day to o } }
        .groupBy({ it.first }, { it.second })

    val deadlines = (tasks.filter { it.dueDate != null }.map { Deadline.OfTask(it) } +
        assignments.map { Deadline.OfAssignment(it, courseNames[it.courseId]) })
        .sortedWith(compareBy<Deadline> { it.isDone }.thenBy { it.dueTime ?: EndOfDay }.thenByDescending { it.priority.level }.thenBy { it.title.lowercase() })
        .map { d ->
            DeadlineItem(
                deadline = d,
                time = d.dueTime?.let(::formatTime),
                overdue = !d.isDone && isOverdue(d.dueDate, d.dueTime, now),
                courseName = when (d) {
                    is Deadline.OfTask -> d.task.courseId?.let(courseNames::get)
                    is Deadline.OfAssignment -> d.courseName
                },
            )
        }
        .groupBy { it.deadline.dueDate }

    val days = datesBetween(from, to).map { date ->
        val events = byDay[date].orEmpty()
        val timed = events.filter { !it.isAllDay }
        CalendarDay(
            date = date,
            isToday = date == now.date,
            inPeriod = view != CalendarView.Month || (date.month == anchor.month && date.year == anchor.year),
            allDay = events.filter { it.isAllDay },
            timed = timed,
            placed = if (view == CalendarView.Month) emptyList() else layoutDay(date, timed),
            deadlines = deadlines[date].orEmpty(),
        )
    }
    return CalendarContent(from, to, days, occurrences, tasks, assignments, findConflicts(occurrences))
}

/** "09:00–10:30", "09:00" when entered without an end, or "All day"; in the viewer's time. */
fun formatOccurrenceTime(o: EventOccurrence): String {
    val start = o.start ?: return "All day"
    val end = o.end
    return if (o.slot.end == null || end == null) formatTime(start.time) else formatTimeRange(start.time, end.time)
}

/** A timed event pinned to a zone other than the viewer's, so its local time differs. */
fun isInOtherZone(o: EventOccurrence, viewZone: TimeZone): Boolean =
    o.slot.start != null && o.event.timeZone.let { it != null && it.id != viewZone.id }
