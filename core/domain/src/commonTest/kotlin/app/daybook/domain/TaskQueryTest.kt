package app.daybook.domain

import app.daybook.domain.model.Priority
import app.daybook.domain.model.Task
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class TaskQueryTest {
    private val today = LocalDate(2026, 12, 12)
    private val now = LocalDateTime(today, LocalTime(10, 0))

    private fun task(
        id: String,
        due: LocalDate? = null,
        time: LocalTime? = null,
        priority: Priority = Priority.None,
        course: String? = null,
        created: Long = 0,
        completedAt: Long? = null,
    ) = Task(
        id = id,
        title = id,
        dueDate = due,
        completedAt = completedAt?.let(Instant::fromEpochMilliseconds),
        createdAt = Instant.fromEpochMilliseconds(created),
        priority = priority,
        dueTime = time,
        courseId = course,
    )

    private val List<TaskSection>.titles get() = map { it.title }
    private val List<TaskSection>.ids get() = map { section -> section.tasks.map { it.id } }

    // Deadlines

    @Test fun untimedDeadlineIsOverdueOnlyOnceItsDayIsOver() {
        assertFalse(isOverdue(today, null, LocalDateTime(today, LocalTime(23, 59))))
        assertTrue(isOverdue(today, null, LocalDateTime(LocalDate(2026, 12, 13), LocalTime(0, 0))))
    }

    @Test fun timedDeadlineIsOverdueFromTheNextMinute() {
        assertFalse(isOverdue(today, LocalTime(10, 0), LocalDateTime(today, LocalTime(10, 0))))
        assertTrue(isOverdue(today, LocalTime(10, 0), LocalDateTime(today, LocalTime(10, 1))))
        assertFalse(isOverdue(LocalDate(2026, 12, 13), LocalTime(8, 0), now))
    }

    @Test fun completedTasksAreNeverOverdue() {
        assertFalse(task("t", LocalDate(2026, 12, 1), completedAt = 1).isOverdueAt(now))
    }

    @Test fun groupsTakeTheTimeIntoAccount() {
        assertEquals(TaskGroup.Overdue, task("t", today, LocalTime(9, 0)).groupAt(now))
        assertEquals(TaskGroup.Today, task("t", today, LocalTime(11, 0)).groupAt(now))
        assertEquals(TaskGroup.Today, task("t", today).groupAt(now))
        assertEquals(TaskGroup.Upcoming, task("t", LocalDate(2026, 12, 13)).groupAt(now))
        assertEquals(TaskGroup.NoDate, task("t").groupAt(now))
        // Midnight passes: today's task becomes overdue.
        assertEquals(TaskGroup.Overdue, task("t", today).groupAt(LocalDateTime(LocalDate(2026, 12, 13), LocalTime(0, 0))))
    }

    @Test fun deadlineOrderIsDateThenTimeThenPriorityThenAge() {
        val sorted = listOf(
            task("undated"),
            task("today-untimed-high", today, priority = Priority.High),
            task("today-14", today, LocalTime(14, 0)),
            task("today-untimed-old", today, created = 1),
            task("today-9", today, LocalTime(9, 0)),
            task("tomorrow", LocalDate(2026, 12, 13)),
            task("today-untimed-new", today, created = 2),
        ).sortedWith(ByDeadline).map { it.id }
        assertEquals(
            listOf("today-9", "today-14", "today-untimed-high", "today-untimed-old", "today-untimed-new", "tomorrow", "undated"),
            sorted,
        )
    }

    // Filtering

    private val mixed = listOf(
        task("algebra-high", today, priority = Priority.High, course = "alg"),
        task("algebra-low", LocalDate(2026, 12, 14), priority = Priority.Low, course = "alg"),
        task("history-medium", LocalDate(2026, 12, 1), priority = Priority.Medium, course = "his"),
        task("personal", null),
        task("done-algebra", today, course = "alg", completedAt = 5),
        task("done-personal", null, completedAt = 9),
    )
    private val names = mapOf("alg" to "Linear Algebra", "his" to "History")

    private fun arrange(filter: TaskFilter = TaskFilter(), sort: TaskSort = TaskSort.Deadline) =
        arrangeTasks(mixed, filter, sort, now, names)

    @Test fun statusFilterChoosesOpenCompletedOrBoth() {
        assertEquals(4, arrange().sumOf { it.tasks.size })
        assertEquals(listOf(listOf("done-personal", "done-algebra")), arrange(TaskFilter(status = StatusFilter.Completed)).ids)
        val all = arrange(TaskFilter(status = StatusFilter.All))
        assertEquals("Completed", all.last().title)
        assertEquals(6, all.sumOf { it.tasks.size })
    }

    private fun ids(view: TaskView, status: StatusFilter = StatusFilter.Open) =
        arrange(TaskFilter(status, view)).flatMap { it.tasks }.map { it.id }

    @Test fun courseViewsMatchOneCourseOrNone() {
        assertEquals(listOf("algebra-high", "algebra-low"), ids(TaskView.OfCourse("alg")))
        assertEquals(listOf("personal"), ids(TaskView.OfCourse(null)))
    }

    @Test fun priorityViewsMatchExactlyThatLevel() {
        assertEquals(listOf("history-medium"), ids(TaskView.OfPriority(Priority.Medium)))
        assertEquals(listOf("personal"), ids(TaskView.OfPriority(Priority.None)))
    }

    @Test fun dateViews() {
        assertEquals(listOf("history-medium", "algebra-high"), ids(TaskView.Today)) // overdue counts as today's
        assertEquals(listOf("algebra-low"), ids(TaskView.Upcoming))
        assertEquals(listOf("personal"), ids(TaskView.NoDate))
    }

    @Test fun tagViews() {
        val tagged = mixed + task("errand", null).copy(tags = listOf("errands", "home"))
        assertEquals(listOf("errand"), arrangeTasks(tagged, TaskFilter(view = TaskView.OfTag("home")), TaskSort.Deadline, now, names).flatMap { it.tasks }.map { it.id })
    }

    @Test fun statusAndViewCombine() {
        assertEquals(listOf(listOf("algebra-high"), listOf("algebra-low"), listOf("done-algebra")), arrange(TaskFilter(StatusFilter.All, TaskView.OfCourse("alg"))).ids)
        assertEquals(emptyList(), arrange(TaskFilter(view = TaskView.OfTag("nothing"))))
    }

    @Test fun tabsCountOpenTasksAndHideEmptyOnesUnlessSelected() {
        val open = mixed.filterNot { it.isCompleted } + task("errand", null).copy(tags = listOf("errands"))
        val courses = listOf("his" to "History", "alg" to "Linear Algebra", "bio" to "Biology")
        val groups = taskTabs(open, courses, now, selected = TaskView.OfCourse("bio"))
        assertEquals(listOf(null, "Priority", "Courses", "Tags"), groups.map { it.title })
        assertEquals(listOf("All" to 5, "Today" to 2, "Upcoming" to 1, "No date" to 2), groups[0].tabs.map { it.label to it.count })
        assertEquals(listOf("High", "Medium", "Low", "No priority"), groups[1].tabs.map { it.label })
        // Biology has no tasks but is the open tab; "No course" has two.
        assertEquals(listOf("History" to 1, "Linear Algebra" to 2, "Biology" to 0, "No course" to 2), groups[2].tabs.map { it.label to it.count })
        assertEquals(listOf("#errands" to 1), groups[3].tabs.map { it.label to it.count })
    }

    // Sorting

    @Test fun byDeadlineGroupsOverdueTodayUpcomingNoDate() {
        val sections = arrange()
        assertEquals(listOf("Overdue", "Today", "Upcoming", "No date"), sections.titles)
        assertTrue(sections.first().emphasis)
    }

    @Test fun byPriorityGroupsHighestFirstAndOrdersByDeadlineWithin() {
        val sections = arrangeTasks(
            mixed + task("high-later", LocalDate(2026, 12, 20), priority = Priority.High),
            TaskFilter(),
            TaskSort.Priority,
            now,
            names,
        )
        assertEquals(listOf("High", "Medium", "Low", "No priority"), sections.titles)
        assertEquals(listOf("algebra-high", "high-later"), sections.first().tasks.map { it.id })
    }

    @Test fun byCourseGroupsAlphabeticallyWithNoCourseLast() {
        val sections = arrange(sort = TaskSort.Course)
        assertEquals(listOf("History", "Linear Algebra", "No course"), sections.titles)
        assertEquals(listOf("algebra-high", "algebra-low"), sections[1].tasks.map { it.id })
    }

    @Test fun unknownCourseCountsAsNoCourse() {
        val sections = arrangeTasks(listOf(task("orphan", course = "gone")), TaskFilter(), TaskSort.Course, now, names)
        assertEquals(listOf("No course"), sections.titles)
    }

    @Test fun sectionKeysAreStable() {
        assertEquals(
            listOf("deadline:Overdue", "deadline:Today", "deadline:Upcoming", "deadline:NoDate"),
            arrange().map { it.key },
        )
        assertEquals(listOf("course:his", "course:alg", "course:none"), arrange(sort = TaskSort.Course).map { it.key })
    }

    @Test fun titlesAreNormalised() {
        assertEquals("Read chapter 4", normalizeTitle("  Read \t chapter   4 "))
        assertEquals(null, normalizeTitle("   "))
    }
}
