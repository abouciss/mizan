package app.daybook.feature.tasks

import app.cash.turbine.test
import app.daybook.core.Async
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
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class TasksViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val today = LocalDate(2026, 12, 12)
    private val days = MutableStateFlow(today)
    private lateinit var repo: TaskRepository
    private lateinit var vm: TasksViewModel

    @BeforeTest fun setUp() {
        Dispatchers.setMain(dispatcher)
        repo = repository(inMemoryDatabase(), FakeClock(step = 1.seconds), dispatcher)
        vm = TasksViewModel(repo, days, today)
    }

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    /** Keeps the WhileSubscribed state alive, as the screen does. */
    private fun TestScope.observe() = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }

    private val rows get() = (vm.state.value.rows as Async.Ready).value
    private val titles get() = vm.state.value.items.map { it.task.title }

    @Test fun startsLoadingThenShowsEmptyList() = runTest {
        assertEquals(Async.Loading, vm.state.value.rows)
        vm.state.test {
            // Local reads are synchronous here, so Loading may be conflated away; skip to the result.
            var rows = awaitItem().rows
            if (rows == Async.Loading) rows = awaitItem().rows
            assertEquals(Async.Ready(emptyList<TaskListRow>()), rows)
        }
    }

    @Test fun quickAddTextBecomesTitleAndDate() = runTest {
        observe()
        assertTrue(vm.add("Essay draft due today"))

        assertEquals(TaskListRow.Header("Today", 1), rows.first())
        val item = vm.state.value.items.single()
        assertEquals("Essay draft", item.task.title)
        assertEquals(today, item.task.dueDate)
    }

    @Test fun selectionMovesAndClampsAtTheEnds() = runTest {
        observe()
        vm.add("A today"); vm.add("B tomorrow"); vm.add("C")
        val ids = vm.state.value.items.map { it.task.id }

        vm.moveSelection(1)
        assertEquals(ids[0], vm.state.value.selectedId)
        vm.moveSelection(5)
        assertEquals(ids[2], vm.state.value.selectedId)
        vm.moveSelection(-1)
        assertEquals(ids[1], vm.state.value.selectedId)
    }

    @Test fun deleteSelectsNeighbourAndUndoRestores() = runTest {
        observe()
        vm.add("First"); vm.add("Second")
        val (first, second) = vm.state.value.items.map { it.task.id }
        vm.select(first)

        vm.delete(first)
        assertEquals(listOf("Second"), titles)
        assertEquals(second, vm.state.value.selectedId)
        assertIs<TaskNotice.Deleted>(vm.state.value.notice)

        vm.undo()
        assertEquals(listOf("First", "Second"), titles)
        assertNull(vm.state.value.notice)
    }

    @Test fun completingOffersUndoThatExpires() = runTest {
        observe()
        vm.add("Lab")
        val id = vm.state.value.items.single().task.id

        vm.toggleCompleted(id)
        assertEquals(emptyList(), titles)
        assertEquals(TaskListRow.Header("Completed", 1, expanded = false), rows.single())
        assertIs<TaskNotice.Completed>(vm.state.value.notice)

        advanceTimeBy(TasksViewModel.NOTICE_DURATION_MS + 1)
        assertNull(vm.state.value.notice)

        vm.toggleShowCompleted()
        assertEquals(listOf("Lab"), titles)
        vm.toggleCompleted(id) // reopen
        assertEquals(listOf("Lab"), titles)
        assertTrue(vm.state.value.items.single().task.completedAt == null)
    }

    @Test fun invalidDateKeepsEditingAndExplains() = runTest {
        observe()
        vm.add("Essay")
        val id = vm.state.value.items.single().task.id
        vm.startEdit(id)

        vm.commitEdit(id, "Essay", "someday")
        assertEquals(id, vm.state.value.editingId)
        assertIs<TaskNotice.Error>(vm.state.value.notice)

        vm.commitEdit(id, "Essay v2", "fri")
        assertNull(vm.state.value.editingId)
        val task = vm.state.value.items.single().task
        assertEquals("Essay v2", task.title)
        assertEquals(LocalDate(2026, 12, 18), task.dueDate)
    }

    @Test fun passingMidnightMovesTodayToOverdue() = runTest {
        observe()
        vm.add("Read today")
        assertEquals("Today", (rows.first() as TaskListRow.Header).title)

        days.value = LocalDate(2026, 12, 13)
        val header = rows.first() as TaskListRow.Header
        assertEquals("Overdue", header.title)
        assertTrue(header.emphasis)
        assertEquals("Yesterday", vm.state.value.items.single().dueLabel)
    }
}
