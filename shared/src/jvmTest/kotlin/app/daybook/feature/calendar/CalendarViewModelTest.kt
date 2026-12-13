package app.daybook.feature.calendar

import app.daybook.data.AppDispatchers
import app.daybook.data.LocalAssignmentRepository
import app.daybook.data.LocalCalendarRepository
import app.daybook.data.LocalCourseRepository
import app.daybook.data.LocalTaskRepository
import app.daybook.designsystem.Async
import app.daybook.domain.CalendarView
import app.daybook.domain.Deadline
import app.daybook.domain.EditScope
import app.daybook.domain.model.EventKind
import app.daybook.domain.model.Frequency
import app.daybook.domain.model.RecurrenceRule
import app.daybook.domain.repository.NewEvent
import app.daybook.domain.repository.add
import app.daybook.feature.tasks.FakeClock
import app.daybook.feature.tasks.inMemoryDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import app.daybook.feature.tasks.TaskInteractions
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val today = LocalDate(2026, 12, 12) // Saturday; the fake clock reads 10:00 UTC
    private val monday = LocalDate(2026, 12, 14)
    private val clock = FakeClock(step = 1.seconds)
    private val db = inMemoryDatabase()
    private val io = AppDispatchers(dispatcher)
    private val tasks = LocalTaskRepository(db, clock, io, TimeZone.UTC)
    private val courses = LocalCourseRepository(db, clock, io)
    private val assignments = LocalAssignmentRepository(db, clock, io)
    private val calendar = LocalCalendarRepository(db, clock, io, TimeZone.UTC)
    private val minutes = MutableStateFlow(LocalDateTime(today, LocalTime(10, 0)))
    private lateinit var vm: CalendarViewModel

    @BeforeTest fun setUp() {
        Dispatchers.setMain(dispatcher)
        vm = CalendarViewModel(calendar, tasks, assignments, courses, minutes, minutes.value, TimeZone.UTC)
    }

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.observe() = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }

    private val state get() = vm.state.value
    private val content get() = (state.content as Async.Ready).value
    private fun day(date: LocalDate) = content.days.single { it.date == date }

    @Test fun opensOnThisWeekAndMovesByDayWeekAndMonth() = runTest {
        observe()
        assertEquals(CalendarView.Week, state.view)
        assertEquals("7 – 13 Dec 2026 · Week 50", state.title)
        assertEquals(7, content.days.size)
        assertTrue(day(today).isToday)

        vm.step(1)
        assertEquals("14 – 20 Dec 2026 · Week 51", state.title)
        assertFalse(state.showsToday)
        vm.setView(CalendarView.Month)
        assertEquals("December 2026", state.title)
        assertEquals(35, content.days.size) // 30 Nov to 3 Jan
        assertFalse(day(LocalDate(2026, 11, 30)).inPeriod)

        vm.goToToday()
        vm.openDay(monday)
        assertEquals(CalendarView.Day to listOf(monday), state.view to content.days.map { it.date })

        assertTrue(vm.goTo("18 jan"))
        assertEquals(LocalDate(2027, 1, 18), state.anchor)
        assertFalse(vm.goTo("someday"))
    }

    @Test fun addingAnEventPutsItOnTheFocusedDayAndWarnsAboutOverlaps() = runTest {
        observe()
        calendar.add(NewEvent("Lecture", EventKind.Class, monday, LocalTime(9, 0), LocalTime(11, 0), recurrence = RecurrenceRule(Frequency.Weekly)))
        vm.focusDay(monday)
        vm.setNewKind(NewItemKind.Appointment)

        assertTrue(vm.add("Office hours 10:00-10:30"))
        val added = day(monday).timed.single { it.title == "Office hours" }
        assertEquals(eventKey(added), state.position.selectedKey)
        assertEquals(EventKind.Appointment, added.kind)
        assertEquals("Added “Office hours” · overlaps Lecture", state.notice?.message)
        assertEquals(setOf(eventKey(added).removePrefix("event:"), "${day(monday).timed.first { it.title == "Lecture" }.key}"), content.conflicts.keys)

        vm.interactions.undo()
        assertEquals(listOf("Lecture"), day(monday).timed.map { it.title })
    }

    @Test fun tasksAndAssignmentsAppearOnTheirDayBesideEvents() = runTest {
        observe()
        val course = courses.add("Algebra", code = "ALG")
        tasks.add("Read chapter 4", monday)
        assignments.add(course.id, "Problem set", monday, LocalTime(17, 0))
        calendar.add(NewEvent("Lecture", EventKind.Class, monday, LocalTime(9, 0), LocalTime(10, 0), courseId = course.id))
        vm.focusDay(monday)

        val deadlines = day(monday).deadlines
        assertEquals(listOf("Problem set", "Read chapter 4"), deadlines.map { it.deadline.title }) // timed first
        assertTrue(deadlines[0].deadline is Deadline.OfAssignment)
        // Rows show the course code where there is one.
        assertEquals("ALG" to "17:00", deadlines[0].courseName to deadlines[0].time)
        assertEquals(listOf("Lecture"), day(monday).timed.map { it.title })

        // Completing the task keeps it on its day, ticked.
        val task = deadlines[1].deadline as Deadline.OfTask
        vm.toggleTask(task.id)
        advanceTimeBy(TaskInteractions.COMPLETION_SETTLE_MS * 2 + 1) // the tick settles, then saves
        assertTrue(day(monday).deadlines.single { it.deadline.id == task.id }.deadline.isDone)

        vm.select(assignmentKey(deadlines[0].deadline.id))
        assertNotNull(state.selectedAssignment)
        vm.toggleAssignment(deadlines[0].deadline.id)
        assertTrue(state.selectedAssignment!!.isSubmitted)
    }

    @Test fun assignmentsAndTasksCanBeAddedFromTheCalendar() = runTest {
        observe()
        vm.focusDay(monday)
        vm.setNewKind(NewItemKind.Assignment)
        assertFalse(vm.add("Essay fri"))
        assertTrue(state.notice!!.isError)

        courses.add("History", code = "HIST")
        assertTrue(vm.add("Essay #hist 16 dec 17:00"))
        val essay = content.assignments.single()
        assertEquals(LocalDate(2026, 12, 16) to LocalTime(17, 0), essay.dueDate to essay.dueTime)

        vm.setNewKind(NewItemKind.Task)
        assertTrue(vm.add("Buy notebook"))
        assertEquals(monday, content.tasks.single().dueDate) // on the focused day
        assertEquals(taskKey(content.tasks.single().id), state.position.selectedKey)
    }

    @Test fun editingOneOrAllOccurrencesOfARepeatingClass() = runTest {
        observe()
        calendar.add(NewEvent("Lecture", EventKind.Class, monday, LocalTime(9, 0), LocalTime(10, 0), location = "A1", recurrence = RecurrenceRule(Frequency.Weekly)))
        vm.setView(CalendarView.Month)
        fun lectures() = content.occurrences.filter { it.event.kind == EventKind.Class }

        val third = lectures()[2]
        vm.select(eventKey(third))
        vm.updateEvent(state.selectedOccurrence!!) { it.copy(location = "B2") } // This event, the default
        assertEquals(listOf("A1", "A1", "B2"), lectures().map { it.location })
        assertEquals(eventKey(third), state.position.selectedKey)

        vm.setScope(EditScope.All)
        vm.updateEvent(state.selectedOccurrence!!) { it.copy(title = "Algebra") }
        assertTrue(lectures().all { it.title == "Algebra" })
        assertEquals("B2", lectures()[2].location) // its own change survives
        vm.interactions.undo()
        assertTrue(lectures().all { it.title == "Lecture" })
    }

    @Test fun deletingAnOccurrenceCanBeUndone() = runTest {
        observe()
        calendar.add(NewEvent("Lecture", EventKind.Class, monday, LocalTime(9, 0), LocalTime(10, 0), recurrence = RecurrenceRule(Frequency.Weekly)))
        vm.focusDay(monday)
        val lecture = day(monday).timed.single()
        vm.select(eventKey(lecture))

        vm.deleteEvent(lecture)
        assertEquals("Deleted “Lecture” on Mon 14 Dec", state.notice?.message)
        assertEquals(emptyList(), day(monday).timed)
        assertNull(state.position.selectedKey)

        vm.interactions.undo()
        assertEquals(listOf("Lecture"), day(monday).timed.map { it.title })
    }

    @Test fun givingAnAllDayEventATimePutsItInTheDevicesZone() = runTest {
        observe()
        calendar.add(NewEvent("Trip", EventKind.Appointment, monday))
        vm.focusDay(monday)
        val trip = day(monday).allDay.single()
        vm.updateEvent(trip) { it.copy(slot = it.slot.copy(start = LocalTime(8, 0), end = LocalTime(9, 0))) }
        val timed = day(monday).timed.single()
        assertEquals(TimeZone.UTC, timed.event.timeZone)
        assertEquals("08:00–09:00", formatOccurrenceTime(timed))
    }

    @Test fun anEmptySlotPrefillsTextTheParserReadsBack() {
        assertEquals(" 14 Dec 2026 14:00–15:00", vm.slotText(monday, LocalTime(14, 0)))
        assertEquals(" 14 Dec 2026", vm.slotText(monday, null))
        val draft = app.daybook.domain.parseEventDraft("Lab" + vm.slotText(monday, LocalTime(14, 0)), today)!!
        assertEquals(Triple(monday, LocalTime(14, 0), LocalTime(15, 0)), Triple(draft.date, draft.start, draft.end))
    }
}
