package app.daybook.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOne
import app.daybook.data.db.DaybookDatabase
import app.daybook.data.db.Task_series
import app.daybook.domain.ValidationException
import app.daybook.domain.firstOnOrAfter
import app.daybook.domain.model.Frequency
import app.daybook.domain.model.Priority
import app.daybook.domain.model.RecurrenceRule
import app.daybook.domain.model.Subtask
import app.daybook.domain.model.Task
import app.daybook.domain.model.TaskRecurrence
import app.daybook.domain.nextAfter
import app.daybook.domain.nextOccurrenceOnCompletion
import app.daybook.domain.normalizeOptional
import app.daybook.domain.repository.NewTask
import app.daybook.domain.repository.TaskRepository
import app.daybook.domain.normalizeTags
import app.daybook.domain.requireTitle
import app.daybook.domain.validateTaskFields
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

class LocalTaskRepository(
    private val database: DaybookDatabase,
    private val clock: Clock,
    private val dispatchers: AppDispatchers,
    /** Decides what "today" is when scheduling the next occurrence of a series. */
    private val timeZone: TimeZone,
) : TaskRepository {
    private val queries = database.taskQueries
    private val subtasks = database.subtaskQueries
    private val series = database.taskSeriesQueries

    // region Reads

    private val subtasksByTask: Flow<Map<String, List<Subtask>>> =
        subtasks.selectAll(::toSubtask).asFlow().mapToList(dispatchers.io).map { all -> all.groupBy { it.taskId } }

    private fun Flow<List<Task>>.withSubtasks(): Flow<List<Task>> =
        combine(subtasksByTask) { tasks, byTask -> tasks.map { it.copy(subtasks = byTask[it.id].orEmpty()) } }

    override fun observeOpen(): Flow<List<Task>> =
        queries.selectOpen(::toTask).asFlow().mapToList(dispatchers.io).withSubtasks()

    override fun observeCompleted(limit: Long): Flow<List<Task>> =
        queries.selectCompleted(limit, ::toTask).asFlow().mapToList(dispatchers.io).withSubtasks()

    override fun observeCompletedCount(): Flow<Long> =
        queries.countCompleted().asFlow().mapToOne(dispatchers.io)

    override fun observeCompletedSince(since: Instant): Flow<List<Task>> =
        queries.selectCompletedSince(since.encode(), ::toTask).asFlow().mapToList(dispatchers.io).withSubtasks()

    override fun observeDueBetween(from: LocalDate, to: LocalDate): Flow<List<Task>> =
        queries.selectDueBetween(from.encode(), to.encode(), ::toTask).asFlow().mapToList(dispatchers.io).withSubtasks()

    /** A task with its subtasks, read inside the current transaction. */
    private fun load(id: String): Task? =
        queries.selectById(id, ::toTask).executeAsOneOrNull()
            ?.let { it.copy(subtasks = subtasks.selectForTask(id, ::toSubtask).executeAsList()) }

    // endregion

    // region Tasks

    override suspend fun add(task: NewTask): Task = io {
        val title = requireTitle(task.title, "A task")
        val now = clock.now()
        database.transactionWithResult {
            var due = task.dueDate
            val recurrence = task.recurrence?.let { rule ->
                val anchor = due ?: today()
                val first = rule.firstOnOrAfter(anchor, anchor) ?: throw ValidationException("That repeat rule has already ended.")
                due = first
                TaskRecurrence(newId(), rule, start = first, occurrenceDate = first)
            }
            validateTaskFields(due, task.dueTime, task.estimateMinutes)
            recurrence?.let { insertSeries(it) }
            Task(
                id = newId(),
                title = title,
                dueDate = due,
                completedAt = null,
                createdAt = now,
                priority = task.priority,
                description = normalizeOptional(task.description),
                dueTime = task.dueTime,
                courseId = task.courseId,
                estimateMinutes = task.estimateMinutes,
                updatedAt = now,
                recurrence = recurrence,
                tags = normalizeTags(task.tags),
            ).also(::insert)
        }
    }

    override suspend fun update(task: Task): Unit = io {
        val title = requireTitle(task.title, "A task")
        validateTaskFields(task.dueDate, task.dueTime, task.estimateMinutes)
        queries.updateContent(
            title = title,
            description = normalizeOptional(task.description),
            due_date = task.dueDate?.encode(),
            due_time = task.dueTime?.encode(),
            priority = task.priority.level.toLong(),
            course_id = task.courseId,
            estimate_minutes = task.estimateMinutes?.toLong(),
            tags = encodeTags(task.tags),
            updated_at = clock.millis(),
            id = task.id,
        )
    }

    override suspend fun setDueDate(id: String, dueDate: LocalDate?): Unit = io {
        queries.setDueDate(due_date = dueDate?.encode(), updated_at = clock.millis(), id = id)
    }

    override suspend fun setPriority(id: String, priority: Priority): Unit = io {
        queries.setPriority(priority = priority.level.toLong(), updated_at = clock.millis(), id = id)
    }

    override suspend fun setCompleted(id: String, completed: Boolean): Task? = io {
        database.transactionWithResult {
            val task = load(id) ?: return@transactionWithResult null
            // Idempotent: completing a completed task must not create a second "next".
            if (task.isCompleted == completed) return@transactionWithResult null
            val now = clock.millis()
            queries.setCompletedAt(completed_at = if (completed) now else null, updated_at = now, id = id)
            val recurrence = task.recurrence ?: return@transactionWithResult null
            if (completed) {
                createNextOccurrence(task, recurrence)
            } else {
                removeUntouchedLaterOccurrences(task, recurrence)
                null
            }
        }
    }

    override suspend fun setRecurrence(id: String, rule: RecurrenceRule?): Unit = io {
        database.transaction {
            val task = load(id) ?: return@transaction
            val now = clock.millis()
            if (rule == null) {
                queries.setSeries(series_id = null, occurrence_date = null, due_date = task.dueDate?.encode(), updated_at = now, id = id)
                return@transaction
            }
            val anchor = task.dueDate ?: today()
            val first = rule.firstOnOrAfter(anchor, anchor) ?: throw ValidationException("That repeat rule has already ended.")
            val recurrence = TaskRecurrence(newId(), rule, start = first, occurrenceDate = first)
            insertSeries(recurrence)
            queries.setSeries(series_id = recurrence.seriesId, occurrence_date = first.encode(), due_date = first.encode(), updated_at = now, id = id)
        }
    }

    override suspend fun skipOccurrence(id: String): Task? = io {
        database.transactionWithResult {
            val task = load(id)?.takeUnless { it.isCompleted } ?: return@transactionWithResult null
            val recurrence = task.recurrence ?: return@transactionWithResult null
            val next = createNextOccurrence(task, recurrence)
            queries.delete(id)
            next
        }
    }

    override suspend fun delete(id: String): Task? = io {
        database.transactionWithResult {
            load(id)?.also { queries.delete(id) }
        }
    }

    override suspend fun restore(task: Task): Unit = io {
        database.transaction {
            task.recurrence?.let(::insertSeries)
            insert(task)
        }
    }

    /**
     * Creates the occurrence after [task]: the next scheduled date that isn't in the
     * past and doesn't already have an occurrence. Nothing is created while another
     * occurrence of the series is still open, or once the rule has ended.
     */
    private fun createNextOccurrence(task: Task, recurrence: TaskRecurrence): Task? {
        if (queries.selectOtherOpenInSeries(recurrence.seriesId, task.id).executeAsList().isNotEmpty()) return null
        val rule = recurrence.rule
        var date = rule.nextOccurrenceOnCompletion(recurrence.occurrenceDate, today(), recurrence.start) ?: return null
        while (queries.countOccurrence(recurrence.seriesId, date.encode()).executeAsOne() > 0) {
            date = rule.nextAfter(date, recurrence.start) ?: return null
        }
        val now = clock.now()
        // Derived, not random: two devices completing the same occurrence offline create
        // the same next occurrence, which sync then merges instead of duplicating.
        val nextId = occurrenceId(recurrence.seriesId, date)
        val next = task.copy(
            id = nextId,
            dueDate = date,
            completedAt = null,
            createdAt = now,
            updatedAt = now,
            recurrence = recurrence.copy(occurrenceDate = date),
            subtasks = task.subtasks.mapIndexed { i, s -> s.copy(id = "$nextId~$i", taskId = nextId, done = false, position = i) },
        )
        insert(next)
        return next
    }

    /** Undoes [createNextOccurrence] when a completion is reversed, unless the user already changed the next one. */
    private fun removeUntouchedLaterOccurrences(task: Task, recurrence: TaskRecurrence) {
        queries.selectOtherOpenInSeries(recurrence.seriesId, task.id).executeAsList()
            .filter { other ->
                val date = other.occurrence_date?.toLocalDate()
                date != null && date > recurrence.occurrenceDate && other.created_at == other.updated_at
            }
            .forEach { queries.delete(it.id) }
    }

    private fun insert(task: Task) {
        queries.insert(
            app.daybook.data.db.Task(
                id = task.id,
                title = task.title,
                due_date = task.dueDate?.encode(),
                completed_at = task.completedAt?.encode(),
                created_at = task.createdAt.encode(),
                updated_at = task.updatedAt.encode(),
                priority = task.priority.level.toLong(),
                description = task.description,
                due_time = task.dueTime?.encode(),
                course_id = task.courseId,
                estimate_minutes = task.estimateMinutes?.toLong(),
                series_id = task.recurrence?.seriesId,
                occurrence_date = task.recurrence?.occurrenceDate?.encode(),
                tags = encodeTags(task.tags),
            ),
        )
        task.subtasks.forEach(::insertSubtask)
    }

    private fun insertSeries(recurrence: TaskRecurrence) {
        val rule = recurrence.rule
        series.insert(
            Task_series(
                id = recurrence.seriesId,
                frequency = rule.frequency.name,
                repeat_interval = rule.interval.toLong(),
                weekdays = rule.weekdays.encodeWeekdays(),
                start_date = recurrence.start.encode(),
                until_date = rule.until?.encode(),
                created_at = clock.millis(),
            ),
        )
    }

    // endregion

    // region Subtasks (each change counts as a modification of its task)

    override suspend fun addSubtask(taskId: String, title: String): Subtask = io {
        val clean = requireTitle(title, "A subtask")
        database.transactionWithResult {
            val position = subtasks.nextPosition(taskId).executeAsOne()
            Subtask(newId(), taskId, clean, done = false, position = position.toInt()).also {
                insertSubtask(it)
                touch(taskId)
            }
        }
    }

    override suspend fun renameSubtask(id: String, title: String): Unit = io {
        val clean = requireTitle(title, "A subtask")
        database.transaction {
            val subtask = subtasks.selectById(id, ::toSubtask).executeAsOneOrNull() ?: return@transaction
            subtasks.rename(title = clean, id = id)
            touch(subtask.taskId)
        }
    }

    override suspend fun setSubtaskDone(id: String, done: Boolean): Unit = io {
        database.transaction {
            val subtask = subtasks.selectById(id, ::toSubtask).executeAsOneOrNull() ?: return@transaction
            subtasks.setDone(done = done, id = id)
            touch(subtask.taskId)
        }
    }

    override suspend fun deleteSubtask(id: String): Subtask? = io {
        database.transactionWithResult {
            subtasks.selectById(id, ::toSubtask).executeAsOneOrNull()?.also {
                subtasks.delete(id)
                touch(it.taskId)
            }
        }
    }

    override suspend fun restoreSubtask(subtask: Subtask): Unit = io {
        database.transaction {
            insertSubtask(subtask)
            touch(subtask.taskId)
        }
    }

    private fun insertSubtask(subtask: Subtask) {
        subtasks.insert(app.daybook.data.db.Subtask(subtask.id, subtask.taskId, subtask.title, subtask.done, subtask.position.toLong()))
    }

    private fun touch(taskId: String) {
        queries.touch(updated_at = clock.millis(), id = taskId)
    }

    // endregion

    private fun today(): LocalDate = clock.now().toLocalDateTime(timeZone).date

    private suspend fun <T> io(block: () -> T): T = withContext(dispatchers.io) { block() }
}

