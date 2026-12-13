package app.daybook.data

import app.daybook.domain.ValidationException
import app.daybook.domain.model.Priority
import app.daybook.domain.repository.NewTask
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/** Every task field and subtask operation, through the real schema. */
class TaskPersistenceTest {
    private val clock = FakeClock()
    private val db = inMemoryDatabase()
    private val repo = LocalTaskRepository(db, clock, testDispatchers, TimeZone.UTC)
    private val courses = LocalCourseRepository(db, clock, testDispatchers)
    private val friday = LocalDate(2026, 12, 18)

    private suspend fun open() = repo.observeOpen().first()

    @Test fun everyFieldIsStoredAndReadBack() = runTest {
        val course = courses.add("Linear Algebra")
        val added = repo.add(
            NewTask(
                title = "Problem set",
                dueDate = friday,
                priority = Priority.High,
                dueTime = LocalTime(17, 0),
                description = "  Exercises 3–7  ",
                courseId = course.id,
                estimateMinutes = 90,
            ),
        )
        val stored = open().single()
        assertEquals(added, stored)
        assertEquals("Exercises 3–7", stored.description)
        assertEquals(LocalTime(17, 0), stored.dueTime)
        assertEquals(90, stored.estimateMinutes)
        assertEquals(course.id, stored.courseId)
        assertEquals(stored.createdAt, stored.updatedAt)
    }

    @Test fun editsArePersistedAndMarkTheTaskModified() = runTest {
        val task = repo.add(NewTask("Draft", friday))
        clock.advance(5.minutes)
        repo.update(task.copy(title = "Final draft", description = "", dueTime = LocalTime(9, 0), estimateMinutes = 30, priority = Priority.Low))

        val stored = open().single()
        assertEquals("Final draft", stored.title)
        assertNull(stored.description) // blank notes are no notes
        assertEquals(LocalTime(9, 0), stored.dueTime)
        assertEquals(30, stored.estimateMinutes)
        assertEquals(Priority.Low, stored.priority)
        assertEquals(task.createdAt, stored.createdAt)
        assertEquals(task.createdAt + 5.minutes, stored.updatedAt)
    }

    @Test fun invalidFieldsAreRejected() = runTest {
        assertFailsWith<ValidationException> { repo.add(NewTask("Call", dueTime = LocalTime(9, 0))) }
        assertFailsWith<ValidationException> { repo.add(NewTask("Read", estimateMinutes = 0)) }
        val task = repo.add(NewTask("Read"))
        assertFailsWith<ValidationException> { repo.update(task.copy(estimateMinutes = 25 * 60)) }
        assertFailsWith<ValidationException> { repo.update(task.copy(title = " ")) }
        assertEquals(task, open().single())
    }

    @Test fun clearingTheDateClearsTheTime() = runTest {
        val task = repo.add(NewTask("Call", friday, dueTime = LocalTime(9, 0)))
        repo.setDueDate(task.id, null)
        assertEquals(null to null, open().single().let { it.dueDate to it.dueTime })
    }

    @Test fun deletingACourseKeepsItsTasks() = runTest {
        val course = courses.add("Physics")
        repo.add(NewTask("Lab report", courseId = course.id))
        courses.delete(course.id)
        assertNull(open().single().courseId)
    }

    @Test fun completionIsPersistedWithItsTime() = runTest {
        val task = repo.add(NewTask("Essay"))
        clock.advance(1.minutes)
        repo.setCompleted(task.id, true)
        val done = repo.observeCompleted(10).first().single()
        assertEquals(clock.now, done.completedAt)
        assertTrue(open().isEmpty())
    }

    @Test fun subtasksKeepTheirOrderAndState() = runTest {
        val task = repo.add(NewTask("Essay"))
        val outline = repo.addSubtask(task.id, "Outline")
        repo.addSubtask(task.id, "Draft")
        repo.addSubtask(task.id, "  Proofread ")
        repo.setSubtaskDone(outline.id, true)
        repo.renameSubtask(outline.id, "Outline v2")

        val subtasks = open().single().subtasks
        assertEquals(listOf("Outline v2", "Draft", "Proofread"), subtasks.map { it.title })
        assertEquals(listOf(true, false, false), subtasks.map { it.done })
        assertEquals(1, open().single().subtasksDone)
        assertFailsWith<ValidationException> { repo.addSubtask(task.id, "  ") }
    }

    @Test fun subtaskChangesCountAsModifyingTheTask() = runTest {
        val task = repo.add(NewTask("Essay"))
        clock.advance(1.minutes)
        val sub = repo.addSubtask(task.id, "Outline")
        assertEquals(task.createdAt + 1.minutes, open().single().updatedAt)
        clock.advance(1.minutes)
        repo.setSubtaskDone(sub.id, true)
        assertEquals(task.createdAt + 2.minutes, open().single().updatedAt)
    }

    @Test fun deletedSubtaskCanBeRestored() = runTest {
        val task = repo.add(NewTask("Essay"))
        val sub = repo.addSubtask(task.id, "Outline")
        val deleted = repo.deleteSubtask(sub.id)!!
        assertTrue(open().single().subtasks.isEmpty())
        repo.restoreSubtask(deleted)
        assertEquals(listOf(sub), open().single().subtasks)
    }

    @Test fun deletingATaskDeletesItsSubtasksAndRestoreBringsThemBack() = runTest {
        val task = repo.add(NewTask("Essay", friday))
        repo.addSubtask(task.id, "Outline")
        repo.addSubtask(task.id, "Draft")
        val before = open().single()

        val deleted = repo.delete(task.id)!!
        assertEquals(0L, db.subtaskQueries.selectAll().executeAsList().size.toLong())
        repo.restore(deleted)
        assertEquals(before, open().single())
        assertNotEquals(0, open().single().subtasks.size)
    }
}
