package app.daybook.domain

import app.daybook.domain.model.CalendarEvent
import kotlinx.datetime.LocalTime

/*
 * Domain rules shared by every repository and screen. Repositories enforce them on
 * write, so invalid data never reaches the database.
 */

/** Trims a title and collapses inner whitespace; null if nothing is left. */
fun normalizeTitle(raw: String): String? =
    raw.trim().replace(Regex("\\s+"), " ").takeIf { it.isNotEmpty() }

/** Optional free text: trimmed, and blank becomes null. */
fun normalizeOptional(raw: String?): String? = raw?.trim()?.takeIf { it.isNotEmpty() }

/** Thrown by repositories when a write would break a domain rule. */
class ValidationException(message: String) : IllegalArgumentException(message)

fun requireValid(condition: Boolean, message: () -> String) {
    if (!condition) throw ValidationException(message())
}

fun requireTitle(raw: String, what: String = "It"): String =
    normalizeTitle(raw) ?: throw ValidationException("$what needs a title.")

/**
 * A time range within a day: an end needs a start, and must come after it.
 * Ranges that cross midnight aren't supported; split them into two events.
 */
fun validateTimeRange(start: LocalTime?, end: LocalTime?) {
    requireValid(end == null || start != null) { "An end time needs a start time." }
    requireValid(start == null || end == null || end > start) { "The end time must be after the start time." }
}

fun validateEvent(event: CalendarEvent) {
    requireTitle(event.title, "An event")
    validateTimeRange(event.start, event.end)
    val until = event.recurrence?.until
    requireValid(until == null || until >= event.date) { "A repeating event can't end before it starts." }
}

fun validateStudyMinutes(planned: Int, logged: Int?) {
    requireValid(planned in 1..24 * 60) { "A study session must be between 1 minute and 24 hours." }
    requireValid(logged == null || logged in 0..24 * 60) { "Logged time must be between 0 minutes and 24 hours." }
}
