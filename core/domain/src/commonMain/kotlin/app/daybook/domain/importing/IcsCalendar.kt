package app.daybook.domain.importing

import app.daybook.domain.model.Frequency
import app.daybook.domain.model.RecurrenceRule
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/**
 * One event from a calendar file, in the terms MIZAN keeps events in. A timed event's
 * times are wall-clock times in [timeZone]; an all-day event spanning several days
 * (a reading week) becomes a daily rule until its last day.
 */
data class IcsEvent(
    val title: String,
    val date: LocalDate,
    val start: LocalTime?,
    val end: LocalTime?,
    val timeZone: TimeZone?,
    val location: String?,
    val notes: String?,
    val recurrence: RecurrenceRule?,
    /** Dates the file cancels from the series. */
    val exceptDates: Set<LocalDate>,
) {
    val isAllDay: Boolean get() = start == null

    /** Every date this event covers, from its first to [through]; enough for the term's span. */
    fun dates(through: LocalDate): List<LocalDate> {
        val rule = recurrence ?: return listOf(date)
        val last = minOf(rule.until ?: through, through)
        val out = mutableListOf<LocalDate>()
        var d = date
        var guard = 0
        while (d <= last && guard++ < 3700) {
            val matches = when (rule.frequency) {
                Frequency.Daily -> (d.toEpochDays() - date.toEpochDays()) % rule.interval == 0L
                Frequency.Weekly -> ((d.toEpochDays() - date.toEpochDays()) / 7) % rule.interval == 0L &&
                    d.dayOfWeek in rule.weekdays.ifEmpty { setOf(date.dayOfWeek) }
                Frequency.Monthly -> d.day == date.day
                Frequency.Yearly -> d.day == date.day && d.month == date.month
            }
            if (matches && d !in exceptDates) out += d
            d = d.plus(1, DateTimeUnit.DAY)
        }
        return out
    }
}

/**
 * Reads iCalendar (.ics) files: what a school's calendar link or export holds. Covers
 * what such files use: all-day and timed events, time zones (named, UTC or floating),
 * weekly and other repeat rules with an end or a count, cancelled dates, and folded
 * lines and escaped text. Parts MIZAN has no use for (alarms, attendees) are skipped.
 */
object IcsCalendar {

    /** The events in [text], in file order; throws [IllegalArgumentException] if it isn't a calendar. */
    fun parse(text: String, localZone: TimeZone = TimeZone.currentSystemDefault()): List<IcsEvent> {
        val lines = unfold(text)
        require(lines.any { it.equals("BEGIN:VCALENDAR", ignoreCase = true) }) { "That isn't a calendar file." }
        val events = mutableListOf<IcsEvent>()
        var props: MutableList<Property>? = null
        var depth = 0
        for (line in lines) {
            val upper = line.uppercase()
            when {
                upper == "BEGIN:VEVENT" -> { props = mutableListOf(); depth = 0 }
                upper.startsWith("BEGIN:") && props != null -> depth++
                upper.startsWith("END:") && props != null && depth > 0 -> depth--
                upper == "END:VEVENT" -> { props?.let { p -> event(p, localZone)?.let(events::add) }; props = null }
                props != null && depth == 0 -> property(line)?.let { props.add(it) }
            }
        }
        return events
    }

    private class Property(val name: String, val params: Map<String, String>, val value: String)

    /** Joins folded lines (a continuation starts with a space or tab). */
    private fun unfold(text: String): List<String> {
        val out = mutableListOf<StringBuilder>()
        for (raw in text.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
            if ((raw.startsWith(" ") || raw.startsWith("\t")) && out.isNotEmpty()) out.last().append(raw.substring(1))
            else out += StringBuilder(raw)
        }
        return out.map { it.toString() }.filter { it.isNotBlank() }
    }

