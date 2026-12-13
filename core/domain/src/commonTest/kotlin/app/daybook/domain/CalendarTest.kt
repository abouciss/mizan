package app.daybook.domain

import app.daybook.domain.model.CalendarEvent
import app.daybook.domain.model.EventException
import app.daybook.domain.model.EventKind
import app.daybook.domain.model.EventOverride
import app.daybook.domain.model.EventSlot
import app.daybook.domain.model.Frequency
import app.daybook.domain.model.RecurrenceRule
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

class CalendarTest {
    private val monday = LocalDate(2026, 12, 14)
    private val utc = TimeZone.UTC
    private val london = TimeZone.of("Europe/London")
    private val newYork = TimeZone.of("America/New_York")
    private val tokyo = TimeZone.of("Asia/Tokyo")
    private val weekly = RecurrenceRule(Frequency.Weekly)

    private fun event(
        title: String = "Lecture",
        date: LocalDate = monday,
        start: LocalTime? = LocalTime(9, 0),
        end: LocalTime? = LocalTime(10, 0),
        zone: TimeZone? = utc,
        recurrence: RecurrenceRule? = null,
        id: String = title,
    ) = CalendarEvent(id, title, EventKind.Class, date, start, end, if (start == null) null else zone, recurrence = recurrence, createdAt = Instant.fromEpochMilliseconds(0))

    private fun expand(vararg events: CalendarEvent, from: LocalDate, to: LocalDate = from, view: TimeZone = utc, exceptions: List<EventException> = emptyList()) =
        expandOccurrences(events.toList(), exceptions, from, to, view)

    private fun at(date: LocalDate, hour: Int, minute: Int = 0) = LocalDateTime(date, LocalTime(hour, minute))

    // Repeating

    @Test fun weeklyEventExpandsWithinRangeAndStopsAtUntilInclusive() {
        val lecture = event(recurrence = weekly.copy(until = LocalDate(2026, 12, 28)))
        assertEquals(
            listOf(LocalDate(2026, 12, 21), LocalDate(2026, 12, 28)),
            expand(lecture, from = LocalDate(2026, 12, 16), to = LocalDate(2027, 1, 31)).map { it.date },
        )
        assertEquals(emptyList(), expand(lecture, from = LocalDate(2026, 12, 1), to = LocalDate(2026, 12, 13)))
    }

    @Test fun anyRuleRepeatsAndAllDayComesFirst() {
        val standup = event("Standup", start = LocalTime(8, 0), end = LocalTime(8, 15), recurrence = RecurrenceRule(Frequency.Weekly, weekdays = RecurrenceRule.Weekdays))
        val rent = event("Rent", date = LocalDate(2026, 12, 31), start = null, recurrence = RecurrenceRule(Frequency.Monthly))
        val week = expand(standup, rent, from = LocalDate(2027, 2, 22), to = LocalDate(2027, 2, 28))
        assertEquals(5, week.count { it.title == "Standup" })
        // Monthly on the 31st: the last day of shorter months.
        assertEquals(LocalDate(2027, 2, 28), week.single { it.title == "Rent" }.date)
        assertEquals("Rent", week.last { it.date == LocalDate(2027, 2, 28) }.title)
        val friday = expand(standup, rent, from = LocalDate(2027, 12, 31))
        assertEquals(listOf("Rent", "Standup"), friday.map { it.title })
    }

    // Time zones

    @Test fun aLectureKeepsItsLocalTimeWhileViewersAbroadSeeItMoveWithDaylightSaving() {
        // 09:00 in London, seen from New York. The US changes clocks on 14 Mar 2027,
        // the UK on 28 Mar: for two weeks the gap is four hours, not five.
        val lecture = event(date = LocalDate(2027, 3, 8), zone = london, recurrence = weekly)
        val seen = expand(lecture, from = LocalDate(2027, 3, 8), to = LocalDate(2027, 3, 29), view = newYork)
        assertEquals(listOf(4, 5, 5, 4), seen.map { it.start!!.hour })
        assertTrue(seen.all { it.slot.start == LocalTime(9, 0) })
    }

