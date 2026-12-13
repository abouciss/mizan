package app.daybook.domain

import app.daybook.domain.model.Priority
import app.daybook.domain.model.Task
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime

/*
 * Deadlines, filtering, sorting and grouping of tasks. Pure functions over lists,
 * so every rule here is unit-tested and screens only render the result.
 */

// region Deadlines

/**
 * Whether a deadline has passed at [now]: after its time, or after the whole day
 * when it has no time. A task due at 09:00 is overdue from 09:01.
 */
fun isOverdue(date: LocalDate, time: LocalTime?, now: LocalDateTime): Boolean =
    if (time == null) date < now.date else LocalDateTime(date, time) < now

fun Task.isOverdueAt(now: LocalDateTime): Boolean =
    !isCompleted && dueDate != null && isOverdue(dueDate, dueTime, now)

enum class TaskGroup(val title: String) {
    Overdue("Overdue"),
    Today("Today"),
    Upcoming("Upcoming"),
    NoDate("No date"),
}

fun Task.groupAt(now: LocalDateTime): TaskGroup = when {
    dueDate == null -> TaskGroup.NoDate
    isOverdue(dueDate, dueTime, now) -> TaskGroup.Overdue
    dueDate == now.date -> TaskGroup.Today
    else -> TaskGroup.Upcoming
}

/** Soonest deadline first (undated last), then higher priority, then oldest. */
val ByDeadline: Comparator<Task> = compareBy<Task, LocalDate?>(nullsLast()) { it.dueDate }
    .thenBy { it.dueTime ?: EndOfDay }
    .thenByDescending { it.priority.level }
    .thenBy { it.createdAt }
    .thenBy { it.id }

/** Splits open tasks into deadline groups in display order, dropping empty groups. */
fun groupOpenTasks(tasks: List<Task>, now: LocalDateTime): List<Pair<TaskGroup, List<Task>>> {
    val byGroup = tasks.filterNot { it.isCompleted }.sortedWith(ByDeadline).groupBy { it.groupAt(now) }
    return TaskGroup.entries.mapNotNull { group -> byGroup[group]?.let { group to it } }
}

// endregion

// region Filtering and sorting

enum class StatusFilter(val label: String) { Open("Open"), Completed("Completed"), All("All") }

sealed interface CourseFilter {
    data object Any : CourseFilter
    data object NoCourse : CourseFilter
    data class Only(val courseId: String) : CourseFilter
}

data class TaskFilter(
    val status: StatusFilter = StatusFilter.Open,
    val course: CourseFilter = CourseFilter.Any,
    /** Shows tasks at this priority or higher; None shows every task. */
    val minPriority: Priority = Priority.None,
)

enum class TaskSort(val label: String) { Deadline("Deadline"), Priority("Priority"), Course("Course") }

/** A titled run of tasks. [key] is stable across recompositions and data changes. */
data class TaskSection(val key: String, val title: String, val tasks: List<Task>, val emphasis: Boolean = false)

fun Task.matches(filter: TaskFilter): Boolean {
    val statusOk = when (filter.status) {
        StatusFilter.Open -> !isCompleted
        StatusFilter.Completed -> isCompleted
        StatusFilter.All -> true
    }
    val courseOk = when (val c = filter.course) {
        CourseFilter.Any -> true
        CourseFilter.NoCourse -> courseId == null
        is CourseFilter.Only -> courseId == c.courseId
    }
    return statusOk && courseOk && priority.level >= filter.minPriority.level
}

/**
 * Filters and arranges tasks into sections.
 *
 * Open tasks are grouped by [sort]: deadline groups (Overdue, Today, Upcoming,
 * No date), priority levels, or courses by name with "No course" last. Within a
 * section tasks are in deadline order, so the most pressing work leads each group.
 * Completed tasks, when the filter includes them, follow in one section, most
 * recently completed first.
 *
 * @param courseNames names of every course a task may refer to, archived included
 */
fun arrangeTasks(
    tasks: List<Task>,
    filter: TaskFilter,
    sort: TaskSort,
    now: LocalDateTime,
    courseNames: Map<String, String>,
): List<TaskSection> {
    val matching = tasks.filter { it.matches(filter) }
    val (completed, open) = matching.partition { it.isCompleted }

    val openSections = when (sort) {
        TaskSort.Deadline -> groupOpenTasks(open, now).map { (group, list) ->
            TaskSection("deadline:${group.name}", group.title, list, emphasis = group == TaskGroup.Overdue)
        }
        TaskSort.Priority -> open.sortedWith(ByDeadline).groupBy { it.priority }
            .toList()
            .sortedByDescending { (priority, _) -> priority.level }
            .map { (priority, list) ->
                TaskSection("priority:${priority.level}", if (priority == Priority.None) "No priority" else priority.label, list)
            }
        TaskSort.Course -> open.sortedWith(ByDeadline)
            .groupBy { task -> task.courseId?.takeIf { it in courseNames } }
            .toList()
            .sortedWith(compareBy(nullsLast()) { (id, _) -> id?.let { courseNames.getValue(it).lowercase() } })
            .map { (id, list) ->
                TaskSection("course:${id ?: "none"}", id?.let(courseNames::getValue) ?: "No course", list)
            }
    }
    val completedSection = completed
        .sortedWith(compareByDescending<Task> { it.completedAt }.thenBy { it.id })
        .takeIf { it.isNotEmpty() }
        ?.let { TaskSection("completed", "Completed", it) }

    return openSections + listOfNotNull(completedSection)
}

// endregion
