package app.daybook.domain

import app.daybook.domain.model.Assignment
import app.daybook.domain.model.EventOccurrence
import app.daybook.domain.model.Priority
import app.daybook.domain.model.Task
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus

/** Something with a deadline: a task with a due date, or an assignment. */
sealed interface Deadline {
    val id: String
    val title: String
    val dueDate: LocalDate
    val dueTime: LocalTime?
    val priority: Priority
    val isDone: Boolean

    data class OfTask(val task: Task) : Deadline {
        override val id get() = task.id
        override val title get() = task.title
        override val dueDate get() = requireNotNull(task.dueDate)
        override val dueTime get() = task.dueTime
        override val priority get() = task.priority
        override val isDone get() = task.isCompleted
    }

    data class OfAssignment(val assignment: Assignment, val courseName: String?) : Deadline {
        override val id get() = assignment.id
        override val title get() = assignment.title
        override val dueDate get() = assignment.dueDate
        override val dueTime get() = assignment.dueTime
        override val priority get() = Priority.None
        override val isDone get() = assignment.isSubmitted
    }
}

/**
 * Today's work. [total] is everything due by today that was still open when the
 * day began; [done] is how much of it has been finished since. Work finished early
 * (due later) or undated doesn't count: it wasn't on today's plate.
 */
data class DayProgress(val done: Int, val total: Int)

/** Everything the Today screen shows, already selected and ordered. */
data class DayPlan(
    val date: LocalDate,
    /** Open and past their deadline (a timed one from its time onwards). Oldest first. */
    val overdue: List<Deadline>,
    /** Events starting today, chronologically (all-day first). */
    val schedule: List<EventOccurrence>,
    /** Due later today and still open, then everything due by today that was finished today. */
    val dueToday: List<Deadline>,
    /** Open, due in the next [DayPlanHorizonDays] days. */
    val upcoming: List<Deadline>,
    /** Open deadlines further out than [upcoming] reaches. */
    val laterCount: Int,
    /** Events in the next [DayPlanHorizonDays] days. */
    val upcomingEvents: List<EventOccurrence>,
    val progress: DayProgress,
) {
    val isEmpty: Boolean
        get() = overdue.isEmpty() && schedule.isEmpty() && dueToday.isEmpty() && upcoming.isEmpty() && upcomingEvents.isEmpty()
}

const val DayPlanHorizonDays = 7

/** Soonest first; within a time slot, higher priority first. Untimed means end of day. */
private val byDeadline = compareBy<Deadline> { it.dueDate }
    .thenBy { it.dueTime ?: EndOfDay }
    .thenByDescending { it.priority.level }

/**
 * Builds the day's plan at [now].
 *
 * @param openTasks every open task (undated ones are ignored here)
 * @param completedToday tasks completed since the start of [today]
 * @param openAssignments unsubmitted assignments of active courses
 * @param submittedToday assignments submitted since the start of [today]
 * @param occurrences event occurrences from [today] through the horizon
 */
fun planDay(
    now: LocalDateTime,
    openTasks: List<Task>,
    completedToday: List<Task>,
    openAssignments: List<Assignment>,
    submittedToday: List<Assignment>,
    courseNames: Map<String, String>,
    occurrences: List<EventOccurrence>,
): DayPlan {
    val today = now.date
    val horizon = today.plus(DayPlanHorizonDays, DateTimeUnit.DAY)
    fun Assignment.deadline() = Deadline.OfAssignment(this, courseNames[courseId])

    val open: List<Deadline> =
        openTasks.filter { it.dueDate != null }.map { Deadline.OfTask(it) } + openAssignments.map { it.deadline() }
    val finishedToday: List<Deadline> =
        (completedToday.filter { it.dueDate != null }.map { Deadline.OfTask(it) } + submittedToday.map { it.deadline() })
            .filter { it.dueDate <= today }

    val (overdue, notOverdue) = open.sortedWith(byDeadline).partition { isOverdue(it.dueDate, it.dueTime, now) }
    val dueToday = notOverdue.filter { it.dueDate == today } + finishedToday.sortedWith(byDeadline)
    val future = notOverdue.filter { it.dueDate > today }
    val upcoming = future.filter { it.dueDate <= horizon }.sortedWith(byDeadline)

    return DayPlan(
        date = today,
        overdue = overdue,
        schedule = occurrences.filter { it.date == today },
        dueToday = dueToday,
        upcoming = upcoming,
        laterCount = future.size - upcoming.size,
        upcomingEvents = occurrences.filter { it.date > today && it.date <= horizon },
        progress = DayProgress(done = finishedToday.size, total = overdue.size + dueToday.size),
    )
}

/** Where an event sits relative to the current time, for dimming past ones and marking the current one. */
enum class EventTiming { Past, Now, Later }

fun EventOccurrence.timingAt(now: LocalDateTime): EventTiming {
    val start = start
    val end = end
    return when {
        start == null || end == null -> when {
            slot.date < now.date -> EventTiming.Past
            slot.date > now.date -> EventTiming.Later
            else -> EventTiming.Now // all-day, today
        }
        now < start -> EventTiming.Later
        now < end -> EventTiming.Now
        else -> EventTiming.Past
    }
}
