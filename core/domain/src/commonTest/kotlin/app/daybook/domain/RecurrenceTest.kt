package app.daybook.domain

import app.daybook.domain.model.Frequency
import app.daybook.domain.model.RecurrenceRule
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RecurrenceTest {
    private fun d(month: Int, day: Int, year: Int = 2026) = LocalDate(year, month, day)
    private val saturday = d(12, 12)

    private fun RecurrenceRule.from(start: LocalDate, from: LocalDate = start, to: LocalDate) = occurrencesBetween(from, to, start)

    @Test fun dailyWithInterval() {
        val rule = RecurrenceRule(Frequency.Daily, interval = 3)
        assertEquals(listOf(d(12, 12), d(12, 15), d(12, 18)), rule.from(saturday, to = d(12, 20)))
        assertEquals(d(12, 15), rule.nextAfter(d(12, 12), saturday))
        assertEquals(d(12, 15), rule.nextAfter(d(12, 13), saturday))
    }

    @Test fun weeklyDefaultsToTheStartsWeekday() {
        val rule = RecurrenceRule(Frequency.Weekly)
        assertEquals(listOf(d(12, 12), d(12, 19), d(12, 26)), rule.from(saturday, to = d(12, 31)))
    }

    @Test fun weeklyOnSeveralDays() {
        val rule = RecurrenceRule(Frequency.Weekly, weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY))
        assertEquals(listOf(d(12, 14), d(12, 17), d(12, 21), d(12, 24)), rule.from(saturday, to = d(12, 25)))
        // The start itself is a Saturday, so it isn't an occurrence.
        assertFalse(rule.occursOn(saturday, saturday))
    }

    @Test fun everyOtherWeekKeepsItsPhase() {
        val rule = RecurrenceRule(Frequency.Weekly, interval = 2, weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY))
        val monday = d(12, 14)
        assertEquals(listOf(d(12, 14), d(12, 16), d(12, 28), d(12, 30), d(1, 11, 2027)), rule.from(monday, to = d(1, 12, 2027)))
        assertEquals(d(12, 28), rule.nextAfter(d(12, 16), monday))
    }

    @Test fun weekdaysSkipTheWeekend() {
        val rule = RecurrenceRule(Frequency.Weekly, weekdays = RecurrenceRule.Weekdays)
        assertEquals(d(12, 14), rule.firstOnOrAfter(saturday, saturday))
        assertEquals(d(12, 21), rule.nextAfter(d(12, 18), saturday))
    }

    @Test fun monthlyOnThe31stClampsToShortMonthsWithoutDrifting() {
        val rule = RecurrenceRule(Frequency.Monthly)
        val start = d(1, 31, 2027)
        assertEquals(
            listOf(d(1, 31, 2027), d(2, 28, 2027), d(3, 31, 2027), d(4, 30, 2027)),
            rule.from(start, to = d(4, 30, 2027)),
        )
        // From the clamped February date the series returns to the 31st, not the 28th.
        assertEquals(d(3, 31, 2027), rule.nextAfter(d(2, 28, 2027), start))
    }

    @Test fun everyThreeMonths() {
        val rule = RecurrenceRule(Frequency.Monthly, interval = 3)
        assertEquals(listOf(d(12, 12), d(3, 12, 2027), d(6, 12, 2027)), rule.from(saturday, to = d(7, 1, 2027)))
        assertFalse(rule.occursOn(d(1, 12, 2027), saturday))
    }

    @Test fun yearlyOnLeapDay() {
        val rule = RecurrenceRule(Frequency.Yearly)
        val start = d(2, 29, 2028)
        assertEquals(d(2, 28, 2029), rule.nextAfter(start, start))
        assertEquals(d(2, 29, 2032), rule.firstOnOrAfter(d(3, 1, 2031), start))
    }

    @Test fun untilEndsTheSeriesInclusively() {
        val rule = RecurrenceRule(Frequency.Weekly, until = d(12, 26))
        assertEquals(d(12, 26), rule.nextAfter(d(12, 19), saturday))
        assertNull(rule.nextAfter(d(12, 26), saturday))
        assertNull(rule.firstOnOrAfter(d(12, 27), saturday))
    }

    @Test fun nothingOccursBeforeTheStart() {
        val rule = RecurrenceRule(Frequency.Daily)
        assertFalse(rule.occursOn(d(12, 11), saturday))
        assertEquals(saturday, rule.firstOnOrAfter(d(12, 1), saturday))
    }

    @Test fun completingOnTimeGivesTheNextScheduledDate() {
        val rule = RecurrenceRule(Frequency.Weekly)
        assertEquals(d(12, 19), rule.nextOccurrenceOnCompletion(saturday, today = saturday, start = saturday))
        // Completed early: still the next scheduled date, not a week from today.
        assertEquals(d(12, 19), rule.nextOccurrenceOnCompletion(saturday, today = d(12, 10), start = saturday))
    }

    @Test fun completingLateSkipsMissedOccurrencesInsteadOfPilingThemUp() {
        val daily = RecurrenceRule(Frequency.Daily)
        // Due the 5th, done on the 12th: next is today, not the 6th.
        assertEquals(saturday, daily.nextOccurrenceOnCompletion(d(12, 5), today = saturday, start = d(12, 1)))
        val weekly = RecurrenceRule(Frequency.Weekly)
        // Weekly on Saturdays from 28 Nov, done three weeks late on Wednesday 16 Dec: next is Saturday 19th.
        assertEquals(d(12, 19), weekly.nextOccurrenceOnCompletion(d(11, 28), today = d(12, 16), start = d(11, 28)))
    }

    @Test fun describesRulesInPlainWords() {
        assertEquals("Every day", RecurrenceRule(Frequency.Daily).describe(saturday))
        assertEquals("Every 2 weeks on Sat", RecurrenceRule(Frequency.Weekly, 2).describe(saturday))
        assertEquals("Every weekday", RecurrenceRule(Frequency.Weekly, weekdays = RecurrenceRule.Weekdays).describe(saturday))
        assertEquals(
            "Every week on Mon, Thu until 31 Jan",
            RecurrenceRule(Frequency.Weekly, weekdays = setOf(DayOfWeek.THURSDAY, DayOfWeek.MONDAY), until = d(1, 31, 2027)).describe(saturday),
        )
        assertEquals("Every month on the 12th", RecurrenceRule(Frequency.Monthly).describe(saturday))
        assertEquals("Every month on the 1st", RecurrenceRule(Frequency.Monthly).describe(d(1, 1, 2027)))
        assertEquals("Every 3 years", RecurrenceRule(Frequency.Yearly, 3).describe(saturday))
    }

    @Test fun descriptionsReadBackAsTheSameRule() {
        val rules = listOf(
            RecurrenceRule(Frequency.Daily),
            RecurrenceRule(Frequency.Weekly, 2),
            RecurrenceRule(Frequency.Weekly, weekdays = RecurrenceRule.Weekdays),
            RecurrenceRule(Frequency.Weekly, weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY), until = d(1, 31, 2027)),
            RecurrenceRule(Frequency.Monthly),
            RecurrenceRule(Frequency.Yearly, 3),
        )
        for (rule in rules) {
            val text = rule.describe(saturday)
            val parsed = assertNotNullOrFail(parseRecurrence(text, saturday), text)
            // "Every 2 weeks on Sat" reads back with an explicit Saturday; both describe the same dates.
            assertEquals(rule.from(saturday, to = d(3, 1, 2027)), parsed.from(saturday, to = d(3, 1, 2027)), text)
        }
    }

    @Test fun invalidRulesAreRejected() {
        assertFailsWith<IllegalArgumentException> { RecurrenceRule(Frequency.Daily, interval = 0) }
        assertFailsWith<IllegalArgumentException> { RecurrenceRule(Frequency.Monthly, weekdays = setOf(DayOfWeek.MONDAY)) }
    }

    private fun <T : Any> assertNotNullOrFail(value: T?, message: String): T {
        assertTrue(value != null, "Couldn't read back “$message”")
        return value
    }
}
