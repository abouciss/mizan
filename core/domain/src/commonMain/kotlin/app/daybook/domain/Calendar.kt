package app.daybook.domain

import app.daybook.domain.model.CalendarEvent
import app.daybook.domain.model.EventException
import app.daybook.domain.model.EventOccurrence
import app.daybook.domain.model.EventOverride
import app.daybook.domain.model.EventSlot
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration.Companion.minutes

/*
 * Calendar calculations: turning stored events into the occurrences a viewer sees,
 * finding overlaps, laying a day out in columns, and the date ranges of the views.
 * All pure, so every rule here is tested without a database or a screen.
 */

/** How long a timed event entered without an end lasts, for layout and conflicts. */
const val DefaultEventMinutes = 60

/** Weeks start on Monday everywhere in the calendar. */
val WeekStart: DayOfWeek = DayOfWeek.MONDAY

private val midnight = LocalTime(0, 0)

// region Occurrences

/** Whether the event's schedule puts an occurrence on [date] (before exceptions). */
fun CalendarEvent.isScheduledOn(date: LocalDate): Boolean =
    recurrence?.occursOn(date, start = this.date) ?: (date == this.date)

/** Scheduled dates within [from]..[to] in the event's own zone, before exceptions. */
fun CalendarEvent.scheduledDates(from: LocalDate, to: LocalDate): List<LocalDate> {
    if (to < from) return emptyList()
    return recurrence?.occurrencesBetween(from, to, start = date) ?: listOfNotNull(date.takeIf { it in from..to })
}

/**
 * The occurrence scheduled for [occurrenceDate] with [override] applied, its time
 * converted from the event's zone (or the viewer's, for a floating event) to [viewZone].
 *
 * A wall-clock time that doesn't exist in the event's zone (skipped by a
 * daylight-saving change) moves forward by the length of the gap; an ambiguous one
 * (repeated when clocks go back) takes the earlier of the two moments.
 */
fun CalendarEvent.occurrenceOn(occurrenceDate: LocalDate, override: EventOverride?, viewZone: TimeZone): EventOccurrence {
    val slot = override?.slot ?: EventSlot(occurrenceDate, start, end)
    val zone = timeZone ?: viewZone
    val startsAt = slot.start?.let { LocalDateTime(slot.date, it).toInstant(zone) }
    val endsAt = startsAt?.let { begin ->
        slot.end?.let { LocalDateTime(slot.date, it).toInstant(zone) }?.takeIf { it > begin }
            ?: (begin + DefaultEventMinutes.minutes)
    }
    return EventOccurrence(
        event = this,
        occurrenceDate = occurrenceDate,
        title = override?.title ?: title,
        location = override?.location.over(location),
        notes = override?.notes.over(notes),
        slot = slot,
        start = startsAt?.toLocalDateTime(viewZone),
        end = endsAt?.toLocalDateTime(viewZone),
        startsAt = startsAt,
        endsAt = endsAt,
        isModified = override != null,
    )
}

/** An override's text field: null follows the series, empty removes the value. */
private fun String?.over(series: String?): String? = when (this) {
    null -> series
    "" -> null
    else -> this
}

/**
 * Every occurrence of [events] that the viewer sees on a date within [from]..[to],
 * with [exceptions] applied and times in [viewZone]. A timed occurrence that crosses
 * midnight where the viewer is belongs to both days. Ordered by date, all-day first,
 * then by start time.
 */
fun expandOccurrences(
    events: List<CalendarEvent>,
    exceptions: List<EventException>,
    from: LocalDate,
    to: LocalDate,
    viewZone: TimeZone,
): List<EventOccurrence> {
    if (to < from) return emptyList()
    val exceptionsByEvent = exceptions.groupBy { it.eventId }
    // Offsets from UTC span 26 hours, so anything the viewer sees in range is
    // scheduled within two days of it in the event's own zone.
    val padFrom = from.minus(2, DateTimeUnit.DAY)
    val padTo = to.plus(2, DateTimeUnit.DAY)
    val windowStart = LocalDateTime(from, midnight)
    val windowEnd = LocalDateTime(to.plus(1, DateTimeUnit.DAY), midnight)

    return events.flatMap { event ->
        val own = exceptionsByEvent[event.id].orEmpty().associateBy { it.occurrenceDate }
        val scheduled = event.scheduledDates(padFrom, padTo)
        val scheduledSet = scheduled.toSet()
        // Occurrences moved into the range from a date outside it.
        val movedIn = own.values.filter { e ->
            e.occurrenceDate !in scheduledSet &&
                e.override?.slot?.date?.let { it in padFrom..padTo } == true &&
                event.isScheduledOn(e.occurrenceDate)
        }
        scheduled.mapNotNull { date ->
            val exception = own[date]
            if (exception?.isCancelled == true) null else event.occurrenceOn(date, exception?.override, viewZone)
        } + movedIn.map { event.occurrenceOn(it.occurrenceDate, it.override, viewZone) }
    }
        .filter { o ->
            val start = o.start
            val end = o.end
            if (start == null || end == null) o.slot.date in from..to else start < windowEnd && end > windowStart
        }
        .sortedWith(OccurrenceOrder)
}

