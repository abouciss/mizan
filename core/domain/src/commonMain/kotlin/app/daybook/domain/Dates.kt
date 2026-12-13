package app.daybook.domain

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.Month
import kotlinx.datetime.daysUntil
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.number
import kotlinx.datetime.plus

/*
 * The single place where dates become text and text becomes dates, so every
 * screen formats and reads them the same way. Day-month order throughout.
 */

private val monthShort = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
private val monthLong = listOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December",
)
private val dayShort = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
private val dayLong = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

internal val Month.short get() = monthShort[number - 1]
internal val DayOfWeek.short get() = dayShort[isoDayNumber - 1]

/** "Mon". */
fun formatWeekday(day: DayOfWeek): String = day.short

/**
 * Compact relative date for list columns: Today, Tomorrow, Yesterday, a weekday
 * within the coming week, otherwise "18 Dec" (with year if not this year).
 */
fun formatRelativeDate(date: LocalDate, today: LocalDate): String {
    val days = today.daysUntil(date)
    return when {
        days == 0 -> "Today"
        days == 1 -> "Tomorrow"
        days == -1 -> "Yesterday"
        days in 2..6 -> date.dayOfWeek.short
        date.year == today.year -> "${date.day} ${date.month.short}"
        else -> "${date.day} ${date.month.short} ${date.year}"
    }
}

/** Relative date that reads inside a sentence: "today", "tomorrow", "Fri", "18 Dec". */
fun formatRelativeDateInSentence(date: LocalDate, today: LocalDate): String =
    if (today.daysUntil(date) in -1..1) formatRelativeDate(date, today).lowercase() else formatRelativeDate(date, today)

/** Untimed deadlines count as due by the end of their day. */
val EndOfDay: LocalTime = LocalTime(23, 59, 59)

/** Unambiguous date for previews: "Fri 18 Dec", with year if not this year. */
fun formatDate(date: LocalDate, today: LocalDate): String {
    val base = "${date.dayOfWeek.short} ${date.day} ${date.month.short}"
    return if (date.year == today.year) base else "$base ${date.year}"
}

/** A date with its time if it has one: "Fri 18 Dec 14:00". */
fun formatDateTime(date: LocalDate, time: LocalTime?, today: LocalDate): String =
    formatDate(date, today) + (time?.let { " " + formatTime(it) } ?: "")

/** Weekday and day of month: "Mon 14". For lists already scoped to a week. */
fun formatWeekdayAndDay(date: LocalDate): String = "${date.dayOfWeek.short} ${date.day}"

/** Screen subtitle: "Saturday 12 December". */
fun formatLongDate(date: LocalDate): String =
    "${dayLong[date.dayOfWeek.isoDayNumber - 1]} ${date.day} ${monthLong[date.month.number - 1]}"

/**
 * The ISO 8601 week number (1–53): weeks start on Monday, and week 1 is the one with
 * the year's first Thursday, so 29 December can be in week 1 and 1 January in week 53.
 */
fun isoWeekNumber(date: LocalDate): Int {
    val thursday = date.plus(DayOfWeek.THURSDAY.isoDayNumber - date.dayOfWeek.isoDayNumber, DateTimeUnit.DAY)
    return (thursday.dayOfYear - 1) / 7 + 1
}

/** 24-hour clock time with a leading zero: "09:05". */
fun formatTime(time: LocalTime): String =
    "${time.hour.toString().padStart(2, '0')}:${time.minute.toString().padStart(2, '0')}"

/** "09:00–10:30", or just the start when there is no end. */
fun formatTimeRange(start: LocalTime, end: LocalTime?): String =
    if (end == null) formatTime(start) else "${formatTime(start)}–${formatTime(end)}"

/** Text put in an edit field for an existing date; [parseDate] reads it back exactly. */
fun formatEditableDate(date: LocalDate): String = "${date.day} ${date.month.short} ${date.year}"

/**
 * Reads a date typed by the user, relative to [today]. Accepts:
 * - today, tomorrow (tmr, tmrw; not "tom", which is also a name)
 * - weekday names (mon, monday…): the next such day after today
 * - next week (next Monday), in N days / in N weeks, Nd, Nw
 * - 18 dec, dec 18, 18 december, optionally with a year
 * - 18/12, 18.12, 18/12/2027
 * - 2026-12-18
 * A date without a year that has already passed this year means next year.
 * Returns null if the text isn't a date this function understands, or is invalid.
 */
