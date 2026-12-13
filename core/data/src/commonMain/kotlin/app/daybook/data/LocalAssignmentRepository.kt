package app.daybook.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.daybook.data.db.DaybookDatabase
import app.daybook.domain.model.Assignment
import app.daybook.domain.model.Priority
import app.daybook.domain.validateEstimate
import app.daybook.domain.normalizeOptional
import app.daybook.domain.repository.AssignmentRepository
import app.daybook.domain.requireTitle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.time.Clock
import kotlin.time.Instant

class LocalAssignmentRepository(
    database: DaybookDatabase,
    private val clock: Clock,
    private val dispatchers: AppDispatchers,
) : AssignmentRepository {
    private val queries = database.assignmentQueries

    override fun observeOpen(): Flow<List<Assignment>> =
        queries.selectOpen().asFlow().mapToList(dispatchers.io).map { rows -> rows.map { it.toDomain() } }

    override fun observeForCourse(courseId: String): Flow<List<Assignment>> =
        queries.selectForCourse(courseId).asFlow().mapToList(dispatchers.io).map { rows -> rows.map { it.toDomain() } }

    override fun observeSubmittedSince(since: Instant): Flow<List<Assignment>> =
        queries.selectSubmittedSince(since.encode()).asFlow().mapToList(dispatchers.io).map { rows -> rows.map { it.toDomain() } }

    override fun observeDueBetween(from: LocalDate, to: LocalDate): Flow<List<Assignment>> =
        queries.selectDueBetween(from.encode(), to.encode()).asFlow().mapToList(dispatchers.io).map { rows -> rows.map { it.toDomain() } }

    override suspend fun add(courseId: String, title: String, dueDate: LocalDate, dueTime: LocalTime?, notes: String?): Assignment = io {
        val assignment = Assignment(
            id = newId(),
            courseId = courseId,
            title = requireTitle(title, "An assignment"),
            dueDate = dueDate,
            dueTime = dueTime,
            notes = normalizeOptional(notes),
            submittedAt = null,
            createdAt = clock.now(),
        )
        insert(assignment)
        assignment
    }

    override suspend fun update(assignment: Assignment): Unit = io {
        validateEstimate(assignment.estimateMinutes)
        queries.update(
            course_id = assignment.courseId,
            title = requireTitle(assignment.title, "An assignment"),
            due_date = assignment.dueDate.encode(),
            due_time = assignment.dueTime?.encode(),
            notes = normalizeOptional(assignment.notes),
            estimate_minutes = assignment.estimateMinutes?.toLong(),
            priority = assignment.priority.level.toLong(),
            updated_at = clock.millis(),
            id = assignment.id,
        )
    }

    override suspend fun setSubmitted(id: String, submitted: Boolean): Unit = io {
        val now = clock.millis()
        queries.setSubmittedAt(submitted_at = if (submitted) now else null, updated_at = now, id = id)
    }

    override suspend fun delete(id: String): Assignment? = io {
        queries.transactionWithResult {
            queries.selectById(id).executeAsOneOrNull()?.toDomain()
                ?.also { queries.delete(id) }
        }
    }

    override suspend fun restore(assignment: Assignment): Unit = io { insert(assignment) }

    private fun insert(a: Assignment) = queries.insert(
        id = a.id,
        course_id = a.courseId,
        title = a.title,
        due_date = a.dueDate.encode(),
        due_time = a.dueTime?.encode(),
        notes = a.notes,
        submitted_at = a.submittedAt?.encode(),
        created_at = a.createdAt.encode(),
        updated_at = clock.millis(),
        estimate_minutes = a.estimateMinutes?.toLong(),
        priority = a.priority.level.toLong(),
    )

    private suspend fun <T> io(block: () -> T): T = withContext(dispatchers.io) { block() }
}

private fun app.daybook.data.db.Assignment.toDomain() = Assignment(
    id = id,
    courseId = course_id,
    title = title,
    dueDate = due_date.toLocalDate(),
    dueTime = due_time?.toLocalTime(),
    notes = notes,
    submittedAt = submitted_at?.toInstant(),
    createdAt = created_at.toInstant(),
    estimateMinutes = estimate_minutes?.toInt(),
    priority = Priority.ofLevel(priority.toInt()),
)
