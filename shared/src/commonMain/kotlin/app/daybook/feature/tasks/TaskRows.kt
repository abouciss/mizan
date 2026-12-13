package app.daybook.feature.tasks

import app.daybook.domain.TaskDraft
import app.daybook.domain.formatDateTime
import app.daybook.domain.describe
import app.daybook.domain.formatDue
import app.daybook.domain.formatDuration
import app.daybook.domain.isOverdueAt
import app.daybook.domain.matchCourse
import app.daybook.domain.model.Course
import app.daybook.domain.model.Task
import app.daybook.domain.parseTaskDraft
import app.daybook.domain.repository.NewTask
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

/**
 * A task as a list row shows it: every label already formatted, so rows on the
 * Tasks and Today screens are built by the same rules and only render.
 */
data class TaskRowModel(
    val task: Task,
    val dueLabel: String?,
    val overdue: Boolean,
    /** Null when the context already implies the course (grouped or filtered by it). */
    val courseName: String?,
    val estimate: String?,
    /** "2/5" subtasks done, when there are any. */
    val subtasks: String?,
    val repeats: Boolean,
)

/**
 * @param dateImplied the row's section already names the day, so only a time is shown
 * @param showCourse false where every row shares the course
 */
fun taskRowModel(
    task: Task,
    now: LocalDateTime,
    courseNames: Map<String, String>,
    dateImplied: Boolean = false,
    showCourse: Boolean = true,
) = TaskRowModel(
    task = task,
    dueLabel = task.dueDate?.let { formatDue(it, task.dueTime, now.date, dateImplied) },
    overdue = task.isOverdueAt(now),
    courseName = if (showCourse) task.courseId?.let(courseNames::get) else null,
    estimate = task.estimateMinutes?.let(::formatDuration),
    subtasks = task.subtasks.takeIf { it.isNotEmpty() }?.let { "${task.subtasksDone}/${it.size}" },
    repeats = task.recurrence != null,
)

/** Reads quick-add text, resolving `#tags` against [courses]. */
fun parseDraft(input: String, today: LocalDate, courses: List<Course>): TaskDraft? =
    parseTaskDraft(input, today) { tag -> matchCourse(tag, courses)?.id }

fun TaskDraft.toNewTask(defaultDue: LocalDate? = null, defaultCourseId: String? = null) = NewTask(
    title = title,
    dueDate = dueDate ?: defaultDue.takeIf { recurrence == null },
    priority = priority,
    dueTime = dueTime,
    courseId = courseId ?: defaultCourseId,
    estimateMinutes = estimateMinutes,
    recurrence = recurrence,
)

/**
 * Preview of what quick-add text will set besides the title, e.g.
 * "Fri 18 Dec 17:00 · High · Algebra · 2h · Every week on Fri"; null if nothing.
 */
fun describeDraft(input: String, today: LocalDate, courses: List<Course> = emptyList()): String? {
    val draft = parseDraft(input, today, courses) ?: return null
    val start = draft.dueDate ?: today
    return listOfNotNull(
        draft.dueDate?.let { formatDateTime(it, draft.dueTime, today) },
        draft.priority.takeIf { it.level > 0 }?.let { "${it.label} priority" },
        draft.courseId?.let { id -> courses.firstOrNull { it.id == id }?.let { it.code ?: it.name } },
        draft.estimateMinutes?.let(::formatDuration),
        draft.recurrence?.describe(start),
    ).joinToString(" · ").ifEmpty { null }
}
