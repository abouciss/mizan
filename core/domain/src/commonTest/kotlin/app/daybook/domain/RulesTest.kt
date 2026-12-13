package app.daybook.domain

import app.daybook.domain.model.CalendarEvent
import app.daybook.domain.model.EventKind
import app.daybook.domain.model.Frequency
import app.daybook.domain.model.RecurrenceRule
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Instant

class RulesTest {
    private val monday = LocalDate(2026, 12, 14)

    private fun event(date: LocalDate = monday, recurrence: RecurrenceRule? = null, start: LocalTime? = null, end: LocalTime? = null) =
        CalendarEvent("e", "Lecture", EventKind.Class, date, start, end, recurrence = recurrence, createdAt = Instant.fromEpochMilliseconds(0))

    @Test fun validation() {
        validateEvent(event(start = LocalTime(9, 0), end = LocalTime(10, 0)))
        assertFailsWith<ValidationException> { validateEvent(event(start = LocalTime(10, 0), end = LocalTime(10, 0))) }
        assertFailsWith<ValidationException> { validateEvent(event(end = LocalTime(10, 0))) }
        assertFailsWith<ValidationException> {
            validateEvent(event(recurrence = RecurrenceRule(Frequency.Weekly, until = LocalDate(2026, 12, 1))))
        }
        assertFailsWith<ValidationException> { validateStudyMinutes(0, null) }
        assertFailsWith<ValidationException> { validateStudyMinutes(30, -1) }
        assertEquals(null, normalizeOptional("   "))
        assertFailsWith<ValidationException> { requireTitle("  ") }
    }
}