    @Test fun anEventCanStartOneDayAndEndTheNextWhereTheViewerIs() {
        // 07:30–09:30 in Tokyo on Tuesday is 22:30 Monday to 00:30 Tuesday in London.
        val call = event("Call", date = LocalDate(2026, 12, 15), start = LocalTime(7, 30), end = LocalTime(9, 30), zone = tokyo)
        val onMonday = expand(call, from = monday, view = london).single()
        assertEquals(at(monday, 22, 30), onMonday.start)
        assertEquals(monday, onMonday.date)
        assertEquals(listOf(monday, LocalDate(2026, 12, 15)), onMonday.viewerDays())
        assertEquals(1, expand(call, from = LocalDate(2026, 12, 15), view = london).size)
        assertEquals(listOf(0 to 30), layoutDay(LocalDate(2026, 12, 15), listOf(onMonday)).map { it.startMinute to it.endMinute })
        assertEquals(listOf(22 * 60 + 30 to MinutesPerDay), layoutDay(monday, listOf(onMonday)).map { it.startMinute to it.endMinute })
    }

    @Test fun endingAtMidnightDoesNotReachTheNextDay() {
        val late = event("Late", start = LocalTime(23, 0), end = null) // default hour: until 00:00
        assertEquals(emptyList(), expand(late, from = monday.plusDays(1)))
        assertEquals(listOf(monday), expand(late, from = monday).single().viewerDays())
    }

    @Test fun skippedAndRepeatedClockTimesResolveToRealMoments() {
        // UK clocks jump from 01:00 to 02:00 on 28 Mar 2027: 01:30 doesn't exist there.
        val early = event("Early", date = LocalDate(2027, 3, 28), start = LocalTime(1, 30), end = LocalTime(2, 30), zone = london)
        val o = expand(early, from = LocalDate(2027, 3, 28), view = london).single()
        assertEquals(LocalTime(2, 30), o.start!!.time) // moved forward by the gap
        assertTrue(o.endsAt!! > o.startsAt!!)
    }

    @Test fun aTimedEventWithoutAZoneFloatsAtItsClockTime() {
        val floating = event(zone = null)
        assertEquals(LocalTime(9, 0), expand(floating, from = monday, view = tokyo).single().start!!.time)
        assertEquals(LocalTime(9, 0), expand(floating, from = monday, view = newYork).single().start!!.time)
    }

    // Exceptions

    @Test fun exceptionsCancelRenameAndMoveSingleOccurrences() {
        val lecture = event(date = LocalDate(2026, 12, 7), recurrence = weekly)
        val exceptions = listOf(
            EventException(lecture.id, LocalDate(2026, 12, 14), null),
            EventException(lecture.id, LocalDate(2026, 12, 21), EventOverride(title = "Review")),
            // Moved from the 28th into the next year's first week.
            EventException(lecture.id, LocalDate(2026, 12, 28), EventOverride(slot = EventSlot(LocalDate(2027, 1, 6), LocalTime(14, 0), LocalTime(15, 0)))),
        )
        val dec = expand(lecture, from = LocalDate(2026, 12, 8), to = LocalDate(2026, 12, 31), exceptions = exceptions)
        assertEquals(listOf(LocalDate(2026, 12, 21) to "Review"), dec.map { it.date to it.title })
        assertTrue(dec.single().isModified)

        val jan = expand(lecture, from = LocalDate(2027, 1, 4), to = LocalDate(2027, 1, 10), exceptions = exceptions)
        assertEquals(listOf(LocalDate(2027, 1, 4), LocalDate(2027, 1, 6)), jan.map { it.date })
        assertEquals(LocalDate(2026, 12, 28), jan[1].occurrenceDate) // still identified by its scheduled date
    }

    // Conflicts

    @Test fun overlapsAreConflictsButTouchingAndAllDayAreNot() {
        val a = event("A", start = LocalTime(9, 0), end = LocalTime(11, 0))
        val b = event("B", start = LocalTime(10, 30), end = LocalTime(12, 0))
        val c = event("C", start = LocalTime(12, 0), end = LocalTime(13, 0))
        val holiday = event("Holiday", start = null)
        val conflicts = findConflicts(expand(a, b, c, holiday, from = monday))
        assertEquals(setOf("A:$monday", "B:$monday"), conflicts.keys)
        assertEquals(listOf("B"), conflicts.getValue("A:$monday").map { it.title })
    }

    @Test fun conflictsAreJudgedInRealTimeAcrossZones() {
        // 14:00 London and 09:30 New York are the same moment in December.
        val seminar = event("Seminar", start = LocalTime(14, 0), end = LocalTime(15, 0), zone = london)
        val call = event("Call", start = LocalTime(9, 30), end = LocalTime(10, 0), zone = newYork)
        val sameClockElsewhere = event("Lunch", start = LocalTime(14, 0), end = LocalTime(15, 0), zone = tokyo)
        val conflicts = findConflicts(expand(seminar, call, sameClockElsewhere, from = monday.plusDays(-1), to = monday.plusDays(1)))
        assertEquals(listOf("Call"), conflicts.getValue("Seminar:$monday").map { it.title })
        assertTrue("Lunch:$monday" !in conflicts)
    }

