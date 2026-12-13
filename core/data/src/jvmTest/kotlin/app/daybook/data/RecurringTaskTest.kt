package app.daybook.data

import app.daybook.domain.ValidationException
import app.daybook.domain.model.Frequency
import app.daybook.domain.model.Priority
import app.daybook.domain.model.RecurrenceRule
import app.daybook.domain.model.Task
import app.daybook.domain.repository.NewTask
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

/**
 * Recurring tasks: one series row holds the rule; occurrences are task rows, at most
 * one open at a time, never two for the same date. The fake clock reads Saturday
 * 12 December 2026, 10:00 UTC.
 */
class RecurringTaskTest {
    private val clock = FakeClock()
    private val db = inMemoryDatabase()
    private val repo = LocalTaskRepository(db, clock, testDispatchers, TimeZone.UTC)
    private val saturday = LocalDate(2026, 12, 12)
    private val weekly = RecurrenceRule(Frequency.Weekly)

    private suspend fun open() = repo.observeOpen().first()
    private suspend fun completed() = repo.observeCompleted(100).first()
    private suspend fun occurrencesInDb() = db.taskQueries.selectCompleted(100).executeAsList().size + open().size

    @Test fun aNewRepeatingTaskStartsOnTheRulesFirstDate() = runTest {
        val task = repo.add(NewTask("Gym", recurrence = RecurrenceRule(Frequency.Weekly, weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY))))
        assertEquals(LocalDate(2026, 12, 14), task.dueDate)
        val stored = open().single()
        assertEquals(LocalDate(2026, 12, 14), stored.recurrence?.start)
        assertEquals(LocalDate(2026, 12, 14), stored.recurrence?.occurrenceDate)
    }

    @Test fun completingCreatesTheNextOccurrenceWithTheSameContent() = runTest {
        val task = repo.add(NewTask("Review notes", saturday, Priority.Medium, LocalTime(18, 0), "Chapters 1–3", null, 30, weekly))
        repo.addSubtask(task.id, "Algebra")
        val sub = repo.addSubtask(task.id, "History")
        repo.setSubtaskDone(sub.id, true)

        val next = assertNotNull(repo.setCompleted(task.id, true))

        val stored = open().single()
        assertEquals(next, stored.copy(subtasks = next.subtasks))
        assertEquals(LocalDate(2026, 12, 19), stored.dueDate)
        assertEquals(LocalDate(2026, 12, 19), stored.recurrence?.occurrenceDate)
        assertEquals(task.recurrence?.seriesId, stored.recurrence?.seriesId)
        assertEquals(listOf("Review notes", "Chapters 1–3", 30, LocalTime(18, 0), Priority.Medium),
            listOf(stored.title, stored.description, stored.estimateMinutes, stored.dueTime, stored.priority))
        // Subtasks come along unchecked.
        assertEquals(listOf("Algebra" to false, "History" to false), stored.subtasks.map { it.title to it.done })
        assertEquals(listOf(task.id), completed().map { it.id })
    }

    @Test fun completingTwiceNeverCreatesTwoOccurrences() = runTest {
        val task = repo.add(NewTask("Water plants", saturday, recurrence = weekly))
        repo.setCompleted(task.id, true)
        assertNull(repo.setCompleted(task.id, true))
        assertEquals(1, open().size)
        assertEquals(2, occurrencesInDb())
    }

    @Test fun theDatabaseRefusesASecondOccurrenceForTheSameDate() = runTest {
        val task = repo.add(NewTask("Water plants", saturday, recurrence = weekly))
        val copy = task.copy(id = "duplicate")
        assertFailsWith<Exception> { repo.restore(copy) }
        assertEquals(1, open().size)
    }

    @Test fun undoingACompletionRemovesTheUntouchedNextOccurrence() = runTest {
        val task = repo.add(NewTask("Water plants", saturday, recurrence = weekly))
        repo.setCompleted(task.id, true)
        repo.setCompleted(task.id, false)
        assertEquals(listOf(task.id), open().map { it.id })
        assertTrue(completed().isEmpty())
    }

    @Test fun reopeningKeepsANextOccurrenceTheUserAlreadyChanged() = runTest {
        val task = repo.add(NewTask("Water plants", saturday, recurrence = weekly))
        val next = repo.setCompleted(task.id, true)!!
        clock.advance(1.minutes)
        repo.update(next.copy(title = "Water plants and herbs"))
        repo.setCompleted(task.id, false)
        assertEquals(setOf("Water plants", "Water plants and herbs"), open().map { it.title }.toSet())
    }

    @Test fun movingAnOccurrenceDoesNotShiftTheSeries() = runTest {
        val task = repo.add(NewTask("Seminar reading", saturday, recurrence = weekly))
        repo.setDueDate(task.id, LocalDate(2026, 12, 16)) // done mid-week this time
        val next = repo.setCompleted(task.id, true)!!
        assertEquals(LocalDate(2026, 12, 19), next.dueDate) // back on Saturday
    }

    @Test fun completingLateSchedulesFromTodayWithoutABacklog() = runTest {
        val task = repo.add(NewTask("Vitamins", LocalDate(2026, 12, 8), recurrence = RecurrenceRule(Frequency.Daily)))
        val next = repo.setCompleted(task.id, true)!!
        assertEquals(saturday, next.dueDate)
        assertEquals(1, open().size)
    }

    @Test fun skippingReplacesTheOccurrenceWithTheNextOne() = runTest {
        val task = repo.add(NewTask("Laundry", saturday, recurrence = weekly))
        val next = repo.skipOccurrence(task.id)!!
        assertEquals(LocalDate(2026, 12, 19), next.dueDate)
        assertEquals(listOf(next.id), open().map { it.id })
        assertTrue(completed().isEmpty()) // skipped, not done
    }

    @Test fun deletingTheOpenOccurrenceEndsTheSeriesAndRestoreResumesIt() = runTest {
        val task = repo.add(NewTask("Laundry", saturday, recurrence = weekly))
        val deleted = repo.delete(task.id)!!
        assertTrue(open().isEmpty())

        repo.restore(deleted)
        val next = repo.setCompleted(task.id, true)
        assertEquals(LocalDate(2026, 12, 19), next?.dueDate)
    }

    @Test fun aSeriesStopsAfterItsLastDate() = runTest {
        val task = repo.add(NewTask("Revision", saturday, recurrence = RecurrenceRule(Frequency.Weekly, until = LocalDate(2026, 12, 19))))
        val second = repo.setCompleted(task.id, true)!!
        assertNull(repo.setCompleted(second.id, true))
        assertTrue(open().isEmpty())
    }

    @Test fun makingATaskRepeatAndStopping() = runTest {
        val task = repo.add(NewTask("Call home", LocalDate(2026, 12, 13)))
        repo.setRecurrence(task.id, RecurrenceRule(Frequency.Weekly, weekdays = setOf(DayOfWeek.WEDNESDAY)))
        val repeating = open().single()
        assertEquals(LocalDate(2026, 12, 16), repeating.dueDate) // moved to the first Wednesday
        assertNotNull(repeating.recurrence)

        repo.setRecurrence(task.id, null)
        val plain = open().single()
        assertNull(plain.recurrence)
        assertEquals(LocalDate(2026, 12, 16), plain.dueDate)
        assertNull(repo.setCompleted(task.id, true)) // nothing follows
    }

    @Test fun changingTheRuleStartsANewSeries() = runTest {
        val task = repo.add(NewTask("Gym", saturday, recurrence = weekly))
        repo.setCompleted(task.id, true)
        val current = open().single()
        repo.setRecurrence(current.id, RecurrenceRule(Frequency.Daily))
        val changed = open().single()
        assertTrue(changed.recurrence!!.seriesId != task.recurrence!!.seriesId)
        // The finished occurrence keeps its original rule.
        assertEquals(weekly, completed().single().recurrence?.rule)
    }

    @Test fun aRuleThatHasEndedIsRejected() = runTest {
        assertFailsWith<ValidationException> {
            repo.add(NewTask("Old", saturday, recurrence = RecurrenceRule(Frequency.Daily, until = LocalDate(2026, 12, 1))))
        }
        assertTrue(open().isEmpty())
    }

    @Test fun aWeekOfDailyCompletionsLeavesExactlyOneOpenOccurrence() = runTest {
        var current: Task = repo.add(NewTask("Stretch", saturday, recurrence = RecurrenceRule(Frequency.Daily)))
        repeat(7) {
            current = repo.setCompleted(current.id, true)!!
            clock.advance(1.days)
        }
        assertEquals(1, open().size)
        assertEquals(7, completed().size)
        assertEquals(LocalDate(2026, 12, 19), open().single().dueDate)
        assertEquals(8, completed().map { it.recurrence?.occurrenceDate }.toSet().size + open().size)
    }
}
