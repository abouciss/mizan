package app.daybook.domain

import app.daybook.domain.model.Frequency
import app.daybook.domain.model.Priority
import app.daybook.domain.model.RecurrenceRule
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DatesTest {
    // A Saturday.
    private val today = LocalDate(2026, 12, 12)

    @Test fun relativeWords() {
        assertEquals(today, parseDate("today", today))
        assertEquals(LocalDate(2026, 12, 13), parseDate("Tomorrow", today))
        assertEquals(LocalDate(2026, 12, 13), parseDate("tmr", today))
    }

    @Test fun weekdayMeansNextOccurrenceAfterToday() {
        assertEquals(LocalDate(2026, 12, 18), parseDate("fri", today))
        assertEquals(LocalDate(2026, 12, 14), parseDate("monday", today))
        // Today is Saturday: "sat" is a week away, not today.
        assertEquals(LocalDate(2026, 12, 19), parseDate("sat", today))
        assertEquals(LocalDate(2026, 12, 14), parseDate("next week", today))
    }

    @Test fun offsets() {
        assertEquals(LocalDate(2026, 12, 15), parseDate("in 3 days", today))
        assertEquals(LocalDate(2026, 12, 15), parseDate("3d", today))
        assertEquals(LocalDate(2026, 12, 26), parseDate("2w", today))
        assertNull(parseDate("3 days", today))
    }

    @Test fun dayMonthFormsRollToNextYearWhenPassed() {
        assertEquals(LocalDate(2026, 12, 20), parseDate("20 dec", today))
        assertEquals(LocalDate(2026, 12, 20), parseDate("Dec 20", today))
        assertEquals(LocalDate(2027, 1, 5), parseDate("5 jan", today))
        assertEquals(LocalDate(2027, 3, 3), parseDate("3/3", today))
        assertEquals(LocalDate(2026, 12, 12), parseDate("12.12", today))
        assertEquals(LocalDate(2028, 2, 1), parseDate("1/2/2028", today))
        assertEquals(LocalDate(2027, 6, 1), parseDate("2027-06-01", today))
    }

    @Test fun rejectsInvalidAndUnknown() {
        assertNull(parseDate("31/2", today))
        assertNull(parseDate("30 feb", today))
        assertNull(parseDate("chapter 4", today))
        assertNull(parseDate("tom", today))
        assertNull(parseDate("", today))
    }

    @Test fun leapDayWithoutYearFindsNextLeapYearOnlyIfNextYearIsLeap() {
        // 2027 is not a leap year, so 29 Feb this cycle is not a valid date.
        assertNull(parseDate("29 feb", today))
        assertEquals(LocalDate(2028, 2, 29), parseDate("29 feb 2028", today))
    }

    @Test fun editableFormatRoundTrips() {
        val past = LocalDate(2026, 11, 3)
        assertEquals(past, parseDate(formatEditableDate(past), today))
    }

    @Test fun relativeFormatting() {
        assertEquals("Today", formatRelativeDate(today, today))
        assertEquals("Tomorrow", formatRelativeDate(LocalDate(2026, 12, 13), today))
        assertEquals("Yesterday", formatRelativeDate(LocalDate(2026, 12, 11), today))
        assertEquals("Fri", formatRelativeDate(LocalDate(2026, 12, 18), today))
        assertEquals("19 Dec", formatRelativeDate(LocalDate(2026, 12, 19), today))
        assertEquals("2 Jan 2027", formatRelativeDate(LocalDate(2027, 1, 2), today))
        assertEquals("Saturday 12 December", formatLongDate(today))
        assertEquals("Fri 18 Dec", formatDate(LocalDate(2026, 12, 18), today))
    }

    @Test fun draftTakesTrailingDate() {
        assertEquals(TaskDraft("Essay draft", LocalDate(2026, 12, 18)), parseTaskDraft("Essay draft due fri", today))
        assertEquals(TaskDraft("Lab report", LocalDate(2026, 12, 20)), parseTaskDraft("Lab report 20 dec", today))
        assertEquals(TaskDraft("Revise", LocalDate(2026, 12, 15)), parseTaskDraft("Revise in 3 days", today))
        assertEquals(TaskDraft("Pay rent", LocalDate(2026, 12, 13)), parseTaskDraft("Pay rent by tomorrow", today))
    }

    @Test fun draftReadsPriorityMarksAnywhere() {
        assertEquals(TaskDraft("Essay", LocalDate(2026, 12, 18), Priority.High), parseTaskDraft("Essay !!! fri", today))
        assertEquals(TaskDraft("Essay", LocalDate(2026, 12, 18), Priority.Medium), parseTaskDraft("!! Essay due fri", today))
        assertEquals(TaskDraft("Call", null, Priority.Low), parseTaskDraft("Call !", today))
        // Exclamation inside a word is just text.
        assertEquals(TaskDraft("Wow!", null), parseTaskDraft("Wow!", today))
        assertNull(parseTaskDraft("!!", today))
    }

    @Test fun timesUseTwentyFourHourClock() {
        assertEquals("09:05", formatTime(LocalTime(9, 5)))
        assertEquals("14:00–15:30", formatTimeRange(LocalTime(14, 0), LocalTime(15, 30)))
        assertEquals("08:00", formatTimeRange(LocalTime(8, 0), null))
        assertEquals("Mon 14", formatWeekdayAndDay(LocalDate(2026, 12, 14)))
    }

    @Test fun draftWithoutDateKeepsWholeTitle() {
        assertEquals(TaskDraft("Read chapter 4", null), parseTaskDraft("  Read   chapter 4 ", today))
        assertEquals(TaskDraft("Call tom", null), parseTaskDraft("Call tom", today))
        // A lone date word is a title, not an empty task.
        assertEquals(TaskDraft("friday", null), parseTaskDraft("friday", today))
        assertNull(parseTaskDraft("   ", today))
    }

    @Test fun relativeDatesReadInsideSentences() {
        assertEquals("today", formatRelativeDateInSentence(today, today))
        assertEquals("tomorrow", formatRelativeDateInSentence(LocalDate(2026, 12, 13), today))
        assertEquals("yesterday", formatRelativeDateInSentence(LocalDate(2026, 12, 11), today))
        assertEquals("Wed", formatRelativeDateInSentence(LocalDate(2026, 12, 16), today))
        assertEquals("25 Dec", formatRelativeDateInSentence(LocalDate(2026, 12, 25), today))
    }

    @Test fun dateWithOptionalTime() {
        assertEquals("Fri 18 Dec", formatDateTime(LocalDate(2026, 12, 18), null, today))
        assertEquals("Fri 18 Dec 14:00", formatDateTime(LocalDate(2026, 12, 18), LocalTime(14, 0), today))
        assertEquals("Fri 1 Jan 2027 09:05", formatDateTime(LocalDate(2027, 1, 1), LocalTime(9, 5), today))
    }

    @Test fun repeatFieldStopsOrReadsARule() {
        listOf("", "  ", "never", "None", " no ").forEach { assertEquals(RepeatInput.Stop, parseRepeatInput(it, today), "“$it”") }
        assertEquals(RepeatInput.Rule(RecurrenceRule(Frequency.Weekly, weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY))), parseRepeatInput("every mon, thu", today))
        assertNull(parseRepeatInput("now and then", today))
    }

    @Test fun isoWeeksStartOnMondayAndFollowTheFirstThursday() {
        assertEquals(51, isoWeekNumber(LocalDate(2026, 12, 15)))
        assertEquals(53, isoWeekNumber(LocalDate(2027, 1, 1))) // Friday, still in 2026's last week
        assertEquals(1, isoWeekNumber(LocalDate(2025, 12, 29))) // Monday of 2026's first week
        assertEquals(1, isoWeekNumber(LocalDate(2026, 1, 4))) // its Sunday
        assertEquals(2, isoWeekNumber(LocalDate(2026, 1, 5)))
    }
}
