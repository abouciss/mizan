package app.daybook.domain.planning

import app.daybook.domain.expandOccurrences
import app.daybook.domain.model.Assignment
import app.daybook.domain.model.CalendarEvent
import app.daybook.domain.model.EventKind
import app.daybook.domain.model.Priority
import app.daybook.domain.model.StudySession
import app.daybook.domain.model.StudyTotal
import app.daybook.domain.model.Task
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class PlanningSourcesTest {
    private val mon = LocalDate(2026, 12, 14)
    private val now = LocalDateTime(mon, LocalTime(12, 0))
    private val t0 = Instant.fromEpochMilliseconds(0)
    private val zone = TimeZone.of("Europe/London")

    private fun task(id: String, due: LocalDate?, estimate: Int?, completed: Boolean = false, time: LocalTime? = null) =
        Task(id, id, due, if (completed) t0 else null, t0, Priority.Low, dueTime = time, estimateMinutes = estimate, courseId = "c")

    private fun event(id: String, kind: EventKind, date: LocalDate, start: LocalTime?, end: LocalTime?, prep: Int? = null) =
        CalendarEvent(id, id, kind, date, start, end, if (start != null) zone else null, createdAt = t0, prepMinutes = prep)

    private fun input(
        tasks: List<Task> = emptyList(),
        assignments: List<Assignment> = emptyList(),
        events: List<CalendarEvent> = emptyList(),
        sessions: List<StudySession> = emptyList(),
        totals: List<StudyTotal> = emptyList(),
    ) = buildPlanningInput(
        now, tasks, assignments,
        expandOccurrences(events, emptyList(), mon.minusDays(1), mon.plusDays(30), zone),
        sessions, totals, StudyPreferences(),
    )

    @Test
    fun onlyEstimatedOpenTasksWithADueDateArePlanned() {
        val i = input(
            tasks = listOf(
                task("planned", mon.plusDays(2), 90, time = LocalTime(17, 0)),
                task("noEstimate", mon.plusDays(2), null),
                task("noDate", null, 60),
                task("done", mon.plusDays(2), 60, completed = true),
            ),
        )
        val item = i.items.single()
        assertEquals("task:planned", item.id)
        assertEquals(LocalDateTime(mon.plusDays(2), LocalTime(17, 0)), item.deadline)
        assertEquals(WorkKind.Task to Priority.Low, item.kind to item.priority)
    }

    @Test
    fun assignmentsAreAlwaysIncludedAndDueByTheEndOfTheirDay() {
        val open = Assignment("a1", "c", "Essay", mon.plusDays(3), null, null, null, t0, estimateMinutes = null, priority = Priority.High)
        val submitted = open.copy(id = "a2", submittedAt = t0)
        val item = input(assignments = listOf(open, submitted)).items.single()
        assertEquals("assignment:a1", item.id)
        assertEquals(null, item.estimateMinutes)
        assertEquals(LocalDateTime(mon.plusDays(4), LocalTime(0, 0)), item.deadline)
    }

    @Test
    fun upcomingExamsAreItemsAndEveryTimedEventIsBusy() {
        val i = input(
            events = listOf(
                event("midterm", EventKind.Exam, mon.plusDays(5), LocalTime(9, 0), LocalTime(11, 0), prep = 600),
                event("past", EventKind.Exam, mon, LocalTime(9, 0), LocalTime(10, 0), prep = 60),
                event("oral", EventKind.Exam, mon.plusDays(7), null, null, prep = 120),
                event("lecture", EventKind.Class, mon.plusDays(1), LocalTime(14, 0), LocalTime(15, 0)),
                event("birthday", EventKind.Appointment, mon.plusDays(1), null, null),
            ),
        )
        assertEquals(listOf("exam:midterm:${mon.plusDays(5)}", "exam:oral:${mon.plusDays(7)}"), i.items.map { it.id })
        assertEquals(LocalDateTime(mon.plusDays(5), LocalTime(9, 0)), i.items[0].deadline)
        assertEquals(LocalDateTime(mon.plusDays(7), LocalTime(0, 0)), i.items[1].deadline, "all-day: before the day starts")
        assertEquals(Priority.High, i.items[0].priority)
        assertEquals(setOf("midterm", "past", "lecture"), i.busy.map { it.title }.toSet())
    }

    @Test
    fun loggedStudyCountsTowardItsTargetAndTheDay() {
        val essay = Assignment("a1", "c", "Essay", mon.plusDays(3), null, null, null, t0, estimateMinutes = 240)
        val logged = StudySession("s1", "c", "a1", mon, LocalTime(9, 0), 60, 45, null, t0)
        val fixed = StudySession("s2", "c", null, mon.plusDays(1), LocalTime(16, 0), 90, null, null, t0)
        val i = input(
            assignments = listOf(essay),
            sessions = listOf(logged, fixed),
            totals = listOf(StudyTotal("a1", null, null, null, 45), StudyTotal(null, "other", null, null, 30)),
        )
        assertEquals(45, i.items.single().doneMinutes)
        assertEquals(195, i.items.single().remainingMinutes)
        assertEquals(mapOf(mon to 45), i.studiedMinutes)
        assertEquals(
            listOf(
                BusyTime(LocalDateTime(mon, LocalTime(9, 0)), LocalDateTime(mon, LocalTime(9, 45)), "Study"),
                BusyTime(LocalDateTime(mon.plusDays(1), LocalTime(16, 0)), LocalDateTime(mon.plusDays(1), LocalTime(17, 30)), "Study"),
            ),
            i.busy,
        )
    }

    @Test
    fun itemIdsRoundTripToTheirSource() {
        val sources = listOf(WorkSource.OfTask("t1"), WorkSource.OfAssignment("a1"), WorkSource.OfExam("e1", mon))
        sources.forEach { assertEquals(it, workSource(it.itemId())) }
        assertEquals(null, workSource("exam:e1"))
        assertEquals(null, workSource("course:c1"))
    }

    private fun LocalDate.plusDays(n: Int) = LocalDate.fromEpochDays(toEpochDays() + n)
    private fun LocalDate.minusDays(n: Int) = plusDays(-n)
}

class StudyHoursTest {
    @Test
    fun studyHoursAreReadAndWrittenBack() {
        val windows = parseStudyWindows("14:00-18:00, 9am–12pm")!!
        assertEquals(listOf(StudyWindow(9 * 60, 12 * 60), StudyWindow(14 * 60, 18 * 60)), windows)
        assertEquals("09:00–12:00, 14:00–18:00", formatStudyWindows(windows))
        assertEquals(windows, parseStudyWindows(formatStudyWindows(windows)))
    }

    @Test
    fun midnightEndsTheDay() {
        assertEquals(listOf(StudyWindow(20 * 60, 24 * 60)), parseStudyWindows("20:00–00:00"))
        assertEquals(listOf(StudyWindow(20 * 60, 24 * 60)), parseStudyWindows("20:00 to 24:00"))
        assertEquals("20:00–00:00", formatStudyWindows(listOf(StudyWindow(20 * 60, 24 * 60))))
    }

    @Test
    fun emptyMeansNoStudyAndNonsenseIsRejected() {
        assertEquals(emptyList(), parseStudyWindows("  "))
        assertEquals(emptyList(), parseStudyWindows("none"))
        assertEquals(null, parseStudyWindows("12:00–09:00"))
        assertEquals(null, parseStudyWindows("morning"))
        assertEquals(null, parseStudyWindows("09:00–12:00, lunch"))
    }
}
