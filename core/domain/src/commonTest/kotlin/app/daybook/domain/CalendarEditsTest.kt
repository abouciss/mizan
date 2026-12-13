package app.daybook.domain

import app.daybook.domain.model.CalendarEvent
import app.daybook.domain.model.EventException
import app.daybook.domain.model.EventKind
import app.daybook.domain.model.EventOverride
import app.daybook.domain.model.EventSlot
import app.daybook.domain.model.Frequency
import app.daybook.domain.model.RecurrenceRule
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Changing and deleting occurrences of a weekly Monday lecture, 09:00–10:00 in
 * room A1, first held on Mon 7 Dec 2026.
 */
class CalendarEditsTest {
    private val utc = TimeZone.UTC
    private val now = Instant.parse("2026-12-12T10:00:00Z")
    private fun d(month: Int, day: Int, year: Int = 2026) = LocalDate(year, month, day)
    private val nine = LocalTime(9, 0)
    private val ten = LocalTime(10, 0)

    private val lecture = CalendarEvent(
        id = "lecture",
        title = "Lecture",
        kind = EventKind.Class,
        date = d(12, 7),
        start = nine,
        end = ten,
        timeZone = utc,
        location = "A1",
        recurrence = RecurrenceRule(Frequency.Weekly),
        createdAt = Instant.fromEpochMilliseconds(0),
    )
    private var ids = 0
    private fun newId() = "new${++ids}"

    private fun occurrence(snapshot: EventSnapshot, date: LocalDate) =
        snapshot.event.occurrenceOn(date, snapshot.exceptions.firstOrNull { it.occurrenceDate == date }?.override, utc)

    private fun edit(snapshot: EventSnapshot, date: LocalDate, scope: EditScope, change: (EventEdit) -> EventEdit): CalendarWrite =
        planEventEdit(snapshot, date, change(occurrence(snapshot, date).toEdit()), scope, now, ::newId)

    /** What a viewer sees in December and early January after [write]. */
    private fun seen(write: CalendarWrite) = expandOccurrences(
        write.save.map { it.event },
        write.save.flatMap { it.exceptions },
        d(12, 1),
        d(1, 10, 2027),
        utc,
    )

    private val start = EventSnapshot(lecture)

    // This event

    @Test fun renamingOneOccurrenceLeavesTheSeriesAlone() {
        val write = edit(start, d(12, 14), EditScope.This) { it.copy(title = "Review") }
        val saved = write.save.single()
        assertEquals("Lecture", saved.event.title)
        assertEquals(listOf(EventException("lecture", d(12, 14), EventOverride(title = "Review"))), saved.exceptions)
        assertEquals(listOf("Lecture", "Review", "Lecture"), seen(write).take(3).map { it.title })
    }

    @Test fun movingOneOccurrenceKeepsItsIdentity() {
        val write = edit(start, d(12, 14), EditScope.This) { it.copy(slot = EventSlot(d(12, 15), LocalTime(11, 0), LocalTime(12, 0))) }
        val moved = seen(write).single { it.occurrenceDate == d(12, 14) }
        assertEquals(d(12, 15), moved.date)
        assertEquals(LocalTime(11, 0), moved.slot.start)
        assertTrue(seen(write).none { it.date == d(12, 14) })
    }

    @Test fun removingAValueForOneOccurrenceIsRecordedAsRemoved() {
        val write = edit(start, d(12, 14), EditScope.This) { it.copy(location = null) }
        assertEquals(EventOverride(location = ""), write.save.single().exceptions.single().override)
        assertNull(seen(write).single { it.occurrenceDate == d(12, 14) }.location)
        assertEquals("A1", seen(write).first().location)
    }

    @Test fun changingAnOccurrenceBackToTheSeriesRemovesItsException() {
        val renamed = edit(start, d(12, 14), EditScope.This) { it.copy(title = "Review") }.save.single()
        val back = edit(renamed, d(12, 14), EditScope.This) { it.copy(title = "Lecture") }
        assertEquals(emptyList(), back.save.single().exceptions)
    }

    @Test fun seriesFieldsCannotChangeForOneOccurrence() {
        assertFailsWith<ValidationException> { edit(start, d(12, 14), EditScope.This) { it.copy(kind = EventKind.Exam) } }
        assertFailsWith<ValidationException> { edit(start, d(12, 14), EditScope.This) { it.copy(recurrence = null) } }
    }

    @Test fun anUnchangedEditWritesNothing() {
        assertTrue(edit(start, d(12, 14), EditScope.All) { it }.isEmpty)
    }

    // All events

    @Test fun changesToAllReachOccurrencesExceptWhatTheyChangedThemselves() {
        val renamed = edit(start, d(12, 14), EditScope.This) { it.copy(title = "Review") }.save.single()
        val write = edit(renamed, d(12, 21), EditScope.All) { it.copy(title = "Algebra", location = "B2") }
        assertEquals("Algebra", write.save.single().event.title)
        val dec14 = seen(write).single { it.occurrenceDate == d(12, 14) }
        assertEquals("Review" to "B2", dec14.title to dec14.location)
    }

