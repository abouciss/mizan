package app.daybook.data

import app.daybook.domain.ValidationException
import app.daybook.domain.model.EventKind
import app.daybook.domain.model.Frequency
import app.daybook.domain.model.RecurrenceRule
import app.daybook.domain.repository.NewEvent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class AcademicRepositoriesTest {
    private val db = inMemoryDatabase()
    private val clock = FakeClock(step = 1.seconds)
    private val courses = LocalCourseRepository(db, clock, testDispatchers)
    private val assignments = LocalAssignmentRepository(db, clock, testDispatchers)
    private val calendar = LocalCalendarRepository(db, clock, testDispatchers, TimeZone.UTC)
    private val sessions = LocalStudySessionRepository(db, clock, testDispatchers)

    private val monday = LocalDate(2026, 12, 14)

    @Test fun coursesAreSortedByNameAndArchivedOnesLeaveActiveList() = runTest {
        val physics = courses.add("physics", code = " PHYS-101 ", instructor = "  ")
        courses.add("Algebra")
        assertEquals(listOf("Algebra", "physics"), courses.observeActive().first().map { it.name })
        assertEquals("PHYS-101", physics.code)
        assertNull(physics.instructor)

        courses.setArchived(physics.id, true)
        assertEquals(listOf("Algebra"), courses.observeActive().first().map { it.name })
        assertEquals(listOf("Algebra", "physics"), courses.observeAll().first().map { it.name })
    }

    @Test fun openAssignmentsOrderTimedBeforeEndOfDayAndHideArchivedCourses() = runTest {
        val course = courses.add("Algebra")
        assignments.add(course.id, "End of day", monday)
        assignments.add(course.id, "Morning", monday, dueTime = LocalTime(9, 0))
        assignments.add(course.id, "Earlier", LocalDate(2026, 12, 13), dueTime = LocalTime(23, 59))

        assertEquals(listOf("Earlier", "Morning", "End of day"), assignments.observeOpen().first().map { it.title })

        courses.setArchived(course.id, true)
        assertEquals(emptyList(), assignments.observeOpen().first())
        assertEquals(3, assignments.observeForCourse(course.id).first().size)
    }

    @Test fun submittingRemovesFromOpenAndDeleteCanBeUndone() = runTest {
        val course = courses.add("Algebra")
        val a = assignments.add(course.id, "Problem set", monday, notes = "  ")
        assertNull(a.notes)

        assignments.setSubmitted(a.id, true)
        assertEquals(emptyList(), assignments.observeOpen().first())
        assignments.setSubmitted(a.id, false)

        val deleted = assignments.delete(a.id)!!
        assertEquals(emptyList(), assignments.observeOpen().first())
        assignments.restore(deleted)
        assertEquals(listOf(a), assignments.observeOpen().first())
    }

    @Test fun assignmentNeedsAnExistingCourse() = runTest {
        // Foreign keys are enforced, so orphaned coursework can't be stored.
        assertFailsWith<Exception> { assignments.add("no-such-course", "Essay", monday) }
    }

    @Test fun deletingACourseCascadesButKeepsStudyTime() = runTest {
        val course = courses.add("Algebra")
        val a = assignments.add(course.id, "Problem set", monday)
        calendar.add(NewEvent("Lecture", EventKind.Class, monday, LocalTime(9, 0), LocalTime(11, 0), courseId = course.id, recurrence = RecurrenceRule(Frequency.Weekly)))
        val session = sessions.plan(monday, 90, courseId = course.id, assignmentId = a.id)

        courses.delete(course.id)

        assertEquals(emptyList(), assignments.observeForCourse(course.id).first())
        assertEquals(emptyList(), calendar.observeForCourse(course.id).first())
        val kept = sessions.observeBetween(monday, monday).first().single()
        assertEquals(session.id, kept.id)
        assertNull(kept.courseId)
        assertNull(kept.assignmentId)
    }

    @Test fun studySessionsArePlannedThenLogged() = runTest {
        val s = sessions.plan(monday, 50, start = LocalTime(16, 0), notes = "Chapter 7")
        assertEquals(false, s.isLogged)
        sessions.log(s.id, 35)
        val logged = sessions.observeBetween(monday, monday).first().single()
        assertEquals(35, logged.loggedMinutes)
        assertEquals(LocalTime(16, 0), logged.start)
        assertTrue(logged.isLogged)
        assertFailsWith<ValidationException> { sessions.plan(monday, 0) }
    }
}