    // Layout

    @Test fun overlappingEventsShareTheDayInColumns() {
        val events = listOf(
            event("A", start = LocalTime(9, 0), end = LocalTime(11, 0)),
            event("B", start = LocalTime(10, 0), end = LocalTime(12, 0)),
            event("C", start = LocalTime(11, 0), end = LocalTime(12, 0)),
            event("D", start = LocalTime(13, 0), end = LocalTime(14, 0)),
        )
        val placed = layoutDay(monday, expand(*events.toTypedArray(), from = monday)).associateBy { it.occurrence.title }
        assertEquals(0 to 2, placed.getValue("A").let { it.column to it.columns })
        assertEquals(1 to 2, placed.getValue("B").let { it.column to it.columns })
        assertEquals(0 to 2, placed.getValue("C").let { it.column to it.columns }) // reuses A's column
        assertEquals(0 to 1, placed.getValue("D").let { it.column to it.columns })
    }

    // Views and navigation

    @Test fun viewsCoverWholeWeeksStartingMonday() {
        assertEquals(monday, LocalDate(2026, 12, 20).startOfWeek()) // Sunday belongs to the week before
        assertEquals(monday to LocalDate(2026, 12, 20), visibleRange(CalendarView.Week, LocalDate(2026, 12, 17)))
        // December 2026 starts on a Tuesday and ends on a Thursday.
        assertEquals(LocalDate(2026, 11, 30) to LocalDate(2027, 1, 3), visibleRange(CalendarView.Month, LocalDate(2026, 12, 12)))
        // February 2027 starts on a Monday and is exactly four weeks.
        assertEquals(LocalDate(2027, 2, 1) to LocalDate(2027, 2, 28), visibleRange(CalendarView.Month, LocalDate(2027, 2, 10)))
    }

    @Test fun steppingMovesByTheViewsUnit() {
        assertEquals(LocalDate(2026, 12, 15), stepAnchor(CalendarView.Day, monday, 1))
        assertEquals(LocalDate(2026, 12, 7), stepAnchor(CalendarView.Week, monday, -1))
        assertEquals(LocalDate(2027, 2, 28), stepAnchor(CalendarView.Month, LocalDate(2027, 1, 31), 1))
        assertEquals(LocalDate(2026, 11, 30), stepAnchor(CalendarView.Month, LocalDate(2026, 12, 30), -1))
        assertTrue(showsToday(CalendarView.Week, LocalDate(2026, 12, 20), today = monday))
    }

    @Test fun rangesAreNamedCompactly() {
        assertEquals("14 – 20 Dec 2026", formatDateSpan(monday, LocalDate(2026, 12, 20)))
        assertEquals("30 Nov – 6 Dec 2026", formatDateSpan(LocalDate(2026, 11, 30), LocalDate(2026, 12, 6)))
        assertEquals("28 Dec 2026 – 3 Jan 2027", formatDateSpan(LocalDate(2026, 12, 28), LocalDate(2027, 1, 3)))
        assertEquals("December 2026", formatMonthYear(monday))
        assertEquals(TimeRange(LocalTime(9, 0), LocalTime(10, 30)), parseTimeRange("9:00–10:30"))
        assertEquals(TimeRange(LocalTime(9, 0), LocalTime(11, 0)), parseTimeRange("9am to 11am"))
        assertEquals(TimeRange(LocalTime(14, 0), null), parseTimeRange("14:00"))
        assertEquals(null, parseTimeRange("11:00-9:00"))
    }

    @Test
    fun phoneViewsReadAroundTheirAnchor() {
        val thursday = LocalDate(2026, 12, 17)
        // Days: the anchor's week (Mon 14 – Sun 20) and one week either side.
        assertEquals(LocalDate(2026, 12, 7) to LocalDate(2026, 12, 27), visibleRange(CalendarView.Days, thursday))
        // List: six weeks from the anchor itself.
        assertEquals(thursday to LocalDate(2027, 1, 27), visibleRange(CalendarView.List, thursday))
        assertEquals(LocalDate(2026, 12, 20), stepAnchor(CalendarView.Days, thursday, 1))
        assertEquals(LocalDate(2026, 11, 5), stepAnchor(CalendarView.List, thursday, -1))
        assertTrue(showsToday(CalendarView.Days, thursday, today = thursday))
        assertTrue(!showsToday(CalendarView.List, thursday, today = LocalDate(2026, 12, 18)))
    }

    private fun LocalDate.plusDays(days: Int) = stepAnchor(CalendarView.Day, this, days)
}
