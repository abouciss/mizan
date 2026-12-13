package app.daybook.feature.courses

import app.daybook.data.AppDispatchers
import app.daybook.data.LocalAssignmentRepository
import app.daybook.data.LocalCalendarRepository
import app.daybook.data.LocalCourseRepository
import app.daybook.data.LocalStudySessionRepository
import app.daybook.data.LocalGradeRepository
import app.daybook.data.LocalTaskRepository
import app.daybook.designsystem.Async
import app.daybook.domain.model.Course
import app.daybook.domain.model.EventKind
import app.daybook.domain.model.Frequency
import app.daybook.domain.model.RecurrenceRule
import app.daybook.domain.model.StudySession
import app.daybook.domain.repository.NewEvent
import app.daybook.domain.repository.NewTask
import app.daybook.domain.repository.StudyFor
import app.daybook.feature.tasks.FakeClock
import app.daybook.feature.tasks.inMemoryDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class CoursesViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val today = LocalDate(2026, 12, 12) // Saturday, week 50
    private val clock = FakeClock(step = 1.seconds)
    private val db = inMemoryDatabase()
    private val io = AppDispatchers(dispatcher)
    private val tasks = LocalTaskRepository(db, clock, io, TimeZone.UTC)
    private val courses = LocalCourseRepository(db, clock, io)
    private val assignments = LocalAssignmentRepository(db, clock, io)
    private val calendar = LocalCalendarRepository(db, clock, io, TimeZone.UTC)
    private val study = LocalStudySessionRepository(db, clock, io)
    private val grades = LocalGradeRepository(db, clock, io)
    private val minutes = MutableStateFlow(LocalDateTime(today, LocalTime(10, 0)))
    private lateinit var vm: CoursesViewModel

    @BeforeTest fun setUp() {
        Dispatchers.setMain(dispatcher)
        vm = CoursesViewModel(courses, assignments, calendar, tasks, study, grades, minutes, minutes.value)
    }

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.observe() = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
    private val detail get() = (vm.state.value.detail as Async.Ready).value

    @Test fun opensOnTheFirstActiveCourseAndSelectsOneJustAdded() = runTest {
        observe()
        val history = courses.add("History")
        courses.add("Algebra").also { courses.setArchived(it.id, true) }
        assertEquals(history.id, vm.state.value.selectedId, "archived courses are listed but not opened first")
        assertEquals(listOf("History"), vm.state.value.active.map { it.name })

        assertTrue(vm.add("  French  "))
        assertEquals("French", detail.course.name)
        assertEquals(false, vm.add(" "))
    }

    @Test fun aCoursePageGathersMeetingsCourseworkTasksAndStudy() = runTest {
        observe()
        val algebra = courses.add("Linear Algebra", "MATH 221")
        val other = courses.add("Other")
        vm.select(algebra.id)
        calendar.add(
            NewEvent(
                "Linear Algebra", EventKind.Class, LocalDate(2026, 11, 2), LocalTime(9, 0), LocalTime(10, 15),
                courseId = algebra.id, location = "Hall B",
                recurrence = RecurrenceRule(Frequency.Weekly, weekdays = setOf(DayOfWeek.FRIDAY, DayOfWeek.MONDAY)),
            ),
        )
        val late = assignments.add(algebra.id, "Problem set 6", LocalDate(2026, 12, 10), null)
        val next = assignments.add(algebra.id, "Problem set 7", LocalDate(2026, 12, 14), LocalTime(23, 59))
        assignments.update(next.copy(estimateMinutes = 180))
        val done = assignments.add(algebra.id, "Problem set 5", LocalDate(2026, 12, 3), null)
        assignments.setSubmitted(done.id, true)
        tasks.add(NewTask("Review notes", courseId = algebra.id))
        tasks.add(NewTask("Not this course", courseId = other.id))
        study.logStudy(today, null, 50, StudyFor(courseId = algebra.id, assignmentId = next.id))
        study.logStudy(LocalDate(2026, 12, 1), null, 30, StudyFor(courseId = algebra.id))

        assertEquals(listOf(Meeting("Mon, Fri", "09:00–10:15", "Hall B", EventKind.Class)), detail.meetings)
        assertEquals("Mon 09:00 · Hall B", detail.next)
        // Open first, soonest first (the overdue one leads), then what's submitted.
        assertEquals(listOf("Problem set 6", "Problem set 7", "Problem set 5"), detail.coursework.map { it.title })
        assertTrue(detail.coursework[0].overdue)
        assertEquals(180 to 50, detail.coursework[1].estimateMinutes to detail.coursework[1].loggedMinutes)
        assertEquals(listOf("Review notes"), detail.tasks.map { it.title })
        assertEquals(50, detail.study.thisWeek)
        assertEquals(80, detail.study.total)
        assertEquals(late.id, detail.coursework[0].assignment?.id)
    }

    @Test fun aBlankNameIsRefusedAndOtherEditsAreSaved() = runTest {
        observe()
        val course = courses.add("Algebra")
        vm.update(course, " ", "X", "")
        assertEquals("Algebra", detail.course.name)
        assertTrue(vm.state.value.notice?.isError == true)
        vm.update(detail.course, "Linear Algebra", " MATH 221 ", "  ")
        assertEquals(Triple("Linear Algebra", "MATH 221", null), detail.course.let { Triple(it.name, it.code, it.instructor) })
    }

    @Test fun weeklyStudyCountsOnlyLoggedTimeAndAveragesFinishedWeeks() {
        fun session(date: LocalDate, logged: Int?) =
            StudySession("s$date$logged", null, null, date, null, 60, logged, null, Instant.parse("2026-01-01T00:00:00Z"))
        val weeks = studyWeeks(
            listOf(
                session(LocalDate(2026, 11, 23), 60), // week 48
                session(LocalDate(2026, 11, 25), 30),
                session(LocalDate(2026, 12, 2), 30), // week 49
                session(LocalDate(2026, 12, 9), null), // planned, never logged
                session(LocalDate(2026, 12, 12), 45), // this week (50)
                session(LocalDate(2026, 9, 1), 500), // too long ago
            ),
            today,
        )
        assertEquals(StudyWeeksShown, weeks.weeks.size)
        assertEquals(LocalDate(2026, 12, 7), weeks.weeks.last().first)
        assertEquals(45, weeks.thisWeek)
        assertEquals(165, weeks.total)
        // Finished weeks from the first one with study: week 48 (90) and week 49 (30).
        assertEquals((90 + 30) / 2, weeks.weeklyAverage)
    }

    @Test fun courseColoursFollowTheOrderCoursesWereAdded() {
        fun course(id: String, at: String) = Course(id, id, null, null, false, Instant.parse(at))
        val slots = courseColorSlots(listOf(course("b", "2026-02-01T00:00:00Z"), course("a", "2026-01-01T00:00:00Z"), course("c", "2026-03-01T00:00:00Z")))
        assertEquals(mapOf("a" to 0, "b" to 1, "c" to 2), slots)
    }

    @Test fun gradesAreReadFromWhatIsTypedAndSummarized() = runTest {
        observe()
        val algebra = courses.add("Linear Algebra")
        assertTrue(vm.addGrade(algebra.id, GradeForm("Quiz 1", "18/20", "20", "70%", "3 nov")))
        assertTrue(vm.addGrade(algebra.id, GradeForm("Midterm", "60%", "40%", "", "")))
        assertEquals(listOf("Quiz 1", "Midterm"), detail.grades.map { it.title })
        assertEquals(14.0, detail.grades.first().classAverage) // 70% of 20
        assertEquals(today, detail.grades.last().date) // blank means today
        assertEquals(70.0, detail.gradeSummary.average!!, 1e-9)

        assertEquals(false, vm.addGrade(algebra.id, GradeForm("Final", "lots", "40")))
        assertEquals("Write the score as 17/20 or 85%.", vm.state.value.notice?.message)

        vm.deleteGrade(detail.grades.first())
        assertEquals(listOf("Midterm"), detail.grades.map { it.title })
        vm.interactions.undo()
        assertEquals(listOf("Quiz 1", "Midterm"), detail.grades.map { it.title })
    }

    @Test fun theListShowsEachCoursesNextDeadline() = runTest {
        observe()
        val algebra = courses.add("Linear Algebra")
        assignments.add(algebra.id, "Problem set 7", LocalDate(2026, 12, 13), null)
        assignments.add(algebra.id, "Problem set 8", LocalDate(2026, 12, 20), null)
        assertEquals("Problem set 7 · due tomorrow", vm.state.value.nextDue[algebra.id])
    }
}
