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

/**
 * Which slice of the tasks is shown: one of the Tasks screen's vertical tabs. Every task
 * is in [All]; the others each pick out the tasks with one date group, priority, course
 * or tag.
 */
sealed interface TaskView {
    data object All : TaskView
    /** Due today, or overdue. */
    data object Today : TaskView
    /** Due after today. */
    data object Upcoming : TaskView
    data object NoDate : TaskView
    /** Exactly this priority; [Priority.None] is "No priority". */
    data class OfPriority(val priority: Priority) : TaskView
    /** [courseId] null: tasks without a course. */
    data class OfCourse(val courseId: String?) : TaskView
    data class OfTag(val tag: String) : TaskView
}

data class TaskFilter(
    val status: StatusFilter = StatusFilter.Open,
    val view: TaskView = TaskView.All,
)

enum class TaskSort(val label: String) { Deadline("Deadline"), Priority("Priority"), Course("Course") }

/** A titled run of tasks. [key] is stable across recompositions and data changes. */
data class TaskSection(val key: String, val title: String, val tasks: List<Task>, val emphasis: Boolean = false)

/** Whether the task is in [view] at [now]. Date views read completed tasks by their deadline alone. */
fun Task.isIn(view: TaskView, now: LocalDateTime): Boolean = when (view) {
    TaskView.All -> true
    TaskView.Today -> dueDate != null && (dueDate <= now.date || isOverdueAt(now))
    TaskView.Upcoming -> dueDate != null && dueDate > now.date
    TaskView.NoDate -> dueDate == null
    is TaskView.OfPriority -> priority == view.priority
    is TaskView.OfCourse -> courseId == view.courseId
    is TaskView.OfTag -> view.tag in tags
}

fun Task.matches(filter: TaskFilter, now: LocalDateTime): Boolean {
    val statusOk = when (filter.status) {
        StatusFilter.Open -> !isCompleted
        StatusFilter.Completed -> isCompleted
        StatusFilter.All -> true
    }
    return statusOk && isIn(filter.view, now)
}

/** A vertical tab: a view and how many open tasks it holds. */
data class TaskTab(val view: TaskView, val label: String, val count: Int)

/** A titled run of tabs: "Priority", "Courses", "Tags". The first group has no title. */
data class TaskTabGroup(val title: String?, val tabs: List<TaskTab>)

/**
 * The Tasks screen's tabs over [open] tasks: All and the date views, then each priority,
 * course and tag that has open tasks, with their counts. [selected] is kept even when
 * empty, so the tab you are on never disappears under you.
 *
 * @param courses active courses, by name; archived courses' tasks count under All only
 */
fun taskTabs(open: List<Task>, courses: List<Pair<String, String>>, now: LocalDateTime, selected: TaskView): List<TaskTabGroup> {
    fun tab(view: TaskView, label: String) = TaskTab(view, label, open.count { it.isIn(view, now) })
    fun List<TaskTab>.shown() = filter { it.count > 0 || it.view == selected }
    val dates = listOf(
        tab(TaskView.All, "All"),
        tab(TaskView.Today, "Today"),
        tab(TaskView.Upcoming, "Upcoming"),
        tab(TaskView.NoDate, "No date"),
    ).filter { it.view == TaskView.All || it.count > 0 || it.view == selected }
    val priorities = Priority.entries.sortedByDescending { it.level }
        .map { tab(TaskView.OfPriority(it), if (it == Priority.None) "No priority" else it.label) }
        .shown()
    val courseTabs = (courses.map { (id, name) -> tab(TaskView.OfCourse(id), name) } + tab(TaskView.OfCourse(null), "No course")).shown()
    val tags = (open.flatMap { it.tags } + listOfNotNull((selected as? TaskView.OfTag)?.tag)).distinct().sorted()
        .map { tab(TaskView.OfTag(it), "#$it") }
    return listOf(
        TaskTabGroup(null, dates),
        TaskTabGroup("Priority", priorities),
        TaskTabGroup("Courses", courseTabs),
        TaskTabGroup("Tags", tags),
    ).filter { it.tabs.isNotEmpty() }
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
    val matching = tasks.filter { it.matches(filter, now) }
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
