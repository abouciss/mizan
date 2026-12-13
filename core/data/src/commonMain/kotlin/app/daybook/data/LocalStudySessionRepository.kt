package app.daybook.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.daybook.data.db.DaybookDatabase
import app.daybook.data.db.Study_session
import app.daybook.domain.model.StudySession
import app.daybook.domain.model.StudyTotal
import app.daybook.domain.repository.StudyFor
import app.daybook.domain.requireValid
import app.daybook.domain.normalizeOptional
import app.daybook.domain.repository.StudySessionRepository
import app.daybook.domain.validateStudyMinutes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.time.Clock

class LocalStudySessionRepository(
    database: DaybookDatabase,
    private val clock: Clock,
    private val dispatchers: AppDispatchers,
) : StudySessionRepository {
    private val queries = database.studySessionQueries

    override fun observeBetween(from: LocalDate, to: LocalDate): Flow<List<StudySession>> =
        queries.selectBetween(from.encode(), to.encode(), ::toSession).asFlow().mapToList(dispatchers.io)

    override fun observeForCourse(courseId: String): Flow<List<StudySession>> =
        queries.selectForCourse(courseId, ::toSession).asFlow().mapToList(dispatchers.io)

    override fun observeTotals(): Flow<List<StudyTotal>> =
        queries.selectTotals { assignmentId, taskId, examEventId, examDate, minutes ->
            StudyTotal(assignmentId, taskId, examEventId, examDate?.toLocalDate(), (minutes ?: 0L).toInt())
        }.asFlow().mapToList(dispatchers.io)

    override suspend fun plan(
        date: LocalDate,
        plannedMinutes: Int,
        start: LocalTime?,
        courseId: String?,
        assignmentId: String?,
        notes: String?,
    ): StudySession = io {
        validateStudyMinutes(plannedMinutes, logged = null)
        val session = StudySession(newId(), courseId, assignmentId, date, start, plannedMinutes, null, normalizeOptional(notes), clock.now())
        insert(session)
        session
    }

    override suspend fun logStudy(date: LocalDate, start: LocalTime?, minutes: Int, studyFor: StudyFor): StudySession = io {
        validateStudyMinutes(minutes, minutes)
        val targets = listOfNotNull(studyFor.assignmentId, studyFor.taskId, studyFor.examEventId)
        requireValid(targets.size <= 1) { "A study session is for one thing at most." }
        requireValid((studyFor.examEventId == null) == (studyFor.examDate == null)) { "An exam session needs the exam's date." }
        val session = StudySession(
            id = newId(), courseId = studyFor.courseId, assignmentId = studyFor.assignmentId, date = date, start = start,
            plannedMinutes = minutes, loggedMinutes = minutes, notes = null, createdAt = clock.now(),
            taskId = studyFor.taskId, examEventId = studyFor.examEventId, examDate = studyFor.examDate,
        )
        insert(session)
        session
    }

    private fun insert(s: StudySession) = queries.insert(
        Study_session(
            id = s.id,
            course_id = s.courseId,
            assignment_id = s.assignmentId,
            date = s.date.encode(),
            start_minute = s.start?.encode(),
            planned_minutes = s.plannedMinutes.toLong(),
            logged_minutes = s.loggedMinutes?.toLong(),
            notes = s.notes,
            created_at = s.createdAt.encode(),
            updated_at = clock.millis(),
            task_id = s.taskId,
            exam_event_id = s.examEventId,
            exam_date = s.examDate?.encode(),
        ),
    )

    override suspend fun log(id: String, minutes: Int): Unit = io {
        validateStudyMinutes(planned = 1, logged = minutes)
        queries.setLogged(logged_minutes = minutes.toLong(), updated_at = clock.millis(), id = id)
    }

    override suspend fun update(session: StudySession): Unit = io {
        validateStudyMinutes(session.plannedMinutes, session.loggedMinutes)
        queries.update(
            course_id = session.courseId,
            assignment_id = session.assignmentId,
            date = session.date.encode(),
            start_minute = session.start?.encode(),
            planned_minutes = session.plannedMinutes.toLong(),
            logged_minutes = session.loggedMinutes?.toLong(),
            notes = normalizeOptional(session.notes),
            updated_at = clock.millis(),
            id = session.id,
        )
    }

    override suspend fun delete(id: String): StudySession? = io {
        queries.transactionWithResult {
            queries.selectById(id, ::toSession).executeAsOneOrNull()?.also { queries.delete(id) }
        }
    }

    private suspend fun <T> io(block: () -> T): T = withContext(dispatchers.io) { block() }
}

@Suppress("UNUSED_PARAMETER")
private fun toSession(
    id: String,
    courseId: String?,
    assignmentId: String?,
    date: String,
    startMinute: Long?,
    plannedMinutes: Long,
    loggedMinutes: Long?,
    notes: String?,
    createdAt: Long,
    updatedAt: Long,
    taskId: String?,
    examEventId: String?,
    examDate: String?,
) = StudySession(
    id, courseId, assignmentId, date.toLocalDate(), startMinute?.toLocalTime(),
    plannedMinutes.toInt(), loggedMinutes?.toInt(), notes, createdAt.toInstant(),
    taskId, examEventId, examDate?.toLocalDate(),
)
