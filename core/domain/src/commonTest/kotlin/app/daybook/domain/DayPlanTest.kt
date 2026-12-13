package app.daybook.domain

import app.daybook.domain.model.Assignment
import app.daybook.domain.model.CalendarEvent
import app.daybook.domain.model.EventKind
import app.daybook.domain.model.EventOccurrence
import app.daybook.domain.model.Priority
import app.daybook.domain.model.Task
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

class DayPlanTest {
    private val today = LocalDate(2026, 12, 12)
    private var now = LocalDateTime(today, LocalTime(10, 0))
    private val t0 = Instant.fromEpochMilliseconds(0)
    private val done = Instant.fromEpochMilliseconds(1)

    private fun task(title: String, due: LocalDate?, priority: Priority = Priority.None, completed: Boolean = false, time: LocalTime? = null) =
        Task(title, title, due, if (completed) done else null, t0, priority, dueTime = time)

    private fun assignment(title: String, due: LocalDate, time: LocalTime? = null, submitted: Boolean = false) =
        Assignment(title, "c1", title, due, time, null, if (submitted) done else null, t0)

    private fun plan(
        open: List<Task> = emptyList(),
        completedToday: List<Task> = emptyList(),
        openAssignments: List<Assignment> = emptyList(),
        submittedToday: List<Assignment> = emptyList(),
        occurrences: List<EventOccurrence> = emptyList(),
    ) = planDay(now, open, completedToday, openAssignments, submittedToday, mapOf("c1" to "Algebra"), occurrences)

    private val List<Deadline>.titles get() = map { it.title }

    @Test fun sortsDeadlinesIntoOverdueTodayAndUpcoming() {
        val p = plan(
            open = listOf(
                task("undated", null),
                task("late", LocalDate(2026, 12, 10)),
                task("today", today),
                task("in a week", LocalDate(2026, 12, 19)),
                task("in eight days", LocalDate(2026, 12, 20)),
            ),
            openAssignments = listOf(assignment("essay", LocalDate(2026, 12, 11))),
        )
        assertEquals(listOf("late", "essay"), p.overdue.titles)
        assertEquals(listOf("today"), p.dueToday.titles)
        assertEquals(listOf("in a week"), p.upcoming.titles)
        assertEquals(1, p.laterCount)
        assertEquals("Algebra", (p.overdue[1] as Deadline.OfAssignment).courseName)
    }

    @Test fun todayIsOrderedByTimeThenPriorityWithFinishedWorkLast() {
        val p = plan(
            open = listOf(task("low", today, Priority.Low), task("high", today, Priority.High)),
            openAssignments = listOf(assignment("lab 11:00", today, LocalTime(11, 0))),
            completedToday = listOf(task("finished", today, completed = true)),
        )
        // Timed deadlines first; untimed ones count as end of day.
        assertEquals(listOf("lab 11:00", "high", "low", "finished"), p.dueToday.titles)
    }

    @Test fun progressCountsWhatWasDueByTodayAndStillOpenThisMorning() {
        val p = plan(
            open = listOf(task("open today", today), task("still late", LocalDate(2026, 12, 1))),
            completedToday = listOf(
                task("done today", today, completed = true),
                task("caught up", LocalDate(2026, 12, 5), completed = true),
                task("done early", LocalDate(2026, 12, 20), completed = true), // not today's work
                task("undated", null, completed = true), // not today's work
            ),
            submittedToday = listOf(assignment("submitted", today, submitted = true)),
        )
        assertEquals(DayProgress(done = 3, total = 5), p.progress)
        assertEquals(listOf("open today", "done today", "caught up", "submitted").sorted(), p.dueToday.titles.sorted())
    }

    @Test fun aTimedDeadlineMovesToOverdueOnceItsTimePasses() {
        val p = plan(open = listOf(task("lecture prep 9:00", today, time = LocalTime(9, 0)), task("lab 17:00", today, time = LocalTime(17, 0))))
        assertEquals(listOf("lecture prep 9:00"), p.overdue.titles)
        assertEquals(listOf("lab 17:00"), p.dueToday.titles)
        // Still part of today's work for progress.
        assertEquals(DayProgress(0, 2), p.progress)
    }

    @Test fun nothingAtAllIsEmptyWithZeroProgress() {
        val p = plan(open = listOf(task("someday", null)))
        assertTrue(p.isEmpty)
        assertEquals(DayProgress(0, 0), p.progress)
    }

    @Test fun eventsSplitIntoTodayAndTheWeekAhead() {
        val lecture = CalendarEvent("e", "Lecture", EventKind.Class, today, LocalTime(9, 0), LocalTime(11, 0), TimeZone.UTC, "c1", createdAt = t0)
        val p = plan(
            occurrences = listOf(
                lecture.occurrenceOn(today, null, TimeZone.UTC),
                lecture.occurrenceOn(LocalDate(2026, 12, 19), null, TimeZone.UTC),
                lecture.occurrenceOn(LocalDate(2026, 12, 20), null, TimeZone.UTC), // past the horizon
            ),
        )
        assertEquals(listOf(today), p.schedule.map { it.date })
        assertEquals(listOf(LocalDate(2026, 12, 19)), p.upcomingEvents.map { it.date })
    }

    @Test fun eventTimingRelativeToNow() {
        val lecture = CalendarEvent("e", "Lecture", EventKind.Class, today, LocalTime(9, 0), LocalTime(11, 0), TimeZone.UTC, createdAt = t0)
        val o = lecture.occurrenceOn(today, null, TimeZone.UTC)
        assertEquals(EventTiming.Later, o.timingAt(LocalDateTime(today, LocalTime(8, 59))))
        assertEquals(EventTiming.Now, o.timingAt(LocalDateTime(today, LocalTime(9, 0))))
        assertEquals(EventTiming.Now, o.timingAt(LocalDateTime(today, LocalTime(10, 59))))
        assertEquals(EventTiming.Past, o.timingAt(LocalDateTime(today, LocalTime(11, 0))))
        val allDay = lecture.copy(start = null, end = null, timeZone = null).occurrenceOn(today, null, TimeZone.UTC)
        assertEquals(EventTiming.Now, allDay.timingAt(LocalDateTime(today, LocalTime(23, 0))))
    }
}
