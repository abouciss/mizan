package app.daybook.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOneOrNull
import app.daybook.data.db.DaybookDatabase
import app.daybook.domain.model.Course
import app.daybook.domain.normalizeOptional
import app.daybook.domain.repository.CourseRepository
import app.daybook.domain.requireTitle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlin.time.Clock

class LocalCourseRepository(
    database: DaybookDatabase,
    private val clock: Clock,
    private val dispatchers: AppDispatchers,
) : CourseRepository {
    private val queries = database.courseQueries

    override fun observeActive(): Flow<List<Course>> = queries.selectActive(::toCourse).asFlow().mapToList(dispatchers.io)

    override fun observeAll(): Flow<List<Course>> = queries.selectAll(::toCourse).asFlow().mapToList(dispatchers.io)

    override fun observe(id: String): Flow<Course?> =
        queries.selectById(id, ::toCourse).asFlow().mapToOneOrNull(dispatchers.io)

    override suspend fun add(name: String, code: String?, instructor: String?): Course = io {
        val course = Course(newId(), requireTitle(name, "A course"), normalizeOptional(code), normalizeOptional(instructor), archived = false, createdAt = clock.now())
        val now = clock.millis()
        queries.insert(course.id, course.name, course.code, course.instructor, course.archived, course.createdAt.encode(), now)
        course
    }

    override suspend fun update(course: Course): Unit = io {
        queries.update(
            name = requireTitle(course.name, "A course"),
            code = normalizeOptional(course.code),
            instructor = normalizeOptional(course.instructor),
            archived = course.archived,
            updated_at = clock.millis(),
            id = course.id,
        )
    }

    override suspend fun setArchived(id: String, archived: Boolean): Unit = io {
        queries.setArchived(archived = archived, updated_at = clock.millis(), id = id)
    }

    override suspend fun delete(id: String): Unit = io { queries.delete(id) }

    private suspend fun <T> io(block: () -> T): T = withContext(dispatchers.io) { block() }
}

@Suppress("UNUSED_PARAMETER")
private fun toCourse(id: String, name: String, code: String?, instructor: String?, archived: Boolean, createdAt: Long, updatedAt: Long) =
    Course(id, name, code, instructor, archived, createdAt.toInstant())
