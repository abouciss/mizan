package app.daybook.domain

import app.daybook.domain.model.RecurrenceRule
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/*
 * Reading an event from one typed line, the same way tasks are added:
 *
 *   "Algebra lecture mon 9:00-10:30 every week #algebra"
 *   "Dentist fri 14:00"            (an hour long unless an end is given)
 *   "Reading week 15 feb"          (no time: all day)
 */

data class EventDraft(
    val title: String,
    val date: LocalDate?,
    val start: LocalTime?,
    val end: LocalTime?,
    val courseId: String?,
    val recurrence: RecurrenceRule?,
)

private val timeToken = """\d{1,2}(?::\d{2})?(?:am|pm)?"""
private val inlineRange = Regex("""(?<![\w:])($timeToken)\s*(?:-|–|—|\bto\b)\s*($timeToken)(?![\w:])""", RegexOption.IGNORE_CASE)

/**
 * Splits a line into an event: a time range anywhere ("9:00-10:30", "9am to 11am"),
 * then everything a task line understands except priority and estimate: `#course`,
 * `every …`, a start time, and a trailing date. A start without an end lasts
 * [DefaultEventMinutes]; a time without a date is on [defaultDate].
 */
fun parseEventDraft(
    input: String,
    today: LocalDate,
    defaultDate: LocalDate = today,
    resolveCourse: (String) -> String? = { null },
): EventDraft? {
    var text = input
    var range: TimeRange? = null
    for (match in inlineRange.findAll(input)) {
        val start = parseTime(match.groupValues[1]) ?: continue
        val end = parseTime(match.groupValues[2]) ?: continue
        if (end <= start) continue
        range = TimeRange(start, end)
        text = input.removeRange(match.range)
        break
    }
    val draft = parseTaskDraft(text, today, markers = false, timeOnlyDate = defaultDate, resolveCourse = resolveCourse) ?: return null
    val start = range?.start ?: draft.dueTime
    val end = range?.end ?: start?.let(::defaultEnd)
    return EventDraft(
        title = draft.title,
        date = draft.dueDate ?: if (range != null) defaultDate else null,
        start = start,
        end = end,
        courseId = draft.courseId,
        recurrence = draft.recurrence,
    )
}

/** [DefaultEventMinutes] after [start], or none if that would pass midnight. */
fun defaultEnd(start: LocalTime): LocalTime? {
    val minutes = start.minutesOfDay() + DefaultEventMinutes
    return if (minutes < MinutesPerDay) LocalTime(minutes / 60, minutes % 60) else null
}