fun parseDate(text: String, today: LocalDate): LocalDate? {
    val input = text.trim().lowercase().replace(Regex("\\s+"), " ")
    if (input.isEmpty()) return null

    when (input) {
        "today" -> return today
        "tomorrow", "tmr", "tmrw" -> return today.plus(1, DateTimeUnit.DAY)
        "next week" -> return nextWeekday(today, DayOfWeek.MONDAY)
    }
    weekdayFor(input)?.let { return nextWeekday(today, it) }

    Regex("""(?:in )?(\d{1,3}) ?(d|day|days|w|wk|week|weeks)""").matchEntire(input)?.let { m ->
        if (!input.startsWith("in ") && m.groupValues[2].length > 2) return null // "3 days" alone is not a date
        val n = m.groupValues[1].toInt()
        val unit = if (m.groupValues[2].startsWith("d")) DateTimeUnit.DAY else DateTimeUnit.WEEK
        return today.plus(n, unit)
    }

    Regex("""(\d{4})-(\d{2})-(\d{2})""").matchEntire(input)?.let { m ->
        return dateOrNull(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
    }

    Regex("""(\d{1,2})[/.](\d{1,2})(?:[/.](\d{4}))?""").matchEntire(input)?.let { m ->
        return resolveDayMonth(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toIntOrNull(), today)
    }

    val dayFirst = Regex("""(\d{1,2}) ([a-z]+)(?: (\d{4}))?""").matchEntire(input)
    val monthFirst = Regex("""([a-z]+) (\d{1,2})(?: (\d{4}))?""").matchEntire(input)
    val (day, monthName, year) = when {
        dayFirst != null -> Triple(dayFirst.groupValues[1], dayFirst.groupValues[2], dayFirst.groupValues[3])
        monthFirst != null -> Triple(monthFirst.groupValues[2], monthFirst.groupValues[1], monthFirst.groupValues[3])
        else -> return null
    }
    val month = monthFor(monthName) ?: return null
    return resolveDayMonth(day.toInt(), month, year.toIntOrNull(), today)
}

private fun resolveDayMonth(day: Int, month: Int, year: Int?, today: LocalDate): LocalDate? {
    if (year != null) return dateOrNull(year, month, day)
    val thisYear = dateOrNull(today.year, month, day)
    return if (thisYear != null && thisYear >= today) thisYear else dateOrNull(today.year + 1, month, day)
}

private fun dateOrNull(year: Int, month: Int, day: Int): LocalDate? =
    if (month in 1..12 && day in 1..31) runCatching { LocalDate(year, month, day) }.getOrNull() else null

private fun nextWeekday(today: LocalDate, target: DayOfWeek): LocalDate {
    val ahead = (target.isoDayNumber - today.dayOfWeek.isoDayNumber).mod(7).let { if (it == 0) 7 else it }
    return today.plus(ahead, DateTimeUnit.DAY)
}

private fun weekdayFor(word: String): DayOfWeek? {
    if (word.length < 3) return null
    val index = dayLong.indexOfFirst { it.lowercase().startsWith(word) }
    return if (index >= 0) DayOfWeek.entries.first { it.isoDayNumber == index + 1 } else null
}

private fun monthFor(word: String): Int? {
    if (word.length < 3) return null
    val index = monthLong.indexOfFirst { it.lowercase().startsWith(word) || (word == "sept" && it == "September") }
    return if (index >= 0) index + 1 else null
}

/** A date with an optional time, as typed into a due field: "fri", "fri 14:00", "14:00". */
data class Due(val date: LocalDate, val time: LocalTime?)

/**
 * Reads a due date with an optional trailing time. A time on its own means today.
 * Returns null if the text isn't understood.
 */
fun parseDue(text: String, today: LocalDate): Due? {
    val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return null
    val time = parseTime(words.last())
    val dateWords = if (time != null) words.dropLast(1).let { if (it.lastOrNull()?.lowercase() == "at") it.dropLast(1) else it } else words
    val date = if (dateWords.isEmpty()) today else parseDate(dateWords.joinToString(" "), today) ?: return null
    return Due(date, time)
}

/** Text put in a due field for an existing value; [parseDue] reads it back exactly. */
fun formatEditableDue(date: LocalDate, time: LocalTime?): String =
    formatEditableDate(date) + (time?.let { " " + formatTime(it) } ?: "")

/**
 * Reads a clock time: 14:00, 9:30, 9am, 9:30pm, 12pm (noon), 12am (midnight).
 * Bare numbers are not times ("Read 3 chapters").
 */
fun parseTime(text: String): LocalTime? {
    val input = text.trim().lowercase()
    Regex("""(\d{1,2}):(\d{2})""").matchEntire(input)?.let { m ->
        val (h, min) = m.destructured
        return timeOrNull(h.toInt(), min.toInt())
    }
    Regex("""(\d{1,2})(?::(\d{2}))?(am|pm)""").matchEntire(input)?.let { m ->
        val hour12 = m.groupValues[1].toInt()
        if (hour12 !in 1..12) return null
        val hour = hour12 % 12 + if (m.groupValues[3] == "pm") 12 else 0
        return timeOrNull(hour, m.groupValues[2].ifEmpty { "0" }.toInt())
    }
    return null
}

private fun timeOrNull(hour: Int, minute: Int) = if (hour in 0..23 && minute in 0..59) LocalTime(hour, minute) else null

/** Longest estimate Daybook accepts: a day. */
const val MaxEstimateMinutes = 24 * 60

/**
 * Reads a duration: 45m, 45min, 1h, 1h30, 1h30m, 1.5h, 90 (minutes).
 * Returns null for anything else, zero, or more than [max].
 */
fun parseDuration(text: String, max: Int = MaxEstimateMinutes): Int? {
    val input = text.trim().lowercase().removePrefix("~").replace(" ", "")
    val minutes = Regex("""(\d+)(?:m|min|mins)?""").matchEntire(input)?.groupValues?.get(1)?.toIntOrNull()
        ?: Regex("""(\d+)h(?:(\d{1,2})(?:m|min)?)?""").matchEntire(input)?.let { m ->
            m.groupValues[1].toInt() * 60 + (m.groupValues[2].toIntOrNull() ?: 0)
        }
        ?: Regex("""(\d+)[.,](\d)h""").matchEntire(input)?.let { m ->
            m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt() * 6
        }
    return minutes?.takeIf { it in 1..max }
}

/** "45m", "1h", "1h 30m". */
fun formatDuration(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h == 0 -> "${m}m"
        m == 0 -> "${h}h"
        else -> "${h}h ${m}m"
    }
}