/** Date, all-day first, start time, then title: the order of every agenda. */
val OccurrenceOrder: Comparator<EventOccurrence> =
    compareBy<EventOccurrence> { it.date }
        .thenBy { !it.isAllDay }
        .thenBy { it.start }
        .thenBy { it.title.lowercase() }
        .thenBy { it.key }

// endregion

// region Conflicts

/**
 * Timed occurrences that overlap at least one other, each mapped to the ones it
 * overlaps, compared as absolute instants so events in different zones are judged
 * correctly. One ending exactly when another starts is not a conflict, and all-day
 * events never conflict.
 */
fun findConflicts(occurrences: List<EventOccurrence>): Map<String, List<EventOccurrence>> {
    val timed = occurrences.filter { it.startsAt != null && it.endsAt != null }.sortedBy { it.startsAt }
    val conflicts = mutableMapOf<String, MutableList<EventOccurrence>>()
    val active = mutableListOf<EventOccurrence>()
    for (occurrence in timed) {
        val start = occurrence.startsAt!!
        active.removeAll { it.endsAt!! <= start }
        for (other in active) {
            conflicts.getOrPut(other.key) { mutableListOf() } += occurrence
            conflicts.getOrPut(occurrence.key) { mutableListOf() } += other
        }
        active += occurrence
    }
    return conflicts
}

// endregion

// region Day layout

/**
 * A timed occurrence placed in a day column. Minutes are from the viewer's midnight
 * and clipped to the day. Overlapping events share the width: this one takes
 * column [column] of [columns].
 */
data class PlacedEvent(
    val occurrence: EventOccurrence,
    val startMinute: Int,
    val endMinute: Int,
    val column: Int,
    val columns: Int,
)

/** Shortest height an event is laid out with, so a five-minute event still has room for its title. */
const val MinLayoutMinutes = 20

/**
 * Lays out the timed occurrences that touch [day] side by side where they overlap.
 * Each group of mutually overlapping events gets as many columns as it needs at its
 * busiest, and each event takes the leftmost free column.
 */
fun layoutDay(day: LocalDate, occurrences: List<EventOccurrence>): List<PlacedEvent> {
    val dayStart = LocalDateTime(day, midnight)
    val dayEnd = LocalDateTime(day.plus(1, DateTimeUnit.DAY), midnight)
    data class Span(val occurrence: EventOccurrence, val start: Int, val end: Int) {
        val layoutEnd get() = maxOf(end, start + MinLayoutMinutes)
    }

    val spans = occurrences.mapNotNull { o ->
        val start = o.start ?: return@mapNotNull null
        val end = o.end ?: return@mapNotNull null
        if (start >= dayEnd || end <= dayStart) return@mapNotNull null
        val s = if (start < dayStart) 0 else start.time.minutesOfDay()
        val e = if (end >= dayEnd) MinutesPerDay else end.time.minutesOfDay()
        Span(o, s, maxOf(e, s + 1))
    }.sortedWith(compareBy<Span> { it.start }.thenByDescending { it.end }.thenBy { it.occurrence.key })

    return placeSideBySide(spans, start = { it.start }, layoutEnd = { it.layoutEnd }) { span, column, columns ->
        PlacedEvent(span.occurrence, span.start, span.end, column, columns)
    }
}

/**
 * The column layout behind [layoutDay], for anything with a start and an end in minutes:
 * each group of mutually overlapping [items] gets as many columns as it needs at its
 * busiest, and each item takes the leftmost free column. [items] must be sorted by start.
 */
fun <T, R> placeSideBySide(
    items: List<T>,
    start: (T) -> Int,
    layoutEnd: (T) -> Int,
    place: (item: T, column: Int, columns: Int) -> R,
): List<R> {
    val placed = mutableListOf<R>()
    var group = mutableListOf<Pair<T, Int>>()
    val columnEnds = mutableListOf<Int>()
    var groupEnd = -1

    fun closeGroup() {
        val columns = columnEnds.size
        group.forEach { (item, column) -> placed += place(item, column, columns) }
        group = mutableListOf()
        columnEnds.clear()
    }

    for (item in items) {
        val s = start(item)
        if (s >= groupEnd) closeGroup()
        val column = columnEnds.indexOfFirst { it <= s }.let { if (it < 0) columnEnds.size else it }
        if (column == columnEnds.size) columnEnds += layoutEnd(item) else columnEnds[column] = layoutEnd(item)
        group += item to column
        groupEnd = maxOf(groupEnd, layoutEnd(item))
    }
    closeGroup()
    return placed
}

