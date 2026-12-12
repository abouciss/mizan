package app.daybook.domain

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class TaskGroupingTest {
    private val today = LocalDate(2026, 12, 12)

    private fun task(id: String, due: LocalDate?, created: Long = 0, done: Boolean = false) = Task(
        id = id,
        title = id,
        dueDate = due,
        completedAt = if (done) Instant.fromEpochMilliseconds(1) else null,
        createdAt = Instant.fromEpochMilliseconds(created),
    )

    @Test fun groupsInDisplayOrderAndDropsEmptyGroups() {
        val groups = groupOpenTasks(
            listOf(
                task("none", null),
                task("later", LocalDate(2026, 12, 20)),
                task("today", today),
                task("late", LocalDate(2026, 12, 1)),
            ),
            today,
        )
        assertEquals(
            listOf(TaskGroup.Overdue, TaskGroup.Today, TaskGroup.Upcoming, TaskGroup.NoDate),
            groups.map { it.first },
        )
        assertEquals(listOf("late"), groups.first().second.map { it.id })
    }

    @Test fun ordersByDueDateThenCreation() {
        val groups = groupOpenTasks(
            listOf(
                task("b", LocalDate(2026, 12, 14), created = 2),
                task("c", LocalDate(2026, 12, 13), created = 3),
                task("a", LocalDate(2026, 12, 14), created = 1),
            ),
            today,
        )
        assertEquals(listOf("c", "a", "b"), groups.single().second.map { it.id })
    }

    @Test fun completedTasksAreExcluded() {
        assertEquals(emptyList(), groupOpenTasks(listOf(task("x", today, done = true)), today))
    }

    @Test fun dayChangeMovesTodayToOverdue() {
        val t = task("t", today)
        assertEquals(TaskGroup.Today, t.groupOn(today))
        assertEquals(TaskGroup.Overdue, t.groupOn(LocalDate(2026, 12, 13)))
    }

    @Test fun titlesAreNormalised() {
        assertEquals("Read chapter 4", normalizeTitle("  Read \t chapter   4 "))
        assertEquals(null, normalizeTitle("   "))
    }
}
