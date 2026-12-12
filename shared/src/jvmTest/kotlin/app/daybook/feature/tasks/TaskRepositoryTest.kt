package app.daybook.feature.tasks

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes

class TaskRepositoryTest {
    private val clock = FakeClock()
    private val repo = repository(inMemoryDatabase(), clock, UnconfinedTestDispatcher())

    @Test fun addedTasksComeBackOrderedByDueDateWithUndatedLast() = runTest {
        repo.add("No date", null)
        clock.advance(1.minutes)
        repo.add("Later", LocalDate(2026, 12, 20))
        repo.add("Sooner", LocalDate(2026, 12, 13))

        assertEquals(listOf("Sooner", "Later", "No date"), repo.observeOpen().first().map { it.title })
    }

    @Test fun titlesAreNormalisedAndBlankIsRejected() = runTest {
        assertEquals("Read it", repo.add("  Read   it ", null).title)
        assertFailsWith<IllegalArgumentException> { repo.add("   ", null) }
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
        repo.update(task.id, "Final draft", LocalDate(2026, 12, 14))
        val updated = repo.observeOpen().first().single()
        assertEquals("Final draft", updated.title)
        assertEquals(LocalDate(2026, 12, 14), updated.dueDate)

        repo.setDueDate(task.id, null)
        assertNull(repo.observeOpen().first().single().dueDate)
    }
}
