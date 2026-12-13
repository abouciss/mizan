package app.daybook.domain.model

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlin.time.Instant

/*
 * Core domain models. Plain immutable values, free of storage and UI concerns.
 *
 * Time conventions, used everywhere:
 * - Deadlines (due dates and times) are civil values: LocalDate / LocalTime with no
 *   time zone, so "due Fri 17:00" means 17:00 wherever the user is.
 * - Timed calendar events carry the zone they happen in; see [CalendarEvent].
 * - Record bookkeeping (created, completed, submitted) is an Instant.
 */

/** How much a task matters, beyond its date. Ordered: compare with [level]. */
enum class Priority(val level: Int, val label: String) {
    None(0, "No priority"),
    Low(1, "Low"),
    Medium(2, "Medium"),
    High(3, "High"),
    ;

    companion object {
        fun ofLevel(level: Int): Priority = entries.firstOrNull { it.level == level } ?: None
    }
}

/**
 * A personal to-do. A recurring task is one *occurrence* of a [TaskRecurrence]
 * series: each occurrence is an ordinary task, and the next one is created only
 * when this one is completed or skipped, so a series never piles up copies.
 */
data class Task(
    val id: String,
    val title: String,
    val dueDate: LocalDate?,
    val completedAt: Instant?,
    val createdAt: Instant,
    val priority: Priority = Priority.None,
    val description: String? = null,
    /** Null means due by the end of [dueDate]. Only meaningful with a date. */
    val dueTime: LocalTime? = null,
    val courseId: String? = null,
    val estimateMinutes: Int? = null,
    val updatedAt: Instant = createdAt,
    val recurrence: TaskRecurrence? = null,
    /** In display order. */
    val subtasks: List<Subtask> = emptyList(),
    /** Lower-case words without "#", sorted and distinct (see [normalizeTags]). */
    val tags: List<String> = emptyList(),
) {
    val isCompleted: Boolean get() = completedAt != null
    val subtasksDone: Int get() = subtasks.count { it.done }
}

/**
 * A mark received in a course: [score] out of [outOf], counting for [weight] percent of
 * the final grade. [classAverage], when known, is on the same scale as [score].
 */
data class Grade(
    val id: String,
    val courseId: String,
    val title: String,
    val score: Double,
    val outOf: Double,
    val weight: Double,
    val classAverage: Double?,
    val date: LocalDate,
    val createdAt: Instant,
) {
    /** The score as a percentage. */
    val percent: Double get() = score / outOf * 100
    val classPercent: Double? get() = classAverage?.let { it / outOf * 100 }
}

/** A checklist item inside a task. Not a task itself: no date, priority or course. */
data class Subtask(
    val id: String,
    val taskId: String,
    val title: String,
    val done: Boolean,
    val position: Int,
)

/**
 * Links an occurrence to the series it belongs to.
 *
 * @param start the series' first occurrence; the rule is anchored here
 * @param occurrenceDate the date this occurrence was scheduled for. It stays fixed
 *   when the task's due date is moved, so rescheduling one occurrence never shifts
 *   the series.
 */
data class TaskRecurrence(
    val seriesId: String,
    val rule: RecurrenceRule,
    val start: LocalDate,
    val occurrenceDate: LocalDate,
)

data class Course(
    val id: String,
    val name: String,
    /** Short catalogue code, e.g. "MATH-F112". */
    val code: String?,
    val instructor: String?,
    /** Archived courses (past terms) are kept for history but hidden from daily views. */
    val archived: Boolean,
    val createdAt: Instant,
) {
    /** What rows show, where space is short: the code if there is one, otherwise the name. */
    val shortName: String get() = code?.takeIf { it.isNotBlank() } ?: name
}

/**
 * Graded or submitted coursework. Separate from [Task] because it always belongs to a
 * course, always has a deadline (often with a time), and is "submitted", not "done".
 */
data class Assignment(
    val id: String,
    val courseId: String,
    val title: String,
    val dueDate: LocalDate,
    /** Null means due by the end of [dueDate]. */
    val dueTime: LocalTime?,
    val notes: String?,
    val submittedAt: Instant?,
    val createdAt: Instant,
    /** Expected work, for the study planner; null means not estimated yet. */
    val estimateMinutes: Int? = null,
    val priority: Priority = Priority.None,
) {
    val isSubmitted: Boolean get() = submittedAt != null
}

/** What an event is. Shown by shape and wording, not by colour. */
enum class EventKind(val label: String) {
    /** A lecture, seminar or lab: usually weekly, usually tied to a course. */
    Class("Class"),
    /** Anything else with a time: a meeting, a dentist, office hours. */
    Appointment("Appointment"),
    Exam("Exam"),
}

/**
 * A date with optional start and end times, in an event's own time zone.
 * No start means all day. A timed slot stays within its date: end is after start.
 */
data class EventSlot(val date: LocalDate, val start: LocalTime? = null, val end: LocalTime? = null) {
    val isAllDay: Boolean get() = start == null
}

