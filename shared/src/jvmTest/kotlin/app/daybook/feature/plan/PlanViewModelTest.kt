package app.daybook.feature.plan

import app.daybook.data.AppDispatchers
import app.daybook.data.LocalAssignmentRepository
import app.daybook.data.LocalCalendarRepository
import app.daybook.data.LocalCourseRepository
import app.daybook.data.LocalSettingsRepository
import app.daybook.data.LocalStudySessionRepository
import app.daybook.data.LocalTaskRepository
import app.daybook.designsystem.Async
import app.daybook.domain.model.EventKind
import app.daybook.domain.model.Priority
import app.daybook.domain.planning.PlanStatus
import app.daybook.domain.planning.StudyPreferences
import app.daybook.domain.planning.StudyWindow
import app.daybook.domain.repository.NewEvent
import app.daybook.domain.repository.NewTask
import app.daybook.feature.tasks.FakeClock
import app.daybook.feature.tasks.inMemoryDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class PlanViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val today = LocalDate(2026, 12, 12) // Saturday
    private val monday = LocalDate(2026, 12, 14)
    private val clock = FakeClock(step = 1.seconds)
    private val db = inMemoryDatabase()
    private val io = AppDispatchers(dispatcher)
    private val tasks = LocalTaskRepository(db, clock, io, TimeZone.UTC)
    private val courses = LocalCourseRepository(db, clock, io)
    private val assignments = LocalAssignmentRepository(db, clock, io)
    private val calendar = LocalCalendarRepository(db, clock, io, TimeZone.UTC)
    private val study = LocalStudySessionRepository(db, clock, io)
    private val settings = LocalSettingsRepository(db, io)
    private val minutes = MutableStateFlow(LocalDateTime(today, LocalTime(10, 0)))
    private lateinit var vm: PlanViewModel

    @BeforeTest fun setUp() {
        Dispatchers.setMain(dispatcher)
        val source = StudyPlanSource(tasks, assignments, calendar, study, courses, settings, minutes, minutes.value, CoroutineScope(dispatcher), dispatcher)
        vm = PlanViewModel(source, tasks, assignments, calendar, study, settings, minutes, minutes.value)
    }

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.observe() = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }

    private val state get() = vm.state.value
    private val content get() = (state.content as Async.Ready).value
    private fun entry(title: String) = content.plan.items.single { it.item.title == title }
    private fun times(title: String) = entry(title).sessions.map { "${it.start.date.day} ${it.start.time}-${it.end.time}" }

    private suspend fun essay(estimate: Int? = 100, due: LocalDate = monday): String {
        val course = courses.add("Algebra", "ALG")
        val a = assignments.add(course.id, "Essay", due)
        assignments.update(a.copy(estimateMinutes = estimate))
        return "assignment:${a.id}"
    }

    @Test fun nothingToPlanIsSaidPlainly() = runTest {
        observe()
        assertTrue(content.plan.items.isEmpty())
        assertEquals("Nothing to plan: no estimated work with a deadline ahead.", content.explanation.first())
    }

    @Test fun estimatedAssignmentsArePlannedFromNow() = runTest {
        observe()
        essay()
        assertEquals(listOf("12 10:00-10:50", "12 11:00-11:50"), times("Essay"))
        assertEquals(PlanStatus.Planned, entry("Essay").status)
        assertEquals("ALG", content.courseLabel(entry("Essay")))
        assertEquals(listOf(today), content.days.map { it.date })
    }

    @Test fun unestimatedWorkNeedsAttentionAndAnEstimatePlansIt() = runTest {
        observe()
        val id = essay(estimate = null)
        assertEquals(listOf(PlanStatus.NoEstimate), content.attention.map { it.status })

        assertFalse(vm.setEstimate(id, "a while"))
        assertTrue(state.notice!!.isError)
        assertTrue(vm.setEstimate(id, "1h30"))
        assertEquals(90, entry("Essay").plannedMinutes)
        assertTrue(content.attention.isEmpty())
    }

    @Test fun replansWhenADeadlineOrTheCalendarChanges() = runTest {
        observe()
        essay(estimate = 600, due = LocalDate(2026, 12, 20))
        assertEquals(PlanStatus.Planned, entry("Essay").status)

        // A lecture over the first session moves it out of the way (with the 10m gap).
        calendar.add(NewEvent("Lecture", EventKind.Class, today, LocalTime(10, 0), LocalTime(11, 0)))
        assertEquals("12 11:10-12:00", times("Essay").first())

        // Pulling the deadline in to tonight leaves most of it short.
        val a = assignments.observeOpen().first().single()
        assignments.update(a.copy(dueDate = today))
        assertEquals(PlanStatus.Partial, entry("Essay").status)
        assertTrue(content.attention.isNotEmpty())
    }

    @Test fun loggingASessionCountsAgainstTheEstimateAndCanBeUndone() = runTest {
        observe()
        val id = essay(estimate = 100)
        val first = entry("Essay").sessions.first()
        vm.select(id, first.key)
        assertEquals(first, state.selectedSession)

        vm.logSession(first)
        assertEquals(50, entry("Essay").item.doneMinutes)
        assertEquals(50, entry("Essay").plannedMinutes)
        // The logged time is taken: the remaining session is planned after it, with a break.
        assertEquals("12 11:00-11:50", times("Essay").single())
        assertEquals("Logged 50m on “Essay”", state.notice?.message)

        vm.interactions.undo()
        assertEquals(0, entry("Essay").item.doneMinutes)
        assertEquals(100, entry("Essay").plannedMinutes)

        assertTrue(vm.logTime(id, "1h40"))
        assertEquals(PlanStatus.Done, entry("Essay").status)
        assertFalse(vm.logTime(id, "lots"))
    }

    @Test fun examsAreStudiedForBeforeTheyStart() = runTest {
        observe()
        val exam = calendar.add(NewEvent("Midterm", EventKind.Exam, monday, LocalTime(9, 0), LocalTime(11, 0)))
        val id = "exam:${exam.id}:$monday"
        assertEquals(PlanStatus.NoEstimate, entry("Midterm").status)
        assertEquals(Priority.High, entry("Midterm").item.priority)

        assertTrue(vm.setEstimate(id, "30h")) // exams may need more than a day's work
        assertTrue(entry("Midterm").sessions.all { it.end <= LocalDateTime(monday, LocalTime(9, 0)) })
        assertEquals(PlanStatus.Partial, entry("Midterm").status) // 4h a day for two and a bit days isn't 30h

        vm.setPriority(id, Priority.Low)
        assertEquals(Priority.Low, entry("Midterm").item.priority)
    }

    @Test fun tasksArePlannedOnlyWithADueDateAndAnEstimate() = runTest {
        observe()
        tasks.add(NewTask("Email tutor", dueDate = monday))
        tasks.add(NewTask("Revise notes", dueDate = monday, estimateMinutes = 60))
        tasks.add(NewTask("Someday reading", estimateMinutes = 60))
        assertEquals(listOf("Revise notes"), content.plan.items.map { it.item.title })

        val id = content.plan.items.single().item.id
        vm.setPriority(id, Priority.High)
        assertEquals(Priority.High, entry("Revise notes").item.priority)
    }

    @Test fun studyHoursAndPreferencesReplan() = runTest {
        observe()
        essay(estimate = 50)
        assertTrue(vm.setHours(DayOfWeek.SATURDAY, "18:00–20:00"))
        assertEquals(listOf(StudyWindow(18 * 60, 20 * 60)), state.preferences.hours[DayOfWeek.SATURDAY])
        assertEquals("12 18:00-18:50", times("Essay").single())

        assertFalse(vm.setHours(DayOfWeek.SATURDAY, "evening"))
        assertTrue(vm.setHours(DayOfWeek.SATURDAY, ""))
        assertNull(state.preferences.hours[DayOfWeek.SATURDAY])
        assertEquals(13, entry("Essay").sessions.single().start.date.day)

        assertTrue(vm.setDuration("30m") { copy(sessionMinutes = it) })
        assertEquals(30, state.preferences.sessionMinutes)
        assertFalse(vm.setDuration("10m") { copy(sessionMinutes = it) }, "shorter than the shortest session")
        assertEquals(30, state.preferences.sessionMinutes)
        assertTrue(vm.setDuration("none", allowZero = true) { copy(breakMinutes = it) })
        assertEquals(0, state.preferences.breakMinutes)

        vm.resetPreferences()
        assertEquals(StudyPreferences(), state.preferences)
    }

    @Test fun thePlanHoldsStillAsTimePassesUntilReplanned() = runTest {
        observe()
        essay(estimate = 50)
        assertEquals("12 10:00-10:50", times("Essay").single())

        minutes.value = LocalDateTime(today, LocalTime(10, 20))
        assertEquals("12 10:00-10:50", times("Essay").single(), "a session in progress doesn't slide")

        vm.replan()
        assertEquals("12 10:20-11:10", times("Essay").single())
    }
}
