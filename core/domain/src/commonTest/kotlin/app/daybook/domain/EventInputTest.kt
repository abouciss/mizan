package app.daybook.domain

import app.daybook.domain.model.Frequency
import app.daybook.domain.model.RecurrenceRule
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class EventInputTest {
    private val today = LocalDate(2026, 12, 12) // Saturday
    private val shown = LocalDate(2026, 12, 16) // the day the calendar is showing

    private fun parse(text: String) = parseEventDraft(text, today, shown) { tag -> "c-$tag".takeIf { tag == "alg" } }

    @Test fun aWholeClassInOneLine() {
        assertEquals(
            EventDraft("Algebra lecture", LocalDate(2026, 12, 14), LocalTime(9, 0), LocalTime(10, 30), "c-alg", RecurrenceRule(Frequency.Weekly)),
            parse("Algebra lecture mon 9:00-10:30 every week #alg"),
        )
    }

    @Test fun aStartAloneLastsAnHourAndATimeAloneIsOnTheShownDay() {
        val dentist = parse("Dentist fri 14:00")!!
        assertEquals(Triple(LocalDate(2026, 12, 18), LocalTime(14, 0), LocalTime(15, 0)), Triple(dentist.date, dentist.start, dentist.end))
        val office = parse("Office hours 9am to 11am")!!
        assertEquals(Triple(shown, LocalTime(9, 0), LocalTime(11, 0)), Triple(office.date, office.start, office.end))
        assertEquals(shown, parse("Call 16:30")!!.date)
    }

    @Test fun noTimeMeansAllDayAndNumbersStayInTheTitle() {
        val reading = parse("Reading week 15 feb")!!
        assertEquals("Reading week" to LocalDate(2027, 2, 15), reading.title to reading.date)
        assertNull(reading.start)
        assertEquals("Chapters 3-5 review", parse("Chapters 3-5 review")!!.title)
        assertEquals("Plan !! ~1h", parse("Plan !! ~1h")!!.title) // task markers mean nothing here
    }

    @Test fun aLateStartHasNoDefaultEndPastMidnight() {
        assertEquals(LocalTime(23, 30) to null, parse("Stargazing 23:30")!!.let { it.start to it.end })
    }
}
