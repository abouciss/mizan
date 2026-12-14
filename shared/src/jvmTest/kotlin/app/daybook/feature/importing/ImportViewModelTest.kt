package app.daybook.feature.importing

import app.daybook.data.AppDispatchers
import app.daybook.data.LocalCalendarRepository
import app.daybook.data.LocalCourseRepository
import app.daybook.domain.importing.ScheduleClass
import app.daybook.domain.model.EventKind
import app.daybook.domain.repository.CalendarFeeds
import app.daybook.feature.tasks.FakeClock
import app.daybook.feature.tasks.inMemoryDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class ImportViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    // Monday 4 January 2027, before the winter term.
    private val clock = FakeClock(Instant.parse("2027-01-04T15:00:00Z"))
    private val db = inMemoryDatabase()
    private val io = AppDispatchers(dispatcher)
    private val courses = LocalCourseRepository(db, clock, io)
    private val calendar = LocalCalendarRepository(db, clock, io, TimeZone.UTC)

    private val schoolCalendar = """
        BEGIN:VCALENDAR
        BEGIN:VEVENT
        DTSTART;VALUE=DATE:20270111
        SUMMARY:First day of classes
        END:VEVENT
        BEGIN:VEVENT
        DTSTART;VALUE=DATE:20270215
        SUMMARY:Family Day – university closed
        END:VEVENT
        BEGIN:VEVENT
        DTSTART;VALUE=DATE:20270416
        SUMMARY:Last day of classes
        END:VEVENT
        END:VCALENDAR
    """.trimIndent()

    private val feeds = object : CalendarFeeds {
        override suspend fun download(url: String): String = schoolCalendar
    }

    private lateinit var vm: ImportViewModel

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        vm = ImportViewModel(courses, calendar, feeds, clock, TimeZone.UTC)
    }

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun theSchoolCalendarSetsTheTermAndClearsItsHolidays() = runTest(dispatcher) {
        vm.setLink("webcal://school.example/calendar.ics")
        vm.fetchCalendar()
        assertEquals(ImportStep.ReviewCalendar, vm.state.value.step)
        assertEquals(3, vm.state.value.includedEvents)
        vm.saveCalendar()
        assertIs<ImportStep.Done>(vm.state.value.step)

        vm.back()
        vm.review(
            listOf(
                ScheduleClass("Calculus I", "MAT101", DayOfWeek.MONDAY, LocalTime(8, 30), LocalTime(10, 20), "B-204"),
                ScheduleClass("Mechanics", "PHY 201", DayOfWeek.WEDNESDAY, LocalTime(9, 0), LocalTime(11, 0), null, timesFromLayout = true),
            ),
        )
        val review = vm.state.value
        assertEquals(ImportStep.ReviewSchedule, review.step)
        assertEquals("11 Jan 2027" to "16 Apr 2027", review.termStart to review.termEnd, "term from the school calendar")
        assertTrue(review.classes[1].unsure)

        vm.saveSchedule()
        val done = vm.state.value.step
        assertIs<ImportStep.Done>(done)
        assertTrue("1 meeting falls on days without classes" in done.summary, done.summary)

        assertEquals(listOf("Calculus I", "Mechanics"), courses.observeAll().first().map { it.name }.sorted())
        val mondays = calendar.observeOccurrences(LocalDate(2027, 1, 11), LocalDate(2027, 4, 16)).first()
            .filter { it.kind == EventKind.Class && it.title == "Calculus I" }
        assertEquals(13, mondays.size, "14 Mondays in the term, less Family Day")
        assertTrue(mondays.none { it.date == LocalDate(2027, 2, 15) })
        assertTrue(mondays.all { it.event.courseId != null && it.location == "B-204" })
    }

    @Test
    fun aClassWithoutTimesIsCaughtBeforeSaving() = runTest(dispatcher) {
        vm.review(listOf(ScheduleClass("Philosophy", null, DayOfWeek.TUESDAY, LocalTime(13, 0), LocalTime(14, 50), null)))
        val draft = vm.state.value.classes.single()
        vm.editClass(draft.copy(times = "after lunch"))
        vm.saveSchedule()
        assertEquals(ImportStep.ReviewSchedule, vm.state.value.step)
        assertEquals("“Philosophy” needs a start and an end, like 8:30–10:20.", vm.state.value.error)
        assertEquals(emptyList(), courses.observeAll().first())
    }
}
