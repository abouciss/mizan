package app.daybook.feature.tasks

import app.cash.turbine.test
import app.daybook.data.LocalCourseRepository
import app.daybook.data.AppDispatchers
import app.daybook.designsystem.Async
import app.daybook.domain.TaskView
import app.daybook.domain.StatusFilter
import app.daybook.domain.TaskSort
import app.daybook.domain.repository.NewTask
import app.daybook.domain.model.Priority
import app.daybook.domain.repository.TaskRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class TasksViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val today = LocalDate(2026, 12, 12)
    private val minutes = MutableStateFlow(LocalDateTime(today, LocalTime(10, 0)))
    private val db = inMemoryDatabase()
    private val clock = FakeClock(step = 1.seconds)
    private val courses = LocalCourseRepository(db, clock, AppDispatchers(dispatcher))
    private lateinit var repo: TaskRepository
    private lateinit var vm: TasksViewModel

    @BeforeTest fun setUp() {
        Dispatchers.setMain(dispatcher)
        repo = repository(db, clock, dispatcher)
        vm = TasksViewModel(repo, courses, minutes, minutes.value)
    }

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    /** Keeps the WhileSubscribed state alive, as the screen does. */
    private fun TestScope.observe() = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }

    private val rows get() = (vm.state.value.rows as Async.Ready).value
    private val titles get() = vm.state.value.items.map { it.task.title }
    private val headers get() = rows.filterIsInstance<TaskListRow.Header>().map { it.title }

    @Test fun startsLoadingThenShowsEmptyList() = runTest {
        assertEquals(Async.Loading, vm.state.value.rows)
        vm.state.test {
            // Local reads are synchronous here, so Loading may be conflated away; skip to the result.
            var rows = awaitItem().rows
            if (rows == Async.Loading) rows = awaitItem().rows
            assertEquals(Async.Ready(emptyList<TaskListRow>()), rows)
        }
    }

    @Test fun quickAddTextBecomesAFullTask() = runTest {
        observe()
        val course = courses.add("Linear Algebra", code = "MATH-F112")
        assertTrue(vm.add("Problem set #math 17:00 !! ~2h"))

        assertEquals(TaskListRow.Header("deadline:Today", "Today", 1), rows.first())
        val item = vm.state.value.items.single()
        assertEquals("Problem set", item.task.title)
        assertEquals(today, item.task.dueDate)
        assertEquals(course.id, item.task.courseId)
        // Rows show the course code where there is one.
        assertEquals(listOf("due 17:00", "MATH-F112", "2h"), listOf(item.row.dueLabel, item.row.courseName, item.row.estimate))
        // The new task is selected, so the details pane shows it.
        assertEquals(item.task, vm.state.value.selectedTask)
    }

    @Test fun selectionMovesAndClampsAtTheEnds() = runTest {
        observe()
        vm.add("A today"); vm.add("B tomorrow"); vm.add("C")
        val ids = vm.state.value.items.map { it.task.id }

        vm.interactions.moveSelection(5)
        assertEquals(ids[2], vm.state.value.selectedId)
        vm.interactions.moveSelection(-1)
        assertEquals(ids[1], vm.state.value.selectedId)
        vm.interactions.moveSelection(-5)
        assertEquals(ids[0], vm.state.value.selectedId)
    }

    @Test fun deleteSelectsNeighbourAndUndoRestores() = runTest {
        observe()
        vm.add("First"); vm.add("Second")
        val (first, second) = vm.state.value.items.map { it.task.id }
        vm.interactions.select(first)

        vm.interactions.delete(first)
        assertEquals(listOf("Second"), titles)
        assertEquals(second, vm.state.value.selectedId)
        assertEquals("Deleted “First”", vm.state.value.notice?.message)

        vm.interactions.undo()
        assertEquals(listOf("First", "Second"), titles)
        assertNull(vm.state.value.notice)
    }

    @Test fun completingOffersUndoThatExpiresAndTheStatusFilterShowsIt() = runTest {
        observe()
        vm.add("Lab")
        val id = vm.state.value.items.single().task.id

        vm.interactions.toggleCompleted(id)
        advanceTimeBy(TaskInteractions.COMPLETION_SETTLE_MS * 2 + 1) // the tick settles, then saves
        assertEquals(emptyList(), rows)
        assertEquals(true, vm.state.value.notice?.undoable)
        advanceTimeBy(TaskInteractions.NOTICE_DURATION_MS + 1)
        assertNull(vm.state.value.notice)

        vm.setStatus(StatusFilter.Completed)
        assertEquals(listOf("Completed"), headers)
        vm.interactions.toggleCompleted(id) // reopen
        assertEquals(emptyList(), rows)
        vm.setStatus(StatusFilter.All)
        assertEquals(listOf("No date"), headers)
    }

    @Test fun inlineEditReadsDateAndTimeAndExplainsBadInput() = runTest {
        observe()
        vm.add("Essay")
        val id = vm.state.value.items.single().task.id
        vm.interactions.startEdit(id)

        vm.interactions.commitEdit(id, "Essay", "someday")
        assertEquals(id, vm.state.value.editingId)
        assertEquals(true, vm.state.value.notice?.isError)

        vm.interactions.commitEdit(id, "Essay v2", "fri 9:30")
        assertNull(vm.state.value.editingId)
        val task = vm.state.value.items.single().task
        assertEquals("Essay v2", task.title)
        assertEquals(LocalDate(2026, 12, 18), task.dueDate)
        assertEquals(LocalTime(9, 30), task.dueTime)
    }

    @Test fun validationMessagesReachTheUser() = runTest {
        observe()
        vm.add("Read")
        val task = vm.state.value.items.single().task
        vm.interactions.update(task.copy(dueTime = LocalTime(9, 0))) // a time without a date
        assertEquals("A due time needs a due date.", vm.state.value.notice?.message)
        assertNull(vm.state.value.items.single().task.dueTime)
    }

    @Test fun tabsShowOneCoursePriorityOrTag() = runTest {
        observe()
        courses.add("Linear Algebra", code = "MATH")
        val history = courses.add("History")
        vm.add("Problem set #math !!!")
        vm.add("Essay #history !")
        vm.add("Groceries #errands")

        vm.setView(TaskView.OfCourse(history.id))
        assertEquals(listOf("Essay"), titles)
        assertNull(vm.state.value.items.single().row.courseName) // implied by the tab
        assertEquals("History", vm.state.value.viewLabel)
        // Adding in a course's tab files the task under it.
        vm.add("Sources")
        assertEquals(listOf("Essay", "Sources"), titles.sorted())

        vm.setView(TaskView.OfCourse(null))
        assertEquals(listOf("Groceries"), titles)

        vm.setView(TaskView.OfPriority(Priority.High))
        assertEquals(listOf("Problem set"), titles)
        vm.add("Exam prep") // takes the tab's priority
        assertEquals(listOf("Exam prep", "Problem set"), titles.sorted())

        vm.setView(TaskView.OfTag("errands"))
        assertEquals(listOf("Groceries"), titles)
        vm.add("Post office") // and the tab's tag
        assertEquals(listOf("Groceries", "Post office"), titles.sorted())
        assertTrue(vm.state.value.isFiltered)

        val tabs = vm.state.value.tabs.associate { it.title to it.tabs.map { t -> t.label to t.count } }
        assertEquals(listOf("All" to 6, "No date" to 6), tabs[null])
        assertEquals(listOf("#errands" to 2), tabs["Tags"])
        vm.clearFilters()
        assertEquals(6, titles.size)
    }

    @Test fun groupingByPriorityAndCourse() = runTest {
        observe()
        courses.add("Physics")
        vm.add("A #physics !!!")
        vm.add("B !")
        vm.add("C")

        vm.setSort(TaskSort.Priority)
        assertEquals(listOf("High", "Low", "No priority"), headers)
        vm.setSort(TaskSort.Course)
        assertEquals(listOf("Physics", "No course"), headers)
        assertNull(vm.state.value.items.first().row.courseName) // implied by the group
    }

    @Test fun repeatingTasksCanBeSkippedWithUndo() = runTest {
        observe()
        vm.add("Laundry every week")
        val first = vm.state.value.items.single().task
        assertEquals(today, first.dueDate)

        vm.interactions.skipOccurrence(first.id)
        val next = vm.state.value.items.single().task
        assertEquals(LocalDate(2026, 12, 19), next.dueDate)
        assertEquals("Skipped “Laundry” · next 19 Dec", vm.state.value.notice?.message)

        vm.interactions.undo()
        assertEquals(first.id, vm.state.value.items.single().task.id)
    }

    @Test fun subtasksShowProgressOnTheRow() = runTest {
        observe()
        vm.add("Essay")
        val task = vm.state.value.items.single().task
        vm.interactions.addSubtask(task.id, "Outline")
        vm.interactions.addSubtask(task.id, "Draft")
        assertEquals("0/2", vm.state.value.items.single().row.subtasks)
        vm.interactions.setSubtaskDone(vm.state.value.selectedTask?.subtasks?.first() ?: vm.state.value.items.single().task.subtasks.first(), true)
        assertEquals("1/2", vm.state.value.items.single().row.subtasks)
    }

    @Test fun passingTheDeadlineMovesATaskToOverdue() = runTest {
        observe()
        vm.add("Submit form 11:00")
        assertEquals("Today", (rows.first() as TaskListRow.Header).title)

        minutes.value = LocalDateTime(today, LocalTime(11, 1))
        val header = rows.first() as TaskListRow.Header
        assertEquals("Overdue", header.title)
        assertTrue(header.emphasis)
        assertEquals("overdue since 11:00", vm.state.value.items.single().row.dueLabel)

        minutes.value = LocalDateTime(LocalDate(2026, 12, 13), LocalTime(0, 0))
        assertEquals("overdue by 1 day", vm.state.value.items.single().row.dueLabel)
    }

    @Test fun headerAndWorkloadSumUpTheOpenTasksInTheList() = runTest {
        observe()
        val algebra = courses.add("Linear Algebra", "MATH 221")
        repo.add(NewTask("Late", today.minusDays(1), courseId = algebra.id, estimateMinutes = 30))
        repo.add(NewTask("Next", today.plusDays(2), courseId = algebra.id, estimateMinutes = 60))
        repo.add(NewTask("Loose end"))

        assertEquals("3 open · 1 overdue · 1h 30m estimated", vm.state.value.summary)
        val (course, none) = vm.state.value.workload
        assertEquals(CourseLoad(algebra.id, "Linear Algebra", open = 2, overdue = 1, estimateMinutes = 90, nextDue = "Mon"), course)
        assertEquals(CourseLoad(null, "No course", open = 1, overdue = 0, estimateMinutes = 0, nextDue = null), none)
        val header = rows.filterIsInstance<TaskListRow.Header>()
        vm.setSort(TaskSort.Course)
        assertEquals(listOf(algebra.id, null), rows.filterIsInstance<TaskListRow.Header>().map { it.courseId })
        assertTrue(header.all { it.courseId == null }, "grouped by deadline, headers name no course")
    }

    private fun LocalDate.minusDays(n: Int) = LocalDate.fromEpochDays(toEpochDays() - n)
    private fun LocalDate.plusDays(n: Int) = LocalDate.fromEpochDays(toEpochDays() + n)
}
