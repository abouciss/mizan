package app.daybook.domain.planning

import app.daybook.domain.MinutesPerDay
import app.daybook.domain.formatTime
import app.daybook.domain.parseTime
import kotlinx.datetime.LocalTime

/*
 * Study hours as typed: "09:00–12:00, 14:00–18:00". An end of 00:00 (or 24:00) means
 * midnight at the end of the day; an empty field means no study that day.
 */

private val windowPattern = Regex("""^\s*(\S+?)\s*(?:-|–|—|\bto\b)\s*(\S+)\s*$""", RegexOption.IGNORE_CASE)

/** Reads a day's study hours; null if any part isn't a range that ends after it starts. */
fun parseStudyWindows(text: String): List<StudyWindow>? {
    val trimmed = text.trim()
    if (trimmed.isEmpty() || trimmed.equals("none", ignoreCase = true)) return emptyList()
    return trimmed.split(",", ";").filter { it.isNotBlank() }.map { part ->
        val match = windowPattern.matchEntire(part) ?: return null
        val start = parseTime(match.groupValues[1]) ?: return null
        val endText = match.groupValues[2]
        val end = if (endText == "24:00") MinutesPerDay else (parseTime(endText) ?: return null).let { it.hour * 60 + it.minute }.takeIf { it > 0 } ?: MinutesPerDay
        val startMinute = start.hour * 60 + start.minute
        if (end <= startMinute) return null
        StudyWindow(startMinute, end)
    }.sortedBy { it.startMinute }
}

/** The text [parseStudyWindows] reads back: "09:00–12:00, 20:00–00:00"; empty for none. */
fun formatStudyWindows(windows: List<StudyWindow>): String =
    windows.sortedBy { it.startMinute }.joinToString(", ") { "${clock(it.startMinute)}–${clock(it.endMinute)}" }

private fun clock(minute: Int): String = formatTime(LocalTime((minute % MinutesPerDay) / 60, minute % 60))