    private fun property(line: String): Property? {
        // The value starts at the first colon outside a quoted parameter.
        var quoted = false
        var colon = -1
        for (i in line.indices) {
            when (line[i]) {
                '"' -> quoted = !quoted
                ':' -> if (!quoted) { colon = i; break }
            }
        }
        if (colon <= 0) return null
        val head = line.substring(0, colon).split(';')
        val params = head.drop(1).mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].uppercase() to it[1].trim('"') } }.toMap()
        return Property(head[0].uppercase(), params, line.substring(colon + 1))
    }

    private fun text(value: String): String = buildString {
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '\\' && i + 1 < value.length) {
                when (value[i + 1]) {
                    'n', 'N' -> append('\n')
                    else -> append(value[i + 1])
                }
                i += 2
            } else {
                append(c); i++
            }
        }
    }.trim()

    /** A date or date-time value as the event's zone sees it. */
    private class Moment(val date: LocalDate, val time: LocalTime?, val zone: TimeZone?)

    private fun moment(p: Property, localZone: TimeZone): Moment? {
        val v = p.value.trim()
        if (p.params["VALUE"].equals("DATE", ignoreCase = true) || v.length == 8) {
            return dateOf(v)?.let { Moment(it, null, null) }
        }
        val date = dateOf(v.take(8)) ?: return null
        if (v.length < 15 || v[8] != 'T') return Moment(date, null, null)
        val time = LocalTime(v.substring(9, 11).toIntOrNull() ?: return null, v.substring(11, 13).toIntOrNull() ?: return null)
        return when {
            // UTC: shown in the device's zone, where the student is.
            v.endsWith("Z") -> {
                val local = LocalDateTime(date, time).toInstant(TimeZone.UTC).toLocalDateTime(localZone)
                Moment(local.date, LocalTime(local.hour, local.minute), localZone)
            }
            p.params["TZID"] != null -> Moment(date, time, zoneOf(p.params.getValue("TZID")) ?: localZone)
            else -> Moment(date, time, null)
        }
    }

    private fun zoneOf(id: String): TimeZone? = runCatching { TimeZone.of(id.trim().removePrefix("/")) }.getOrNull()

    private fun dateOf(v: String): LocalDate? = runCatching {
        LocalDate(v.substring(0, 4).toInt(), v.substring(4, 6).toInt(), v.substring(6, 8).toInt())
    }.getOrNull()

    private fun event(props: List<Property>, localZone: TimeZone): IcsEvent? {
        fun first(name: String) = props.firstOrNull { it.name == name }
        if (first("STATUS")?.value.equals("CANCELLED", ignoreCase = true)) return null
        val start = first("DTSTART")?.let { moment(it, localZone) } ?: return null
        val end = first("DTEND")?.let { moment(it, localZone) }
        val title = first("SUMMARY")?.value?.let(::text).orEmpty().ifBlank { "Untitled" }
        val excepted = props.filter { it.name == "EXDATE" }
            .flatMap { p -> p.value.split(',').mapNotNull { v -> moment(Property("EXDATE", p.params, v), localZone)?.date } }
            .toSet()
        var rule = first("RRULE")?.let { rule(it.value, start.date) }

        val allDay = start.time == null
        if (allDay && rule == null && end != null && end.time == null) {
            // DTEND of an all-day event is the day after its last; several days repeat daily.
            val last = end.date.minus(1, DateTimeUnit.DAY)
            if (last > start.date) rule = RecurrenceRule(Frequency.Daily, until = last)
        }
        val endTime = when {
            allDay -> null
            end?.time == null -> null
            end.date == start.date -> end.time
            // Past midnight: MIZAN keeps a timed event within its day, so it ends at the day's last minute.
            else -> LocalTime(23, 59)
        }
        return IcsEvent(
            title = title,
            date = start.date,
            start = start.time,
            end = endTime?.takeIf { start.time == null || it > start.time },
            timeZone = start.zone,
            location = first("LOCATION")?.value?.let(::text)?.ifBlank { null },
            notes = first("DESCRIPTION")?.value?.let(::text)?.ifBlank { null },
            recurrence = rule,
            exceptDates = excepted,
        )
    }

    /** An RRULE in MIZAN's terms; a count becomes the date of its last occurrence. Null if unsupported. */
    private fun rule(value: String, start: LocalDate): RecurrenceRule? {
        val parts = value.split(';').mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].uppercase() to it[1] } }.toMap()
        val frequency = when (parts["FREQ"]?.uppercase()) {
            "DAILY" -> Frequency.Daily
            "WEEKLY" -> Frequency.Weekly
            "MONTHLY" -> Frequency.Monthly
            "YEARLY" -> Frequency.Yearly
            else -> return null
        }
        val interval = parts["INTERVAL"]?.toIntOrNull()?.coerceIn(1, 365) ?: 1
        val weekdays = if (frequency == Frequency.Weekly) {
            parts["BYDAY"]?.split(',')?.mapNotNull { WEEKDAYS[it.trim().takeLast(2).uppercase()] }?.toSet().orEmpty()
        } else emptySet()
        // Monthly and yearly rules by weekday ("2nd Tuesday") aren't kept; skip rather than misplace.
        if (frequency != Frequency.Weekly && parts["BYDAY"] != null) return null
        var until = parts["UNTIL"]?.let { dateOf(it.take(8)) }
        val count = parts["COUNT"]?.toIntOrNull()
        val base = RecurrenceRule(frequency, interval, weekdays)
        if (until == null && count != null && count > 0) {
            until = IcsEvent("", start, null, null, null, null, null, base, emptySet())
                .dates(start.plus(count.toLong() * 400, DateTimeUnit.DAY)).getOrNull(count - 1)
        }
        return base.copy(until = until)
    }

    private val WEEKDAYS = mapOf(
        "MO" to DayOfWeek.MONDAY, "TU" to DayOfWeek.TUESDAY, "WE" to DayOfWeek.WEDNESDAY, "TH" to DayOfWeek.THURSDAY,
        "FR" to DayOfWeek.FRIDAY, "SA" to DayOfWeek.SATURDAY, "SU" to DayOfWeek.SUNDAY,
    )
}
