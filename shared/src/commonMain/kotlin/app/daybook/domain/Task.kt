package app.daybook.domain

import kotlinx.datetime.LocalDate
import kotlin.time.Instant

data class Task(
    val id: String,
    val title: String,
    val dueDate: LocalDate?,
    val completedAt: Instant?,
    val createdAt: Instant,
) {
    val isCompleted: Boolean get() = completedAt != null
}

enum class TaskGroup(val title: String) {
    Overdue("Overdue"),
    Today("Today"),
    Upcoming("Upcoming"),
    NoDate("No date"),
}

fun Task.groupOn(today: LocalDate): TaskGroup = when {
    dueDate == null -> TaskGroup.NoDate
    dueDate < today -> TaskGroup.Overdue
    dueDate == today -> TaskGroup.Today
    else -> TaskGroup.Upcoming
}

/**
 * Splits open tasks into groups in display order, dropping empty groups. Within a
 * group tasks are ordered by due date, then by creation time.
 */
fun groupOpenTasks(tasks: List<Task>, today: LocalDate): List<Pair<TaskGroup, List<Task>>> {
    val byGroup = tasks
        .filterNot { it.isCompleted }
        .sortedWith(compareBy<Task, LocalDate?>(nullsLast()) { it.dueDate }.thenBy { it.createdAt })
        .groupBy { it.groupOn(today) }
    return TaskGroup.entries.mapNotNull { group -> byGroup[group]?.let { group to it } }
}

/** Trims a title and collapses inner whitespace; null if nothing is left. */
fun normalizeTitle(raw: String): String? =
    raw.trim().replace(Regex("\\s+"), " ").takeIf { it.isNotEmpty() }