const val MinutesPerDay = 24 * 60

fun LocalTime.minutesOfDay(): Int = hour * 60 + minute

// endregion

// region Views and navigation

/**
 * How the calendar shows time. A desktop has [Day], [Week] and [Month]. A phone has
 * [Day], [Days] and [List] instead of the week, as the iPhone's own calendar does, and
 * [Month].
 */
enum class CalendarView(val label: String) {
    Day("Day"),
    Week("Week"),
    Month("Month"),

    /** Days side by side, a few to the screen, scrolled sideways a day at a time; [anchor][visibleRange] is the first shown. */
    Days("Days"),

    /** Everything from the anchor on, a day after another, for [ListDays] days. */
    List("List"),
    ;

    companion object {
        val desktop = listOf(Day, Week, Month)
        val phone = listOf(Day, Days, List, Month)
    }
}

/** How many days the list view reads at a time. */
const val ListDays = 42

/** The first day of the week containing this date. */
fun LocalDate.startOfWeek(): LocalDate =
    minus((dayOfWeek.isoDayNumber - WeekStart.isoDayNumber).mod(7), DateTimeUnit.DAY)

/** Every date from [start] to [end] inclusive. */
fun datesBetween(start: LocalDate, end: LocalDate): List<LocalDate> =
    generateSequence(start) { it.plus(1, DateTimeUnit.DAY) }.takeWhile { it <= end }.toList()

/** Dates a view shows around [anchor]. A month shows whole weeks: four to six of them. */
fun visibleRange(view: CalendarView, anchor: LocalDate): Pair<LocalDate, LocalDate> = when (view) {
    CalendarView.Day -> anchor to anchor
    CalendarView.Week -> anchor.startOfWeek().let { it to it.plus(6, DateTimeUnit.DAY) }
    // The anchor's week and one either side, so the strip can be scrolled past its first
    // and last day before the next weeks are read.
    CalendarView.Days -> anchor.startOfWeek().let { it.minus(7, DateTimeUnit.DAY) to it.plus(13, DateTimeUnit.DAY) }
    CalendarView.List -> anchor to anchor.plus(ListDays - 1, DateTimeUnit.DAY)
    CalendarView.Month -> {
        val first = LocalDate(anchor.year, anchor.month, 1)
        val last = first.plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY)
        first.startOfWeek() to last.startOfWeek().plus(6, DateTimeUnit.DAY)
    }
}

/**
 * Moves [anchor] by [steps] of the view's own unit. Months keep the day where they
 * can and clamp where they can't (31 Jan → 28 Feb), so going forward then back
 * returns to the same month.
 */
fun stepAnchor(view: CalendarView, anchor: LocalDate, steps: Int): LocalDate = when (view) {
    CalendarView.Day -> anchor.plus(steps, DateTimeUnit.DAY)
    CalendarView.Week -> anchor.plus(steps * 7, DateTimeUnit.DAY)
    CalendarView.Days -> anchor.plus(steps * DaysStep, DateTimeUnit.DAY)
    CalendarView.List -> anchor.plus(steps * ListDays, DateTimeUnit.DAY)
    CalendarView.Month -> anchor.plusMonthsClamped(steps)
}

/** Days the multi-day view moves by per step: as many as a phone shows at once. */
const val DaysStep = 3

/** Whether [anchor] is in the period the view shows around [today]. */
fun showsToday(view: CalendarView, anchor: LocalDate, today: LocalDate): Boolean = when (view) {
    CalendarView.Day -> anchor == today
    CalendarView.Week -> anchor.startOfWeek() == today.startOfWeek()
    CalendarView.Days, CalendarView.List -> anchor == today
    CalendarView.Month -> anchor.year == today.year && anchor.month == today.month
}

/** The days a timed occurrence spans for the viewer; an end at midnight doesn't reach the next day. */
fun EventOccurrence.viewerDays(): List<LocalDate> {
    val start = start ?: return listOf(slot.date)
    val end = end ?: return listOf(start.date)
    val last = if (end.time == midnight && end.date > start.date) end.date.minus(1, DateTimeUnit.DAY) else end.date
    return datesBetween(start.date, maxOf(start.date, last))
}

// endregion
