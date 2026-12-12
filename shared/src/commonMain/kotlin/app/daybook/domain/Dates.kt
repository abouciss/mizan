package app.daybook.domain

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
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

private val Month.short get() = monthShort[number - 1]
private val DayOfWeek.short get() = dayShort[isoDayNumber - 1]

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

/** Unambiguous date for previews: "Fri 18 Dec", with year if not this year. */
fun formatDate(date: LocalDate, today: LocalDate): String {
    val base = "${date.dayOfWeek.short} ${date.day} ${date.month.short}"
    return if (date.year == today.year) base else "$base ${date.year}"
}

/** Screen subtitle: "Saturday 12 December". */
fun formatLongDate(date: LocalDate): String =
    "${dayLong[date.dayOfWeek.isoDayNumber - 1]} ${date.day} ${monthLong[date.month.number - 1]}"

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

/** What the user typed into a quick-add field: a title and an optional trailing date. */
data class TaskDraft(val title: String, val dueDate: LocalDate?)

private val connectors = setOf("due", "on", "by")

/**
 * Splits "Essay draft due fri" into a title and a due date. Only a date at the end
 * of the text is recognised, optionally introduced by "due", "on" or "by"; the
 * longest such phrase wins. Text that is only a date stays a title.
 */
fun parseTaskDraft(input: String, today: LocalDate): TaskDraft? {
    val words = input.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return null
    for (length in minOf(3, words.size - 1) downTo 1) {
        val date = parseDate(words.takeLast(length).joinToString(" "), today) ?: continue
        var titleWords = words.dropLast(length)
        if (titleWords.size > 1 && titleWords.last().lowercase() in connectors) titleWords = titleWords.dropLast(1)
        return TaskDraft(titleWords.joinToString(" "), date)
    }
    return TaskDraft(words.joinToString(" "), null)
}
