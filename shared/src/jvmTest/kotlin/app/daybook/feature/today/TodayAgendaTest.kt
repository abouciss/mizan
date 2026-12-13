package app.daybook.feature.today

import app.daybook.data.AppDispatchers
import app.daybook.data.LocalAssignmentRepository
import app.daybook.data.LocalCalendarRepository
import app.daybook.data.LocalCourseRepository
import app.daybook.data.LocalSettingsRepository
import app.daybook.data.LocalStudySessionRepository
import app.daybook.data.LocalTaskRepository
import app.daybook.domain.model.EventKind
import app.daybook.domain.repository.NewEvent
import app.daybook.domain.repository.NewTask
import app.daybook.feature.plan.StudyPlanSource
import app.daybook.feature.tasks.FakeClock
import app.daybook.feature.tasks.inMemoryDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** Today's timeline: events, planned study from the shared plan, and timed deadlines, in order. */
@OptIn(ExperimentalCoroutinesApi::class)
class TodayAgendaTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val today = LocalDate(2026, 12, 12) // a Saturday; the fake clock reads 10:00 UTC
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
    private lateinit var vm: TodayViewModel

    @BeforeTest fun setUp() {
        Dispatchers.setMain(dispatcher)
        val plan = StudyPlanSource(tasks, assignments, calendar, study, courses, settings, minutes, minutes.value, CoroutineScope(dispatcher), dispatcher)
        vm = TodayViewModel(tasks, assignments, courses, calendar, minutes, minutes.value, plan.content) { it.atStartOfDayIn(TimeZone.UTC) }
    }

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.observe() = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
    private val agenda get() = vm.state.value.agenda!!

    @Test fun eventsStudyAndTimedDeadlinesShareOneTimelineInOrder() = runTest {
        observe()
        val algebra = courses.add("Linear Algebra", "MATH 221")
        calendar.add(NewEvent("Linear Algebra", EventKind.Class, today, LocalTime(9, 0), LocalTime(10, 30), courseId = algebra.id, location = "Hall B"))
        calendar.add(NewEvent("Seminar", EventKind.Class, today, LocalTime(16, 0), LocalTime(17, 0)))
        calendar.add(NewEvent("Open day", EventKind.Appointment, today))
        tasks.add(NewTask("Return books", today, dueTime = LocalTime(18, 0)))
        tasks.add(NewTask("Untimed errand", today))
        // Due tomorrow with an estimate, so the plan puts study in today's free time.
        tasks.add(NewTask("Problem set", today.plusDays(1), courseId = algebra.id, estimateMinutes = 50))

        val items = agenda.items
        assertEquals(AgendaKind.Class, items.first().kind)
        assertTrue(items.first().current, "the class running at 10:00 is the current item")
        assertEquals("Hall B", items.first().detail)
        val studyItem = items.single { it.kind == AgendaKind.Study }
        assertEquals("Problem set" to algebra.id, studyItem.title to studyItem.courseId)
        assertTrue(studyItem.startMinute >= 10 * 60, "study is planned from now on")
        val due = items.single { it.kind == AgendaKind.Deadline }
        assertEquals("Return books" to 18 * 60, due.title to due.startMinute)
        assertEquals(items.sortedBy { it.startMinute }, items)
        assertEquals(listOf("Open day"), agenda.allDay, "all-day events stay off the timeline")
        assertEquals("Week 50 · 2 classes · 50m of study planned", agenda.summary)
    }

    @Test fun anEmptyDaySaysOnlyWhichWeekItIs() = runTest {
        observe()
        assertEquals(emptyList(), agenda.items)
        assertEquals("Week 50", agenda.summary)
    }

    private fun LocalDate.plusDays(n: Int) = LocalDate.fromEpochDays(toEpochDays() + n)
}
