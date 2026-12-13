package app.daybook.data

import app.daybook.domain.ValidationException
import app.daybook.domain.model.Priority
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import app.daybook.domain.repository.add
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes

class LocalTaskRepositoryTest {
    private val clock = FakeClock()
    private val repo = LocalTaskRepository(inMemoryDatabase(), clock, AppDispatchers(UnconfinedTestDispatcher()), TimeZone.UTC)

    @Test fun addedTasksComeBackOrderedByDueDateWithUndatedLast() = runTest {
        repo.add("No date", null)
        clock.advance(1.minutes)
        repo.add("Later", LocalDate(2026, 12, 20))
        repo.add("Sooner", LocalDate(2026, 12, 13))

        assertEquals(listOf("Sooner", "Later", "No date"), repo.observeOpen().first().map { it.title })
    }

    @Test fun titlesAreNormalisedAndBlankIsRejected() = runTest {
        assertEquals("Read it", repo.add("  Read   it ", null).title)
        assertFailsWith<ValidationException> { repo.add("   ", null) }
    }

    @Test fun completingMovesTaskOutOfOpenAndBack() = runTest {
        val task = repo.add("Essay", null)
        repo.setCompleted(task.id, true)

        assertEquals(emptyList(), repo.observeOpen().first())
        assertEquals(1L, repo.observeCompletedCount().first())
        assertNotNull(repo.observeCompleted(10).first().single().completedAt)

        repo.setCompleted(task.id, false)
        assertEquals(listOf("Essay"), repo.observeOpen().first().map { it.title })
    }

    @Test fun deleteReturnsTheTaskAndRestorePutsItBackUnchanged() = runTest {
        val task = repo.add("Lab report", LocalDate(2026, 12, 18))
        val deleted = repo.delete(task.id)

        assertEquals(task, deleted)
        assertEquals(emptyList(), repo.observeOpen().first())
        assertNull(repo.delete(task.id))

        repo.restore(deleted!!)
        assertEquals(listOf(task), repo.observeOpen().first())
    }

    @Test fun updateChangesTitleAndDate() = runTest {
        val task = repo.add("Draft", null)
        repo.update(task.copy(title = "Final draft", dueDate = LocalDate(2026, 12, 14)))
        val updated = repo.observeOpen().first().single()
        assertEquals("Final draft", updated.title)
        assertEquals(LocalDate(2026, 12, 14), updated.dueDate)

        repo.setDueDate(task.id, null)
        assertNull(repo.observeOpen().first().single().dueDate)
    }

    @Test fun priorityIsStoredAndOrdersSameDayTasks() = runTest {
        val day = LocalDate(2026, 12, 14)
        val low = repo.add("Low", day, Priority.Low)
        clock.advance(1.minutes)
        repo.add("High", day, Priority.High)
        assertEquals(listOf("High", "Low"), repo.observeOpen().first().map { it.title })

        repo.setPriority(low.id, Priority.High)
        clock.advance(1.minutes)
        // Same priority now: creation order decides.
        assertEquals(listOf("Low", "High"), repo.observeOpen().first().map { it.title })
        assertEquals(Priority.High, repo.observeOpen().first().first().priority)
    }

    @Test fun completedSinceOnlyReturnsRecentCompletions() = runTest {
        val old = repo.add("Yesterday's", null)
        repo.setCompleted(old.id, true)
        clock.advance(1.minutes)
        val startOfToday = clock.now
        val recent = repo.add("Today's", null)
        repo.setCompleted(recent.id, true)

        assertEquals(listOf("Today's"), repo.observeCompletedSince(startOfToday).first().map { it.title })
    }
}