/**
 * Due label for list rows: "Today", "Fri", "18 Dec", with the time when there is one
 * ("Fri 14:00"). [dateImplied] drops the date when the section already says it.
 */
fun formatDue(date: LocalDate, time: LocalTime?, today: LocalDate, dateImplied: Boolean = false): String? {
    val day = if (dateImplied) null else formatRelativeDate(date, today)
    return listOfNotNull(day, time?.let(::formatTime)).joinToString(" ").ifEmpty { null }
}

/** Timestamp for record details: "today 11:05", "Fri 18 Dec 09:30", with year if not this year. */
fun formatTimestamp(at: LocalDateTime, today: LocalDate): String {
    val day = if (at.date == today) "today" else formatDate(at.date, today)
    return "$day ${formatTime(at.time)}"
}

/** "December 2026". */
fun formatMonthYear(date: LocalDate): String = "${monthLong[date.month.number - 1]} ${date.year}"

/** A span of days, naming the month and year once where they repeat: "14 – 20 Dec 2026", "28 Dec 2026 – 3 Jan 2027". */
fun formatDateSpan(start: LocalDate, end: LocalDate): String = when {
    start == end -> "${start.day} ${start.month.short} ${start.year}"
    start.year != end.year -> "${start.day} ${start.month.short} ${start.year} – ${end.day} ${end.month.short} ${end.year}"
    start.month != end.month -> "${start.day} ${start.month.short} – ${end.day} ${end.month.short} ${end.year}"
    else -> "${start.day} – ${end.day} ${end.month.short} ${end.year}"
}

/** Short weekday name: "Mon". */
fun formatWeekdayShort(date: LocalDate): String = date.dayOfWeek.short

/** "1 Dec" for the first of a month in a month grid, otherwise just the day number. */
fun formatMonthCellDay(date: LocalDate): String = if (date.day == 1) "${date.day} ${date.month.short}" else date.day.toString()

/** A start time with an optional end, as typed for an event: "9:00–10:30", "9am-11am", "14:00 to 15:30", "14:00". */
data class TimeRange(val start: LocalTime, val end: LocalTime?)

private val timeRangePattern = Regex("""^\s*(\S+?)\s*(?:-|–|—|\bto\b)\s*(\S+)\s*$""", RegexOption.IGNORE_CASE)

/** Reads a time range; the end must come after the start (events don't cross midnight). */
fun parseTimeRange(text: String): TimeRange? {
    parseTime(text)?.let { return TimeRange(it, null) }
    val match = timeRangePattern.matchEntire(text) ?: return null
    val start = parseTime(match.groupValues[1]) ?: return null
    val end = parseTime(match.groupValues[2]) ?: return null
    return if (end > start) TimeRange(start, end) else null
}

/**
 * A deadline in words, as it reads at [now]: "due today", "due tomorrow 17:00", "due Thu",
 * "due in 9 days", "due 3 Jan"; once passed, "overdue since 09:00", "overdue by 3 days",
 * "overdue by 2 weeks". [dateImplied] (the section already names the day) leaves only the
 * time: "due 17:00", or null without one.
 */
fun formatDueRelative(date: LocalDate, time: LocalTime?, now: LocalDateTime, dateImplied: Boolean = false): String? {
    val at = time?.let { " " + formatTime(it) }.orEmpty()
    if (isOverdue(date, time, now)) {
        val late = date.daysUntil(now.date)
        return when {
            late == 0 -> "overdue since ${formatTime(time!!)}"
            late == 1 -> "overdue by 1 day"
            late < 14 -> "overdue by $late days"
            late < 56 -> "overdue by ${late / 7} weeks"
            else -> "overdue since ${formatDate(date, now.date)}"
        }
    }
    if (dateImplied) return time?.let { "due " + formatTime(it) }
    val days = now.date.daysUntil(date)
    return when {
        days == 0 -> if (time != null) "due$at" else "due today"
        days == 1 -> "due tomorrow$at"
        days in 2..6 -> "due ${date.dayOfWeek.short}$at"
        days in 7..13 -> "due in $days days"
        date.year == now.date.year -> "due ${date.day} ${date.month.short}"
        else -> "due ${date.day} ${date.month.short} ${date.year}"
    }
}