    @Test fun movingAllOccurrencesByADayMovesTheSeriesAndItsExceptions() {
        val cancelled = planEventDelete(start, d(12, 21), EditScope.This, now).save.single()
        val write = edit(cancelled, d(12, 14), EditScope.All) { it.copy(slot = it.slot.copy(date = d(12, 15))) }
        val saved = write.save.single()
        assertEquals(d(12, 8), saved.event.date) // the series now starts on Tuesday
        assertEquals(listOf(d(12, 22)), saved.exceptions.map { it.occurrenceDate }) // the cancellation moved too
        assertEquals(listOf(d(12, 8), d(12, 15), d(12, 29), d(1, 5, 2027)), seen(write).map { it.date })
    }

    @Test fun movingAllOccurrencesMovesChosenWeekdaysToo() {
        val twiceAWeek = EventSnapshot(lecture.copy(recurrence = RecurrenceRule(Frequency.Weekly, weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY))))
        val write = edit(twiceAWeek, d(12, 14), EditScope.All) { it.copy(slot = it.slot.copy(date = d(12, 15))) }
        assertEquals(setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY), write.save.single().event.recurrence!!.weekdays)
    }

    @Test fun newTimesForAllReplaceAMovedOccurrencesTimesOnlyIfItWasTheOneEdited() {
        val moved = edit(start, d(12, 14), EditScope.This) { it.copy(slot = EventSlot(d(12, 14), LocalTime(15, 0), LocalTime(16, 0))) }.save.single()
        val write = edit(moved, d(12, 14), EditScope.All) { it.copy(slot = EventSlot(d(12, 14), LocalTime(11, 0), LocalTime(12, 0))) }
        assertTrue(seen(write).all { it.slot.start == LocalTime(11, 0) })
        assertEquals(emptyList(), write.save.single().exceptions)
    }

    @Test fun stoppingTheRepeatLeavesThisOccurrenceAsAOneOff() {
        val write = edit(start, d(12, 21), EditScope.All) { it.copy(recurrence = null) }
        assertEquals(listOf(d(12, 21)), seen(write).map { it.date })
    }

    // This and following

    @Test fun changingFollowingSplitsTheSeriesAndMovesLaterExceptions() {
        val withExceptions = EventSnapshot(
            lecture,
            listOf(
                EventException("lecture", d(12, 14), EventOverride(title = "Review")),
                EventException("lecture", d(12, 28), null),
            ),
        )
        val write = edit(withExceptions, d(12, 21), EditScope.Following) { it.copy(slot = EventSlot(d(12, 21), LocalTime(11, 0), LocalTime(12, 0))) }
        val (head, tail) = write.save
        assertEquals(d(12, 20), head.event.recurrence!!.until)
        assertEquals(listOf(d(12, 14)), head.exceptions.map { it.occurrenceDate })
        assertEquals("new1" to d(12, 21), tail.event.id to tail.event.date)
        assertEquals(listOf(EventException("new1", d(12, 28), null)), tail.exceptions)
        assertEquals(
            listOf(d(12, 7) to 9, d(12, 14) to 9, d(12, 21) to 11, d(1, 4, 2027) to 11),
            seen(write).map { it.date to it.slot.start!!.hour },
        )
    }

    @Test fun followingFromTheFirstOccurrenceIsTheWholeSeries() {
        val write = edit(start, d(12, 7), EditScope.Following) { it.copy(title = "Algebra") }
        assertEquals(listOf("lecture"), write.save.map { it.event.id })
    }

    // One-off events

    @Test fun aOneOffBecomesExactlyTheEditAndGivingItARepeatAnchorsTheRule() {
        val dentist = EventSnapshot(lecture.copy(id = "dentist", title = "Dentist", date = d(12, 13), recurrence = null))
        val write = edit(dentist, d(12, 13), EditScope.This) { it.copy(recurrence = RecurrenceRule(Frequency.Weekly, weekdays = setOf(DayOfWeek.MONDAY))) }
        assertEquals(d(12, 14), write.save.single().event.date) // Sunday → first Monday
        assertFailsWith<ValidationException> {
            edit(dentist, d(12, 13), EditScope.This) { it.copy(slot = EventSlot(d(12, 13), ten, nine)) }
        }
    }

    // Deleting

    @Test fun deletingOneFollowingOrAll() {
        val one = planEventDelete(start, d(12, 14), EditScope.This, now)
        assertEquals(listOf(d(12, 7), d(12, 21)), seen(one).map { it.date }.take(2))

        val following = planEventDelete(start, d(12, 21), EditScope.Following, now)
        assertEquals(listOf(d(12, 7), d(12, 14)), seen(following).map { it.date })

        assertEquals(listOf("lecture"), planEventDelete(start, d(12, 21), EditScope.All, now).delete)
        assertEquals(listOf("lecture"), planEventDelete(start, d(12, 7), EditScope.Following, now).delete)
    }

    @Test fun cancellingTheLastRemainingOccurrenceDeletesTheEvent() {
        val twoWeeks = EventSnapshot(lecture.copy(recurrence = RecurrenceRule(Frequency.Weekly, until = d(12, 14))))
        val first = planEventDelete(twoWeeks, d(12, 7), EditScope.This, now).save.single()
        assertEquals(listOf("lecture"), planEventDelete(first, d(12, 14), EditScope.This, now).delete)
    }
}
