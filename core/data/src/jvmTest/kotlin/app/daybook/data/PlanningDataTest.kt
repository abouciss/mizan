package app.daybook.data

import app.daybook.domain.EditScope
import app.daybook.domain.ValidationException
import app.daybook.domain.model.EventKind
import app.daybook.domain.model.Frequency
import app.daybook.domain.model.Priority
import app.daybook.domain.model.RecurrenceRule
import app.daybook.domain.model.StudyTotal
import app.daybook.domain.planning.StudyPreferences
import app.daybook.domain.planning.StudyWindow
import app.daybook.domain.repository.NewEvent
import app.daybook.domain.repository.StudyFor
import app.daybook.domain.toEdit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.seconds

/** What the study planner reads and writes, in real SQLite. */
class PlanningDataTest {
    private val db = inMemoryDatabase()
    private val clock = FakeClock(step = 1.seconds)
    private val courses = LocalCourseRepository(db, clock, testDispatchers)
    private val assignments = LocalAssignmentRepository(db, clock, testDispatchers)
    private val calendar = LocalCalendarRepository(db, clock, testDispatchers, TimeZone.UTC)
    private val study = LocalStudySessionRepository(db, clock, testDispatchers)
    private val settings = LocalSettingsRepository(db, testDispatchers)
    private val monday = LocalDate(2026, 12, 14)

    @Test fun assignmentEstimateAndPriorityRoundTrip() = runTest {
        val course = courses.add("Algebra")
        val a = assignments.add(course.id, "Problem set", monday)
        assignments.update(a.copy(estimateMinutes = 180, priority = Priority.High))
        val stored = assignments.observeOpen().first().single()
        assertEquals(180 to Priority.High, stored.estimateMinutes to stored.priority)
        assertFailsWith<ValidationException> { assignments.update(a.copy(estimateMinutes = 0)) }
    }

    @Test fun examPrepIsKeptThroughEditsAndSplits() = runTest {
        val exam = calendar.add(NewEvent("Quiz", EventKind.Exam, monday, LocalTime(9, 0), LocalTime(10, 0), recurrence = RecurrenceRule(Frequency.Weekly)))
        calendar.setPrep(exam.id, 300, Priority.Medium)

        // Renaming the whole series rewrites the row; the estimate must survive it.
        val first = calendar.observeOccurrences(monday, monday).first().single()
        calendar.update(first, first.toEdit().copy(title = "Weekly quiz"), EditScope.All)
        // Splitting the series copies the estimate to the new part.
        val later = calendar.observeOccurrences(monday.plusDays(14), monday.plusDays(14)).first().single()
        calendar.update(later, later.toEdit().copy(title = "Harder quiz"), EditScope.Following)

        val events = calendar.observeOccurrences(monday, monday.plusDays(21)).first().map { it.event }.distinctBy { it.id }
        assertEquals(2, events.size)
        assertEquals(listOf(300 to Priority.Medium, 300 to Priority.Medium), events.map { it.prepMinutes to it.prepPriority })
        assertFailsWith<ValidationException> { calendar.setPrep(exam.id, -1, Priority.High) }
    }

    @Test fun loggedStudyIsTotalledPerTarget() = runTest {
        val course = courses.add("Algebra")
        val a = assignments.add(course.id, "Problem set", monday)
        study.logStudy(monday, LocalTime(9, 0), 50, StudyFor(course.id, assignmentId = a.id))
        study.logStudy(monday, LocalTime(10, 0), 25, StudyFor(course.id, assignmentId = a.id))
        study.logStudy(monday, null, 40, StudyFor(taskId = "t1"))
        study.logStudy(monday, null, 30, StudyFor(examEventId = "e1", examDate = monday))
        study.logStudy(monday, null, 20, StudyFor(examEventId = "e1", examDate = monday.plusDays(7)))
        study.logStudy(monday, null, 60, StudyFor(course.id)) // general study: no target, not totalled
        study.plan(monday, 45, assignmentId = a.id) // planned, not logged: not totalled

        assertEquals(
            setOf(
                StudyTotal(a.id, null, null, null, 75),
                StudyTotal(null, "t1", null, null, 40),
                StudyTotal(null, null, "e1", monday, 30),
                StudyTotal(null, null, "e1", monday.plusDays(7), 20),
            ),
            study.observeTotals().first().toSet(),
        )
        val logged = study.observeBetween(monday, monday).first()
        assertEquals(7, logged.size)
        assertEquals(setOf("t1"), logged.mapNotNull { it.taskId }.toSet())
    }

    @Test fun aStudySessionIsForOneThingAtMost() = runTest {
        assertFailsWith<ValidationException> { study.logStudy(monday, null, 30, StudyFor(assignmentId = "a", taskId = "t")) }
        assertFailsWith<ValidationException> { study.logStudy(monday, null, 30, StudyFor(examEventId = "e")) }
        assertFailsWith<ValidationException> { study.logStudy(monday, null, 0, StudyFor(taskId = "t")) }
    }

    @Test fun studyPreferencesRoundTrip() = runTest {
        assertEquals(StudyPreferences(), settings.studyPreferences.first())
        val custom = StudyPreferences(
            hours = mapOf(
                DayOfWeek.MONDAY to listOf(StudyWindow(9 * 60, 12 * 60), StudyWindow(14 * 60, 18 * 60)),
                DayOfWeek.SATURDAY to listOf(StudyWindow(20 * 60, 24 * 60)),
            ),
            sessionMinutes = 45,
            minSessionMinutes = 20,
            breakMinutes = 15,
            eventBufferMinutes = 0,
            dailyLimitMinutes = 300,
            itemDailyLimitMinutes = 90,
        )
        settings.setStudyPreferences(custom)
        assertEquals(custom, settings.studyPreferences.first())
        assertFailsWith<ValidationException> { settings.setStudyPreferences(custom.copy(sessionMinutes = 5)) }
    }

    @Test fun storedPreferencesAreReadForgivingly() {
        val d = StudyPreferences()
        assertEquals(d, decodeStudyPreferences(""))
        assertEquals(d.copy(sessionMinutes = 40), decodeStudyPreferences("session=40;min=abc;future=1"))
        assertEquals(d.copy(hours = emptyMap()), decodeStudyPreferences("hours=1@,2@"))
        assertEquals(d, decodeStudyPreferences("hours=9@1-2"), "an unreadable day keeps the default hours")
        assertEquals(d.copy(hours = d.hours), decodeStudyPreferences("session=5"), "an invalid combination falls back to defaults")
    }

    private fun LocalDate.plusDays(n: Int) = LocalDate.fromEpochDays(toEpochDays() + n)
}
