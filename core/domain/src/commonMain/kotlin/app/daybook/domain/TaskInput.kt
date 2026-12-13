package app.daybook.domain

import app.daybook.domain.model.Course
import app.daybook.domain.model.Frequency
import app.daybook.domain.model.Priority
import app.daybook.domain.model.RecurrenceRule
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/*
 * Reading tasks from typed text, so a whole task can be entered in one line:
 *
 *   "Problem set #algebra fri 17:00 !! ~2h"
 *   "Return books #errands sat"
 *   "Water plants every mon, thu"
 */

/** What the user typed into a quick-add field. */
data class TaskDraft(
    val title: String,
    val dueDate: LocalDate? = null,
    val priority: Priority = Priority.None,
    val dueTime: LocalTime? = null,
    val estimateMinutes: Int? = null,
    val courseId: String? = null,
    val recurrence: RecurrenceRule? = null,
    val tags: List<String> = emptyList(),
)

/** "!", "!!" and "!!!" as standalone words mark low, medium and high priority. */
private fun priorityToken(word: String): Priority? = when (word) {
    "!" -> Priority.Low
    "!!" -> Priority.Medium
    "!!!" -> Priority.High
    else -> null
}

private val connectors = setOf("due", "on", "by", "at")

/**
 * Splits quick-add text into a task. Markers may appear anywhere unless noted:
 * - priority: a standalone `!`, `!!` or `!!!` (the last wins)
 * - estimate: `~45m`, `~1h30`
 * - course: `#code` or `#name`, resolved by [resolveCourse]
 * - tags: any other `#word` (see [normalizeTag]); `#` followed by something else stays in the title
 * - repeat: `every …` (see [parseRecurrence]); `every` followed by anything else is text
 * - time: `14:00`, `9am`
 * - date: only at the end, optionally after "due", "on" or "by"
 *
 * A time without a date means [timeOnlyDate] (today unless told otherwise). Text that
 * is only markers stays a title, so nothing typed is silently lost. Returns null if
 * there is no title at all.
 *
 * @param markers read priority and estimate markers; off for things that have neither
 */
fun parseTaskDraft(
    input: String,
    today: LocalDate,
    markers: Boolean = true,
    timeOnlyDate: LocalDate = today,
    resolveCourse: (String) -> String? = { null },
): TaskDraft? {
    var words = input.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

    val priority = if (markers) words.mapNotNull(::priorityToken).lastOrNull() ?: Priority.None else Priority.None
    if (markers) words = words.filter { priorityToken(it) == null }

    var estimate: Int? = null
    if (markers) {
        words = words.filterNot { word ->
            (word.startsWith("~") && parseDuration(word) != null).also { if (it) estimate = parseDuration(word) }
        }
    }

    var courseId: String? = null
    val tags = mutableListOf<String>()
    words = words.filterNot { word ->
        if (word.length < 2 || !word.startsWith("#")) return@filterNot false
        val id = if (courseId == null) resolveCourse(word.drop(1)) else null
        when {
            id != null -> { courseId = id; true }
            else -> normalizeTag(word)?.let { tags += it } != null
        }
    }

    var recurrence: RecurrenceRule? = null
    val every = words.indexOfFirst { it.equals("every", ignoreCase = true) }
    if (every >= 0) {
        // The longest phrase from "every" that reads as a rule.
        for (end in words.size downTo every + 2) {
            val rule = parseRecurrence(words.subList(every, end).joinToString(" "), today) ?: continue
            recurrence = rule
            words = words.subList(0, every) + words.subList(end, words.size)
            break
        }
    }

    var time: LocalTime? = null
    val timeIndex = words.indexOfLast { parseTime(it) != null }
    if (timeIndex >= 0 && words.size > 1) {
        time = parseTime(words[timeIndex])
        words = words.filterIndexed { i, _ -> i != timeIndex }
        if (timeIndex > 0 && timeIndex - 1 < words.size && words[timeIndex - 1].lowercase() == "at" && words.size > 1) {
            words = words.filterIndexed { i, _ -> i != timeIndex - 1 }
        }
    }

    if (words.isEmpty()) return null
    var date: LocalDate? = null
    for (length in minOf(3, words.size - 1) downTo 1) {
        date = parseDate(words.takeLast(length).joinToString(" "), today) ?: continue
        words = words.dropLast(length)
        break
    }
    if ((date != null || time != null) && words.size > 1 && words.last().lowercase() in connectors) words = words.dropLast(1)

    return TaskDraft(
        title = words.joinToString(" "),
        dueDate = date ?: if (time != null) timeOnlyDate else null,
        priority = priority,
        dueTime = time,
        estimateMinutes = estimate,
        courseId = courseId,
        recurrence = recurrence,
        tags = normalizeTags(tags),
    )
}

