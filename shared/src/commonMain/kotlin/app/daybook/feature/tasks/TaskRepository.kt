package app.daybook.feature.tasks

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOne
import app.daybook.core.AppDispatchers
import app.daybook.db.DaybookDatabase
import app.daybook.domain.Task
import app.daybook.domain.normalizeTitle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid
import app.daybook.db.Task as TaskRow

/**
 * The only way tasks are read or written. Reads are Flows over the database, so
 * every screen updates by itself after any write.
 */
class TaskRepository(
    private val database: DaybookDatabase,
    private val clock: Clock,
    private val dispatchers: AppDispatchers,
) {
    private val queries get() = database.taskQueries

    fun observeOpen(): Flow<List<Task>> =
        queries.selectOpen().asFlow().mapToList(dispatchers.io).map { rows -> rows.map { it.toDomain() } }

    fun observeCompleted(limit: Long): Flow<List<Task>> =
        queries.selectCompleted(limit, ::TaskRow).asFlow().mapToList(dispatchers.io).map { rows -> rows.map { it.toDomain() } }

    fun observeCompletedCount(): Flow<Long> =
        queries.countCompleted().asFlow().mapToOne(dispatchers.io)

    suspend fun add(title: String, dueDate: LocalDate?): Task = io {
        val now = clock.now()
        val task = Task(
            id = Uuid.random().toString(),
            title = requireNotNull(normalizeTitle(title)) { "A task needs a title" },
            dueDate = dueDate,
            completedAt = null,
            createdAt = now,
        )
        queries.insert(task.toRow(updatedAt = now))
        task
    }

    suspend fun update(id: String, title: String, dueDate: LocalDate?) = io {
        val clean = requireNotNull(normalizeTitle(title)) { "A task needs a title" }
        queries.updateContent(title = clean, due_date = dueDate?.toString(), updated_at = nowMillis(), id = id)
    }

    suspend fun setDueDate(id: String, dueDate: LocalDate?) = io {
        queries.setDueDate(due_date = dueDate?.toString(), updated_at = nowMillis(), id = id)
    }

    suspend fun setCompleted(id: String, completed: Boolean) = io {
        val now = nowMillis()
        queries.setCompletedAt(completed_at = if (completed) now else null, updated_at = now, id = id)
    }

    /** Deletes the task and returns it, so the caller can offer undo with [restore]. */
    suspend fun delete(id: String): Task? = io {
        queries.transactionWithResult {
            val existing = queries.selectById(id).executeAsOneOrNull()
            queries.delete(id)
            existing?.toDomain()
        }
    }

    suspend fun restore(task: Task) = io {
        queries.insert(task.toRow(updatedAt = clock.now()))
    }

    private fun nowMillis() = clock.now().toEpochMilliseconds()

    private suspend fun <T> io(block: () -> T): T = withContext(dispatchers.io) { block() }
}

private fun TaskRow.toDomain() = Task(
    id = id,
    title = title,
    dueDate = due_date?.let(LocalDate::parse),
    completedAt = completed_at?.let(Instant::fromEpochMilliseconds),
    createdAt = Instant.fromEpochMilliseconds(created_at),
)

private fun Task.toRow(updatedAt: Instant) = TaskRow(
    id = id,
    title = title,
    due_date = dueDate?.toString(),
    completed_at = completedAt?.toEpochMilliseconds(),
    created_at = createdAt.toEpochMilliseconds(),
    updated_at = updatedAt.toEpochMilliseconds(),
)
