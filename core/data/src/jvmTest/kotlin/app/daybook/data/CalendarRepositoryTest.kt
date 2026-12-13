package app.daybook.data

import app.daybook.domain.EditScope
import app.daybook.domain.ValidationException
import app.daybook.domain.model.EventKind
import app.daybook.domain.model.EventOccurrence
import app.daybook.domain.model.Frequency
import app.daybook.domain.model.RecurrenceRule
import app.daybook.domain.repository.NewEvent
import app.daybook.domain.toEdit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** Calendar events in real SQLite, on a device in London. */
class CalendarRepositoryTest {
    private val db = inMemoryDatabase()
    private val clock = FakeClock(step = 1.seconds)
    private val london = TimeZone.of("Europe/London")
    private val calendar = LocalCalendarRepository(db, clock, testDispatchers, london)

    private val monday = LocalDate(2026, 12, 14)
    private val weekly = RecurrenceRule(Frequency.Weekly)

    private suspend fun december(repository: LocalCalendarRepository = calendar) =
        repository.observeOccurrences(LocalDate(2026, 12, 1), LocalDate(2026, 12, 31)).first()

    private suspend fun lectureSeries() =
        calendar.add(NewEvent("Lecture", EventKind.Class, LocalDate(2026, 12, 7), LocalTime(9, 0), LocalTime(10, 0), location = "A1", recurrence = weekly))

    private suspend fun occurrence(date: LocalDate): EventOccurrence = december().single { it.occurrenceDate == date }

    @Test fun eventsRoundTripWithTheirZoneAndNormalisedText() = runTest {
        val seminar = calendar.add(NewEvent(" Seminar ", EventKind.Class, monday, LocalTime(14, 0), LocalTime(15, 0), location = "  ", notes = " Bring notes "))
        val holiday = calendar.add(NewEvent("Holiday", EventKind.Appointment, monday, end = null, timeZone = TimeZone.of("Asia/Tokyo")))
        assertEquals(london, seminar.timeZone) // timed events happen where the device is, unless told otherwise
        assertNull(holiday.timeZone) // all-day events have no zone

        val stored = december().map { it.event }
        assertEquals(listOf(holiday, seminar), stored)
        assertEquals("Seminar", seminar.title)
        assertNull(seminar.location)
        assertEquals("Bring notes", seminar.notes)
    }

    @Test fun anEventElsewhereIsShownAtTheDevicesTime() = runTest {
        calendar.add(NewEvent("Call", EventKind.Appointment, monday, LocalTime(9, 0), LocalTime(9, 30), timeZone = TimeZone.of("America/New_York")))
        val call = december().single()
        assertEquals(LocalTime(14, 0), call.start!!.time)
        assertEquals(LocalTime(9, 0), call.slot.start)
    }

    @Test fun aRepeatingEventStartsOnItsFirstOccurrence() = runTest {
        val sunday = LocalDate(2026, 12, 13)
        val lab = calendar.add(NewEvent("Lab", EventKind.Class, sunday, LocalTime(14, 0), LocalTime(16, 0), recurrence = RecurrenceRule(Frequency.Weekly, weekdays = setOf(kotlinx.datetime.DayOfWeek.TUESDAY))))
        assertEquals(LocalDate(2026, 12, 15), lab.date)
        assertFailsWith<ValidationException> {
            calendar.add(NewEvent("Never", EventKind.Class, monday, recurrence = weekly.copy(until = LocalDate(2026, 12, 1))))
        }
    }

    @Test fun changingOneOccurrenceIsStoredAndUndoable() = runTest {
        lectureSeries()
        val dec21 = occurrence(LocalDate(2026, 12, 21))
        val change = calendar.update(dec21, dec21.toEdit().copy(title = "Review", location = null), EditScope.This)

        // A fresh repository reads the exception back from disk.
        val reread = december(LocalCalendarRepository(db, clock, testDispatchers, london))
        val changed = reread.single { it.occurrenceDate == LocalDate(2026, 12, 21) }
        assertEquals("Review" to null, changed.title to changed.location)
        assertTrue(changed.isModified)
        assertEquals(3, reread.count { it.title == "Lecture" && it.location == "A1" })

        calendar.revert(change)
        assertTrue(december().all { it.title == "Lecture" && !it.isModified })
    }

    @Test fun changingFollowingSplitsTheSeriesAndUndoRejoinsIt() = runTest {
        lectureSeries()
        val dec21 = occurrence(LocalDate(2026, 12, 21))
        val change = calendar.update(dec21, dec21.toEdit().copy(location = "B2"), EditScope.Following)
        assertEquals(1, change.created.size)
        assertEquals(listOf("A1", "A1", "B2", "B2"), december().map { it.location })
        assertEquals(2, december().map { it.event.id }.distinct().size)

        calendar.revert(change)
        assertEquals(listOf("A1", "A1", "A1", "A1"), december().map { it.location })
        assertEquals(1, december().map { it.event.id }.distinct().size)
    }

    @Test fun deletingOneOrAllAndUndoingBringsBackExceptionsToo() = runTest {
        lectureSeries()
        calendar.delete(occurrence(LocalDate(2026, 12, 14)), EditScope.This)
        assertEquals(3, december().size)

        val all = calendar.delete(occurrence(LocalDate(2026, 12, 21)), EditScope.All)
        assertEquals(emptyList(), december())
        calendar.revert(all)
        assertEquals(listOf(7, 21, 28), december().map { it.date.day }) // the 14th is still cancelled
    }

    @Test fun aDeletedEventCannotBeChanged() = runTest {
        lectureSeries()
        val dec14 = occurrence(LocalDate(2026, 12, 14))
        calendar.delete(dec14, EditScope.All)
        assertFailsWith<ValidationException> { calendar.update(dec14, dec14.toEdit().copy(title = "Gone"), EditScope.All) }
    }

    @Test fun observersSeeChangesToSingleOccurrences() = runTest {
        lectureSeries()
        val seen = mutableListOf<Int>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            calendar.observeOccurrences(LocalDate(2026, 12, 1), LocalDate(2026, 12, 31)).collect { seen += it.size }
        }
        calendar.delete(occurrence(LocalDate(2026, 12, 14)), EditScope.This)
        assertEquals(listOf(4, 3), seen)
        job.cancel()
    }

    @Test fun deletingACourseDeletesItsClassesAndTheirExceptions() = runTest {
        val course = LocalCourseRepository(db, clock, testDispatchers).add("Algebra")
        val lecture = calendar.add(NewEvent("Lecture", EventKind.Class, monday, LocalTime(9, 0), LocalTime(10, 0), courseId = course.id, recurrence = weekly))
        calendar.delete(occurrence(LocalDate(2026, 12, 21)), EditScope.This)
        assertEquals(1, db.eventExceptionQueries.selectForEvent(lecture.id).executeAsList().size)
        LocalCourseRepository(db, clock, testDispatchers).delete(course.id)
        assertEquals(emptyList(), december())
        assertEquals(emptyList(), db.eventExceptionQueries.selectForEvent(lecture.id).executeAsList())
    }
}