@Suppress("LongParameterList")
private fun toTask(
    id: String,
    title: String,
    dueDate: String?,
    completedAt: Long?,
    createdAt: Long,
    updatedAt: Long,
    priority: Long,
    description: String?,
    dueTime: Long?,
    courseId: String?,
    estimateMinutes: Long?,
    seriesId: String?,
    occurrenceDate: String?,
    tags: String,
    frequency: String?,
    repeatInterval: Long?,
    weekdays: String?,
    startDate: String?,
    untilDate: String?,
): Task {
    val rule = if (frequency != null && repeatInterval != null) decodeRule(frequency, repeatInterval, weekdays.orEmpty(), untilDate) else null
    val recurrence = if (seriesId != null && occurrenceDate != null && rule != null && startDate != null) {
        TaskRecurrence(
            seriesId = seriesId,
            rule = rule,
            start = startDate.toLocalDate(),
            occurrenceDate = occurrenceDate.toLocalDate(),
        )
    } else null
    return Task(
        id = id,
        title = title,
        dueDate = dueDate?.toLocalDate(),
        completedAt = completedAt?.toInstant(),
        createdAt = createdAt.toInstant(),
        priority = Priority.ofLevel(priority.toInt()),
        description = description,
        dueTime = dueTime?.toLocalTime(),
        courseId = courseId,
        estimateMinutes = estimateMinutes?.toInt(),
        updatedAt = updatedAt.toInstant(),
        recurrence = recurrence,
        tags = tags.split(' ').filter { it.isNotEmpty() },
    )
}

/** Tags as stored: normalized, space-separated. */
private fun encodeTags(tags: List<String>): String = normalizeTags(tags).joinToString(" ")

private fun toSubtask(id: String, taskId: String, title: String, done: Boolean, position: Long) =
    Subtask(id, taskId, title, done, position.toInt())

/** The id of a recurring task's occurrence on [date]: the same on every device. */
internal fun occurrenceId(seriesId: String, date: kotlinx.datetime.LocalDate): String = "$seriesId~$date"
