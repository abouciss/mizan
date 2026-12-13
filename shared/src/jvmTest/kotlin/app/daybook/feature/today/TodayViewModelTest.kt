package app.daybook.feature.today

import app.daybook.data.AppDispatchers
import app.daybook.data.LocalAssignmentRepository
import app.daybook.data.LocalCalendarRepository
import app.daybook.data.LocalCourseRepository
import app.daybook.data.LocalTaskRepository
import app.daybook.designsystem.Async
import app.daybook.domain.DayProgress
import app.daybook.domain.EventTiming
import app.daybook.domain.model.EventKind
import app.daybook.domain.model.Frequency
import app.daybook.domain.model.RecurrenceRule
import app.daybook.domain.repository.NewEvent
import app.daybook.feature.tasks.FakeClock
import app.daybook.feature.tasks.inMemoryDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import app.daybook.feature.tasks.TaskInteractions
import kotlinx.coroutines.test.setMain
import app.daybook.domain.repository.add
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class TodayViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val today = LocalDate(2026, 12, 12) // the fake clock reads 10:00 UTC on this day
    private val clock = FakeClock(step = 1.seconds)
    private val db = inMemoryDatabase()
    private val io = AppDispatchers(dispatcher)
    private val tasks = LocalTaskRepository(db, clock, io, TimeZone.UTC)
    private val courses = LocalCourseRepository(db, clock, io)
    private val assignments = LocalAssignmentRepository(db, clock, io)
    private val calendar = LocalCalendarRepository(db, clock, io, TimeZone.UTC)
    private val minutes = MutableStateFlow(LocalDateTime(LocalDate(2026, 12, 12), LocalTime(10, 0)))
    private lateinit var vm: TodayViewModel

    @BeforeTest fun setUp() {
        Dispatchers.setMain(dispatcher)
        val now = minutes.value
        vm = TodayViewModel(tasks, assignments, courses, calendar, minutes, now) { it.atStartOfDayIn(TimeZone.UTC) }
    }

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.observe() = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }

    private val rows get() = (vm.state.value.rows as Async.Ready).value
    private inline fun <reified T : TodayRow> rowsOf() = rows.filterIsInstance<T>()
    private val headers get() = rowsOf<TodayRow.Header>().map { it.title }

    @Test fun emptyDatabaseShowsNothingAndNoProgress() = runTest {
        observe()
        assertEquals(emptyList(), rows)
        assertEquals(DayProgress(0, 0), vm.state.value.progress)
    }

    @Test fun tasksAddedHereAreDueTodayAndStayVisibleOnceDone() = runTest {
        observe()
        vm.add("Email tutor")
        assertEquals(listOf("Due today"), headers)
        assertEquals(DayProgress(0, 1), vm.state.value.progress)

        val id = rowsOf<TodayRow.TaskItem>().single().task.id
        vm.toggle(id)
        advanceTimeBy(TaskInteractions.COMPLETION_SETTLE_MS * 2 + 1) // the tick settles, then saves
        // Still listed (struck through) so the day's progress reads true.
        assertTrue(rowsOf<TodayRow.TaskItem>().single().task.isCompleted)
        assertEquals(DayProgress(1, 1), vm.state.value.progress)
        assertEquals(0, rowsOf<TodayRow.Header>().single().count)
    }

    @Test fun longOverdueListCollapsesUntilExpanded() = runTest {
        observe()
        repeat(9) { tasks.add("Late $it", LocalDate(2026, 12, 1)) }

        assertEquals(TodayViewModel.OVERDUE_PREVIEW, rowsOf<TodayRow.TaskItem>().size)
        assertEquals(4, rowsOf<TodayRow.ShowMore>().single().hidden)
        assertEquals(9, rowsOf<TodayRow.Header>().single().count)

        vm.toggleOverdueExpanded()
        assertEquals(9, rowsOf<TodayRow.TaskItem>().size)
        assertEquals(emptyList(), rowsOf<TodayRow.ShowMore>())
    }

    @Test fun assignmentsShowTheirCourseAndCanBeSubmittedWithUndo() = runTest {
        observe()
        val course = courses.add("Algebra")
        val a = assignments.add(course.id, "Problem set", today, dueTime = LocalTime(17, 0))

        val row = rowsOf<TodayRow.AssignmentItem>().single()
        assertEquals("Algebra", row.courseName)
        assertEquals("17:00", row.dueLabel)

        vm.toggle(a.id)
        assertTrue(rowsOf<TodayRow.AssignmentItem>().single().assignment.isSubmitted)
        assertEquals(DayProgress(1, 1), vm.state.value.progress)

        vm.interactions.undo()
        assertNull(rowsOf<TodayRow.AssignmentItem>().single().assignment.submittedAt)
    }

    @Test fun scheduleMarksTheEventHappeningNowAndListsTheWeekAhead() = runTest {
        observe()
        calendar.add(NewEvent("Lecture", EventKind.Class, today, LocalTime(9, 0), LocalTime(11, 0), recurrence = RecurrenceRule(Frequency.Weekly)))
        calendar.add(NewEvent("Breakfast", EventKind.Appointment, today, LocalTime(7, 0), LocalTime(8, 0)))
        calendar.add(NewEvent("Exam", EventKind.Exam, LocalDate(2026, 12, 15), LocalTime(14, 0)))

        assertEquals(listOf("Schedule", "Coming up"), headers)
        val events = rowsOf<TodayRow.Event>()
        val (breakfast, lecture) = events.filter { !it.upcoming }
        assertEquals(EventTiming.Past, breakfast.timing)
        assertEquals(EventTiming.Now, lecture.timing)
        assertEquals("09:00–11:00", lecture.time)

        val ahead = events.filter { it.upcoming }
        assertEquals(listOf("Exam", "Lecture"), ahead.map { it.occurrence.event.title })
        assertEquals(listOf("Tue 15", "Sat 19"), ahead.map { it.dateLabel })
        assertTrue(ahead.first().isExam)
    }

    @Test fun aTimedTaskTurnsOverdueWhenItsTimePasses() = runTest {
        observe()
        vm.add("Hand in form 10:30 !!")
        assertEquals(listOf("Due today"), headers)
        assertEquals("due 10:30", rowsOf<TodayRow.TaskItem>().single().row.dueLabel)

        minutes.value = LocalDateTime(today, LocalTime(10, 31))
        assertEquals(listOf("Overdue"), headers)
        val row = rowsOf<TodayRow.TaskItem>().single().row
        assertTrue(row.overdue)
        assertEquals("overdue since 10:30", row.dueLabel)
        assertEquals(DayProgress(0, 1), vm.state.value.progress)
    }

    @Test fun completingARepeatingTaskShowsTheNextOccurrence() = runTest {
        observe()
        vm.add("Water plants every day")
        val first = rowsOf<TodayRow.TaskItem>().single().task
        assertTrue(rowsOf<TodayRow.TaskItem>().single().row.repeats)

        vm.toggle(first.id)
        advanceTimeBy(TaskInteractions.COMPLETION_SETTLE_MS * 2 + 1) // the tick settles, then saves
        assertEquals("Completed “Water plants” · next tomorrow", vm.state.value.interaction.notice?.message)
        // Today's done item stays; tomorrow's occurrence appears in the week ahead.
        assertEquals(listOf("Due today", "Next 7 days"), headers)
        assertEquals(1, rowsOf<TodayRow.TaskItem>().count { !it.task.isCompleted })
    }

    @Test fun deadlinesBeyondAWeekBecomeALinkToTasks() = runTest {
        observe()
        tasks.add("Next week", LocalDate(2026, 12, 18))
        tasks.add("Next month", LocalDate(2027, 1, 20))
        tasks.add("Undated", null)

        assertEquals(listOf("Next 7 days"), headers)
        assertEquals(listOf("Next week"), rowsOf<TodayRow.TaskItem>().map { it.task.title })
        assertIs<TodayRow.Later>(rows.last())
        assertEquals(1, (rows.last() as TodayRow.Later).count)
    }

    @Test fun greetsByNameAndSaysWhatIsLeft() = runTest {
        val named = TodayViewModel(tasks, assignments, courses, calendar, minutes, minutes.value, displayName = flowOf("Sam")) { it.atStartOfDayIn(TimeZone.UTC) }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { named.state.collect {} }
        assertEquals("Good morning, Sam", named.state.value.greeting)
        assertEquals("Nothing left on today.", named.state.value.dayLeft)

        tasks.add("Email tutor", today)
        tasks.add("Late reading", LocalDate(2026, 12, 10))
        assertEquals("You have 2 things left today, 1 of them overdue.", named.state.value.dayLeft)

        minutes.value = LocalDateTime(today, LocalTime(18, 30))
        assertEquals("Good evening, Sam", named.state.value.greeting)
    }
}