/**
 * Something that happens at a time: a class, an appointment or an exam. Calendar
 * events are separate from tasks and assignments, which are things to *do* by a
 * deadline; the calendar shows both side by side.
 *
 * Time zones: an all-day event is just a date. A timed event's [start] and [end] are
 * wall-clock times in [timeZone], the zone it happens in, so a 09:00 lecture stays at
 * 09:00 there across daylight-saving changes and appears at the right local time when
 * the device is elsewhere. A timed event with no zone floats: it is at that clock
 * time wherever the device is (events from before zones were recorded).
 *
 * A repeating event is one row: [recurrence] is anchored to [date], which is always the
 * first occurrence. Individual occurrences are computed, never stored; one that is
 * changed or cancelled on its own is recorded as an [EventException].
 */
data class CalendarEvent(
    val id: String,
    val title: String,
    val kind: EventKind,
    /** First (or only) date, in [timeZone]. */
    val date: LocalDate,
    val start: LocalTime? = null,
    val end: LocalTime? = null,
    val timeZone: TimeZone? = null,
    val courseId: String? = null,
    val location: String? = null,
    val notes: String? = null,
    val recurrence: RecurrenceRule? = null,
    val createdAt: Instant,
    val updatedAt: Instant = createdAt,
    /** Exams only: study time to plan before each occurrence; null means not estimated. */
    val prepMinutes: Int? = null,
    /** Exams only: how the planner ranks preparing for it. */
    val prepPriority: Priority = Priority.High,
) {
    val isAllDay: Boolean get() = start == null
    val slot: EventSlot get() = EventSlot(date, start, end)
}

/**
 * How one occurrence of a repeating event differs from its series. A null field
 * follows the series, so a later change to every occurrence still reaches this one
 * unless that same field was changed here.
 *
 * @param slot the occurrence was moved: its new date and times, in the series' zone
 * @param location an empty string means removed for this occurrence only (same for [notes])
 */
data class EventOverride(
    val title: String? = null,
    val slot: EventSlot? = null,
    val location: String? = null,
    val notes: String? = null,
) {
    val isEmpty: Boolean get() = title == null && slot == null && location == null && notes == null
}

/**
 * One occurrence of a repeating event that was changed or cancelled on its own,
 * identified by the date the series scheduled it for.
 *
 * @param override null means the occurrence was cancelled
 */
data class EventException(val eventId: String, val occurrenceDate: LocalDate, val override: EventOverride?) {
    val isCancelled: Boolean get() = override == null
}

/**
 * One concrete occurrence of an event, ready to show: exceptions applied, and its
 * time converted to the viewer's zone.
 *
 * @param occurrenceDate identifies the occurrence within its series (its scheduled
 *   date, which stays the same if the occurrence is moved)
 * @param slot date and times in the event's own zone, as the event was entered
 * @param start start in the viewer's zone; null for all-day
 * @param end end in the viewer's zone. An event entered without an end lasts
 *   [app.daybook.domain.DefaultEventMinutes] here, for layout and conflicts
 */
data class EventOccurrence(
    val event: CalendarEvent,
    val occurrenceDate: LocalDate,
    val title: String,
    val location: String?,
    val notes: String?,
    val slot: EventSlot,
    val start: LocalDateTime?,
    val end: LocalDateTime?,
    val startsAt: Instant?,
    val endsAt: Instant?,
    /** Changed on its own, apart from its series. */
    val isModified: Boolean = false,
) {
    /** Stable identity across reloads: the series and the scheduled date. */
    val key: String get() = "${event.id}:$occurrenceDate"
    val isAllDay: Boolean get() = start == null
    val isRepeating: Boolean get() = event.recurrence != null
    val kind: EventKind get() = event.kind

    /** The viewer's date this occurrence starts on. */
    val date: LocalDate get() = start?.date ?: slot.date
}

/**
 * A block of study: planned ahead, then logged with the time actually spent.
 * Optionally tied to a course and to what it was for: an assignment, a task, or one
 * occurrence of an exam. Logged time on those counts against their estimates.
 *
 * The task and exam links are plain ids, not foreign keys, so they survive the record
 * being deleted and restored by undo; a link to something gone for good is ignored.
 */
data class StudySession(
    val id: String,
    val courseId: String?,
    val assignmentId: String?,
    val date: LocalDate,
    val start: LocalTime?,
    val plannedMinutes: Int,
    /** Null until the session is logged. */
    val loggedMinutes: Int?,
    val notes: String?,
    val createdAt: Instant,
    val taskId: String? = null,
    val examEventId: String? = null,
    /** With [examEventId]: which occurrence, by its scheduled date. */
    val examDate: LocalDate? = null,
) {
    val isLogged: Boolean get() = loggedMinutes != null
}

/** Logged study time on one target, summed: what [StudySession]s add up to. */
data class StudyTotal(
    val assignmentId: String?,
    val taskId: String?,
    val examEventId: String?,
    val examDate: LocalDate?,
    val minutes: Int,
)
