package app.daybook.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import app.daybook.data.db.DaybookDatabase
import app.daybook.domain.model.EventKind
import app.daybook.domain.model.Frequency
import app.daybook.domain.model.Priority
import app.daybook.domain.model.StudyTotal
import app.daybook.domain.model.RecurrenceRule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Upgrading a database created by the first release keeps its tasks and makes the
 * new tables usable. (The build's verifySqlDelightMigration task separately checks
 * that the migrated schema matches the current .sq files exactly.)
 */
class MigrationTest {
    @Test fun version1DatabaseUpgradesWithDataIntact() = runTest {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties().apply { put("foreign_keys", "true") })
        // The version 1 schema, as shipped.
        driver.execute(null, "CREATE TABLE task (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, due_date TEXT, completed_at INTEGER, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL)", 0)
        driver.execute(null, "CREATE INDEX task_open ON task(completed_at, due_date)", 0)
        driver.execute(null, "CREATE TABLE setting (key TEXT NOT NULL PRIMARY KEY, value TEXT NOT NULL)", 0)
        driver.execute(null, "INSERT INTO task VALUES ('t1', 'Essay', '2026-12-18', NULL, 1, 1)", 0)

        DaybookDatabase.Schema.migrate(driver, oldVersion = 1, newVersion = 4)
        // A version 4 event: weekly, of the old generic kind, with no zone.
        driver.execute(
            null,
            "INSERT INTO calendar_event(id, title, kind, course_id, date, start_minute, end_minute, location, repeat_weekly, repeat_until, created_at, updated_at) " +
                "VALUES ('e1', 'Choir', 'Event', NULL, '2026-12-14', 1140, 1260, 'Hall', 1, '2027-01-31', 1, 1)",
            0,
        )
        DaybookDatabase.Schema.migrate(driver, oldVersion = 4, newVersion = 5)
        // Version 5 coursework and study, from before the planner existed.
        driver.execute(null, "INSERT INTO course(id, name, code, instructor, archived, created_at, updated_at) VALUES ('c0', 'History', NULL, NULL, 0, 1, 1)", 0)
        driver.execute(null, "INSERT INTO assignment(id, course_id, title, due_date, due_time, notes, submitted_at, created_at, updated_at) VALUES ('a0', 'c0', 'Essay', '2026-12-18', NULL, NULL, NULL, 1, 1)", 0)
        driver.execute(null, "INSERT INTO study_session(id, course_id, assignment_id, date, start_minute, planned_minutes, logged_minutes, notes, created_at, updated_at) VALUES ('s0', 'c0', 'a0', '2026-12-12', 600, 60, 45, NULL, 1, 1)", 0)
        DaybookDatabase.Schema.migrate(driver, oldVersion = 5, newVersion = DaybookDatabase.Schema.version)

        val db = DaybookDatabase(driver)
        val tasks = LocalTaskRepository(db, FakeClock(), testDispatchers, TimeZone.UTC)
        val migrated = tasks.observeOpen().first().single()
        assertEquals("Essay" to LocalDate(2026, 12, 18), migrated.title to migrated.dueDate)
        assertEquals(Priority.None, migrated.priority) // column added in version 3, defaulted
        assertEquals(null to null, migrated.dueTime to migrated.recurrence) // columns added in version 4
        tasks.addSubtask(migrated.id, "Outline") // table added in version 4

        val course = LocalCourseRepository(db, FakeClock(), testDispatchers).add("Algebra")
        val assignments = LocalAssignmentRepository(db, FakeClock(), testDispatchers)
        assignments.add(course.id, "Problem set", LocalDate(2026, 12, 14))
        val essay = assignments.observeOpen().first().single { it.id == "a0" }
        assertEquals(null to Priority.None, essay.estimateMinutes to essay.priority) // columns added in version 6
        val studied = LocalStudySessionRepository(db, FakeClock(), testDispatchers).observeTotals().first()
        assertEquals(listOf(StudyTotal("a0", null, null, null, 45)), studied) // logged before version 6, still counted

        val choir = LocalCalendarRepository(db, FakeClock(), testDispatchers, TimeZone.UTC)
            .observeOccurrences(LocalDate(2026, 12, 14), LocalDate(2026, 12, 27)).first()
        assertEquals(listOf(14, 21), choir.map { it.date.day }) // still weekly
        val event = choir.first().event
        assertEquals(EventKind.Appointment, event.kind)
        assertEquals(RecurrenceRule(Frequency.Weekly, until = LocalDate(2027, 1, 31)), event.recurrence)
        assertEquals(null to LocalTime(19, 0), event.timeZone to event.start) // floats, as before
        assertEquals("Hall", event.location)
        assertEquals(null to Priority.High, event.prepMinutes to event.prepPriority) // columns added in version 6
        assertEquals(emptyList(), migrated.tags) // column added in version 8
        val grades = LocalGradeRepository(db, FakeClock(), testDispatchers) // table added in version 8
        grades.add(course.id, app.daybook.domain.repository.GradeInput("Quiz", 8.0, 10.0, 10.0, null, LocalDate(2026, 12, 1)))
        assertEquals(1, grades.observeForCourse(course.id).first().size)
        assertEquals(8L, DaybookDatabase.Schema.version)
    }
}
