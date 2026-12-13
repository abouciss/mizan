package app.daybook.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.daybook.data.db.DaybookDatabase
import app.daybook.domain.model.Grade
import app.daybook.domain.repository.GradeInput
import app.daybook.domain.repository.GradeRepository
import app.daybook.domain.requireTitle
import app.daybook.domain.validateGrade
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlin.time.Clock

class LocalGradeRepository(
    database: DaybookDatabase,
    private val clock: Clock,
    private val dispatchers: AppDispatchers,
) : GradeRepository {
    private val queries = database.gradeQueries

    override fun observeForCourse(courseId: String): Flow<List<Grade>> =
        queries.selectForCourse(courseId, ::toGrade).asFlow().mapToList(dispatchers.io)

    override suspend fun add(courseId: String, input: GradeInput): Grade = io {
        val grade = input.toGrade(newId(), courseId, clock.now())
        insert(grade, clock.millis())
        grade
    }

    override suspend fun update(id: String, input: GradeInput): Unit = io {
        val title = requireTitle(input.title, "A grade")
        validateGrade(input.score, input.outOf, input.weight, input.classAverage)
        queries.update(
            title = title,
            score = input.score,
            out_of = input.outOf,
            weight = input.weight,
            class_average = input.classAverage,
            date = input.date.encode(),
            updated_at = clock.millis(),
            id = id,
        )
    }

    override suspend fun delete(id: String): Grade? = io {
        queries.transactionWithResult {
            queries.selectById(id, ::toGrade).executeAsOneOrNull()?.also { queries.delete(id) }
        }
    }

    override suspend fun restore(grade: Grade): Unit = io { insert(grade, clock.millis()) }

    private fun insert(grade: Grade, now: Long) {
        queries.insert(
            app.daybook.data.db.Grade(
                id = grade.id,
                course_id = grade.courseId,
                title = grade.title,
                score = grade.score,
                out_of = grade.outOf,
                weight = grade.weight,
                class_average = grade.classAverage,
                date = grade.date.encode(),
                created_at = grade.createdAt.encode(),
                updated_at = now,
            ),
        )
    }

    private suspend fun <T> io(block: () -> T): T = withContext(dispatchers.io) { block() }
}

private fun GradeInput.toGrade(id: String, courseId: String, now: kotlin.time.Instant): Grade {
    validateGrade(score, outOf, weight, classAverage)
    return Grade(id, courseId, requireTitle(title, "A grade"), score, outOf, weight, classAverage, date, now)
}

@Suppress("UNUSED_PARAMETER", "LongParameterList")
private fun toGrade(
    id: String,
    courseId: String,
    title: String,
    score: Double,
    outOf: Double,
    weight: Double,
    classAverage: Double?,
    date: String,
    createdAt: Long,
    updatedAt: Long,
) = Grade(id, courseId, title, score, outOf, weight, classAverage, date.toLocalDate(), createdAt.toInstant())