/**
 * Reads a repeat rule. Accepts, with an optional "until <date>" at the end:
 * - every day / week / month / year; every 2 weeks; every other month
 * - every weekday
 * - every mon; every mon, thu; every tue and fri; every 2 weeks on mon
 * - daily, weekly, monthly, yearly, weekdays (alone, as a field value)
 * Returns null if the text isn't a rule.
 */
/** What a repeat field asks for: stop repeating (blank, "never", "none", "no"), or this rule. */
sealed interface RepeatInput {
    data object Stop : RepeatInput
    data class Rule(val rule: RecurrenceRule) : RepeatInput
}

/** Reads a repeat field; null when it is neither "stop" nor a rule Daybook understands. */
fun parseRepeatInput(text: String, today: LocalDate): RepeatInput? =
    if (text.isBlank() || text.trim().lowercase() in setOf("never", "none", "no")) RepeatInput.Stop
    else parseRecurrence(text, today)?.let(RepeatInput::Rule)

fun parseRecurrence(text: String, today: LocalDate): RecurrenceRule? {
    val input = text.trim().lowercase().replace(",", " , ").replace(Regex("\\s+"), " ").trim()
    val untilAt = input.indexOf(" until ")
    val (body, until) = if (untilAt >= 0) {
        input.substring(0, untilAt) to (parseDate(input.substring(untilAt + 7), today) ?: return null)
    } else input to null

    val rule = when (body) {
        "daily" -> RecurrenceRule(Frequency.Daily)
        "weekly" -> RecurrenceRule(Frequency.Weekly)
        "monthly" -> RecurrenceRule(Frequency.Monthly)
        "yearly", "annually" -> RecurrenceRule(Frequency.Yearly)
        "weekdays", "every weekday" -> RecurrenceRule(Frequency.Weekly, weekdays = RecurrenceRule.Weekdays)
        else -> parseEvery(body)
    } ?: return null
    return if (until != null) rule.copy(until = until) else rule
}

private fun parseEvery(body: String): RecurrenceRule? {
    val words = body.split(" ")
    if (words.firstOrNull() != "every" || words.size < 2) return null
    var rest = words.drop(1)

    var interval = 1
    when {
        rest.first() == "other" -> { interval = 2; rest = rest.drop(1) }
        rest.first().toIntOrNull() != null -> { interval = rest.first().toInt(); rest = rest.drop(1) }
    }
    if (interval !in 1..365 || rest.isEmpty()) return null

    val unit = when (rest.first()) {
        "day", "days" -> Frequency.Daily
        "week", "weeks" -> Frequency.Weekly
        "month", "months" -> Frequency.Monthly
        "year", "years" -> Frequency.Yearly
        else -> null
    }
    if (unit != null) {
        // Plural only with a number ("every 2 weeks"), singular only without.
        val plural = rest.first().endsWith("s")
        if (plural != (interval > 1 && words[1] != "other")) return null
        rest = rest.drop(1)
        if (rest.isEmpty()) return RecurrenceRule(unit, interval)
        // "every month on the 12th": the day comes from the task's date, as described.
        if (unit == Frequency.Monthly && rest.size == 3 && rest[0] == "on" && rest[1] == "the" && rest[2].matches(Regex("\\d{1,2}(st|nd|rd|th)"))) {
            return RecurrenceRule(unit, interval)
        }
        if (unit != Frequency.Weekly || rest.first() != "on") return null
        return weekdayList(rest.drop(1))?.let { RecurrenceRule(Frequency.Weekly, interval, it) }
    }
    // "every mon, thu": weekly on those days.
    if (interval != 1) return null
    return weekdayList(rest)?.let { RecurrenceRule(Frequency.Weekly, weekdays = it) }
}

/** "mon , thu", "tue and fri", "mon wed" → days; null if anything else is in the list. */
private fun weekdayList(words: List<String>): Set<DayOfWeek>? {
    val days = words.filter { it != "," && it != "and" }
    if (days.isEmpty()) return null
    return days.map { word ->
        if (word.length < 3) return null
        DayOfWeek.entries.firstOrNull { it.name.lowercase().startsWith(word) } ?: return null
    }.toSet()
}

/**
 * Finds the course a `#tag` names: an exact code or name first, otherwise the one
 * course whose code or name starts with the tag. Case, spaces and punctuation are
 * ignored, so `#math112` matches "MATH-F112"'s name or code only if unambiguous.
 */
fun matchCourse(tag: String, courses: List<Course>): Course? {
    fun String.key() = lowercase().filter { it.isLetterOrDigit() }
    val key = tag.key()
    if (key.isEmpty()) return null
    courses.firstOrNull { it.code?.key() == key || it.name.key() == key }?.let { return it }
    return courses.filter { it.code?.key()?.startsWith(key) == true || it.name.key().startsWith(key) }.singleOrNull()
}
