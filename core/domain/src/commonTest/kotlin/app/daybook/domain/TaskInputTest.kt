package app.daybook.domain

import app.daybook.domain.model.Course
import app.daybook.domain.model.Frequency
import app.daybook.domain.model.Priority
import app.daybook.domain.model.RecurrenceRule
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class TaskInputTest {
    private val today = LocalDate(2026, 12, 12) // Saturday
    private val friday = LocalDate(2026, 12, 18)
    private val t0 = Instant.fromEpochMilliseconds(0)
    private val courses = listOf(
        Course("alg", "Linear Algebra", "MATH-F112", null, false, t0),
        Course("his", "History of Science", "HIST-B101", null, false, t0),
        Course("phy", "Physics", null, null, false, t0),
        Course("phl", "Philosophy", null, null, false, t0),
    )

    private fun parse(text: String) = parseTaskDraft(text, today) { matchCourse(it, courses)?.id }

    @Test fun everyMarkerInOneLine() {
        assertEquals(
            TaskDraft(
                title = "Problem set",
                dueDate = friday,
                priority = Priority.Medium,
                dueTime = LocalTime(17, 0),
                estimateMinutes = 120,
                courseId = "alg",
            ),
            parse("Problem set #math fri 17:00 !! ~2h"),
        )
    }

    @Test fun markersCanComeInAnyOrder() {
        val a = parse("~45m #hist Essay outline !!! 9am due fri")
        assertEquals("Essay outline", a?.title)
        assertEquals(friday, a?.dueDate)
        assertEquals(LocalTime(9, 0), a?.dueTime)
        assertEquals(45, a?.estimateMinutes)
        assertEquals("his", a?.courseId)
        assertEquals(Priority.High, a?.priority)
    }

    @Test fun aTimeAloneMeansToday() {
        assertEquals(TaskDraft("Call home", today, dueTime = LocalTime(18, 30)), parse("Call home at 18:30"))
    }

    @Test fun hashWordsThatAreNotCoursesAreTags() {
        assertEquals(TaskDraft("Return books", tags = listOf("errands", "library")), parse("Return books #Errands #library"))
        // "ph" could be Physics or Philosophy: not a course, so a tag.
        assertEquals(TaskDraft("Notes", tags = listOf("ph")), parse("Notes #ph"))
        assertEquals("phy" to listOf("exam"), parse("Notes #phys #exam")?.let { it.courseId to it.tags })
        // Not a tag word: stays in the title.
        assertEquals("Chapter #3", parse("Chapter #3")?.title)
    }

    @Test fun repeatPhrases() {
        assertEquals(TaskDraft("Water plants", recurrence = RecurrenceRule(Frequency.Weekly, weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY))), parse("Water plants every mon, thu"))
        assertEquals(RecurrenceRule(Frequency.Daily), parse("Stretch every day")?.recurrence)
        assertEquals(RecurrenceRule(Frequency.Weekly, interval = 2), parse("Laundry every 2 weeks")?.recurrence)
        val withDate = parse("Review notes every week fri")
        assertEquals("Review notes", withDate?.title)
        assertEquals(friday, withDate?.dueDate)
        assertEquals(RecurrenceRule(Frequency.Weekly), withDate?.recurrence)
    }

    @Test fun everyFollowedByOrdinaryWordsIsJustText() {
        assertEquals(TaskDraft("Read every chapter"), parse("Read every chapter"))
    }

    @Test fun markersAloneStayATitle() {
        // Nothing typed is silently dropped.
        assertEquals(TaskDraft("14:00"), parse("14:00"))
        assertNull(parse("!! ~1h"))
    }

    @Test fun recurrenceGrammar() {
        assertEquals(RecurrenceRule(Frequency.Weekly, weekdays = RecurrenceRule.Weekdays), parseRecurrence("every weekday", today))
        assertEquals(RecurrenceRule(Frequency.Weekly, weekdays = RecurrenceRule.Weekdays), parseRecurrence("weekdays", today))
        assertEquals(RecurrenceRule(Frequency.Monthly, interval = 2), parseRecurrence("every other month", today))
        assertEquals(RecurrenceRule(Frequency.Yearly), parseRecurrence("Yearly", today))
        assertEquals(
            RecurrenceRule(Frequency.Weekly, interval = 2, weekdays = setOf(DayOfWeek.TUESDAY, DayOfWeek.FRIDAY)),
            parseRecurrence("every 2 weeks on tue and fri", today),
        )
        assertEquals(RecurrenceRule(Frequency.Daily, until = LocalDate(2027, 1, 31)), parseRecurrence("every day until 31 jan", today))
        assertNull(parseRecurrence("every 2 week", today)) // number needs the plural
        assertNull(parseRecurrence("every weeks", today))
        assertNull(parseRecurrence("every day until someday", today))
        assertNull(parseRecurrence("every month on mon", today))
        assertNull(parseRecurrence("every 0 days", today))
    }

    @Test fun times() {
        assertEquals(LocalTime(9, 5), parseTime("9:05"))
        assertEquals(LocalTime(21, 30), parseTime("9:30pm"))
        assertEquals(LocalTime(12, 0), parseTime("12pm"))
        assertEquals(LocalTime(0, 0), parseTime("12am"))
        assertNull(parseTime("24:00"))
        assertNull(parseTime("13pm"))
        assertNull(parseTime("9"))
    }

    @Test fun durations() {
        assertEquals(45, parseDuration("45m"))
        assertEquals(45, parseDuration("~45min"))
        assertEquals(60, parseDuration("1h"))
        assertEquals(90, parseDuration("1h30"))
        assertEquals(90, parseDuration("1.5h"))
        assertEquals(90, parseDuration("90"))
        assertNull(parseDuration("0m"))
        assertNull(parseDuration("25h"))
        assertNull(parseDuration("soon"))
        assertEquals("45m", formatDuration(45))
        assertEquals("2h", formatDuration(120))
        assertEquals("1h 30m", formatDuration(90))
    }

    @Test fun dueFieldReadsDateAndOptionalTime() {
        assertEquals(Due(friday, LocalTime(14, 0)), parseDue("fri 14:00", today))
        assertEquals(Due(friday, LocalTime(14, 0)), parseDue("fri at 2pm", today))
        assertEquals(Due(today, LocalTime(9, 0)), parseDue("9am", today))
        assertEquals(Due(friday, null), parseDue("18 dec", today))
        assertNull(parseDue("someday 9am", today))
        // What the field shows reads back exactly.
        assertEquals(Due(friday, LocalTime(8, 5)), parseDue(formatEditableDue(friday, LocalTime(8, 5)), today))
    }

    @Test fun dueLabels() {
        assertEquals("Today 14:00", formatDue(today, LocalTime(14, 0), today))
        assertEquals("14:00", formatDue(today, LocalTime(14, 0), today, dateImplied = true))
        assertNull(formatDue(today, null, today, dateImplied = true))
        assertEquals("Fri", formatDue(friday, null, today))
    }

    @Test fun courseMatching() {
        assertEquals("alg", matchCourse("MATH-F112", courses)?.id)
        assertEquals("alg", matchCourse("mathf112", courses)?.id)
        assertEquals("alg", matchCourse("linear", courses)?.id)
        assertEquals("his", matchCourse("History of Science", courses)?.id)
        assertNull(matchCourse("p", courses))
        assertNull(matchCourse("", courses))
    }
}
