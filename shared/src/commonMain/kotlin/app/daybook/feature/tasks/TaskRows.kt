package app.daybook.feature.tasks

import app.daybook.domain.TaskDraft
import app.daybook.domain.formatDateTime
import app.daybook.domain.describe
import app.daybook.domain.formatDue
import app.daybook.domain.formatDueRelative
import app.daybook.domain.formatTags
import app.daybook.domain.formatDuration
import app.daybook.domain.isOverdueAt
import app.daybook.domain.matchCourse
import app.daybook.domain.model.Course
import app.daybook.domain.model.Priority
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
    /** "#errands #home", when it has tags. */
    val tags: String? = null,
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
    // Open work says where it stands ("due tomorrow", "overdue by 3 days"); done work, just when it was due.
    dueLabel = task.dueDate?.let {
        if (task.isCompleted) formatDue(it, task.dueTime, now.date, dateImplied) else formatDueRelative(it, task.dueTime, now, dateImplied)
    },
    overdue = task.isOverdueAt(now),
    courseName = if (showCourse) task.courseId?.let(courseNames::get) else null,
    estimate = task.estimateMinutes?.let(::formatDuration),
    subtasks = task.subtasks.takeIf { it.isNotEmpty() }?.let { "${task.subtasksDone}/${it.size}" },
    repeats = task.recurrence != null,
    tags = task.tags.takeIf { it.isNotEmpty() }?.let(::formatTags),
)

/** Reads quick-add text, resolving `#tags` against [courses]. */
fun parseDraft(input: String, today: LocalDate, courses: List<Course>): TaskDraft? =
    parseTaskDraft(input, today) { tag -> matchCourse(tag, courses)?.id }

fun TaskDraft.toNewTask(
    defaultDue: LocalDate? = null,
    defaultCourseId: String? = null,
    defaultPriority: Priority = Priority.None,
    extraTags: List<String> = emptyList(),
) = NewTask(
    title = title,
    dueDate = dueDate ?: defaultDue.takeIf { recurrence == null },
    priority = if (priority == Priority.None) defaultPriority else priority,
    dueTime = dueTime,
    courseId = courseId ?: defaultCourseId,
    estimateMinutes = estimateMinutes,
    recurrence = recurrence,
    tags = (tags + extraTags).distinct(),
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
        draft.tags.takeIf { it.isNotEmpty() }?.let(::formatTags),
        draft.estimateMinutes?.let(::formatDuration),
        draft.recurrence?.describe(start),
    ).joinToString(" · ").ifEmpty { null }
}
