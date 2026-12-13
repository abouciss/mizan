package app.daybook.domain

import app.daybook.domain.model.CalendarEvent
import app.daybook.domain.model.EventException
import app.daybook.domain.model.EventKind
import app.daybook.domain.model.EventOccurrence
import app.daybook.domain.model.EventOverride
import app.daybook.domain.model.EventSlot
import app.daybook.domain.model.RecurrenceRule
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlin.time.Instant

/*
 * Editing and deleting events, including single occurrences of repeating ones.
 *
 * Every change is planned here as plain data (the full new state of each event it
 * touches) and the repository only writes that plan in one transaction. Undo is the
 * same operation in reverse: write back the states from before.
 */

/** Which occurrences of a repeating event a change applies to. */
enum class EditScope(val label: String) {
    This("This event"),
    Following("This and following"),
    All("All events"),
}

/** The editable content of one occurrence, as the user sees and changes it. */
data class EventEdit(
    val title: String,
    val kind: EventKind,
    val slot: EventSlot,
    val timeZone: TimeZone?,
    val courseId: String?,
    val location: String?,
    val notes: String?,
    val recurrence: RecurrenceRule?,
)

fun EventOccurrence.toEdit(): EventEdit =
    EventEdit(title, event.kind, slot, event.timeZone, event.courseId, location, notes, event.recurrence)

/** An event with its exceptions: everything stored about it. */
data class EventSnapshot(val event: CalendarEvent, val exceptions: List<EventException> = emptyList())

/** What a change leaves behind: the complete new state of each event in [save], and the events to [delete]. */
data class CalendarWrite(val save: List<EventSnapshot>, val delete: List<String>) {
    val isEmpty: Boolean get() = save.isEmpty() && delete.isEmpty()
}

/**
 * Plans the change of the occurrence scheduled for [occurrenceDate] to [edit].
 *
 * - A one-off event simply becomes [edit]; giving it a repeat starts a series on its date.
 * - [EditScope.This] records only the fields that now differ from the series. Kind,
 *   course, time zone and repeat belong to the series and can't differ.
 * - [EditScope.All] applies the fields that changed to the series. Moving the
 *   occurrence by some days moves the series by the same days; changed times apply
 *   to every occurrence. Other occurrences keep their own changes.
 * - [EditScope.Following] ends the series the day before and starts a new one,
 *   changed, from this occurrence; later exceptions move with it.
 * - Setting the repeat to none makes this occurrence a one-off and drops the rest
 *   (of the series, or of the following).
 *
 * Throws [ValidationException] for invalid content or a rule with no dates.
 */
fun planEventEdit(
    current: EventSnapshot,
    occurrenceDate: LocalDate,
    edit: EventEdit,
    scope: EditScope,
    now: Instant,
    newId: () -> String,
): CalendarWrite {
    val event = current.event
    val was = event.editAt(occurrenceDate, current.exceptions.firstOrNull { it.occurrenceDate == occurrenceDate }?.override)
    val wanted = edit.normalized()
    if (wanted == was) return CalendarWrite(emptyList(), emptyList())

    val rule = event.recurrence
        ?: return CalendarWrite(listOf(EventSnapshot(event.withContent(wanted, now).anchored())), emptyList())

    return when (if (scope == EditScope.Following && occurrenceDate <= event.date) EditScope.All else scope) {
        EditScope.This -> {
            requireValid(
                wanted.kind == was.kind && wanted.courseId == was.courseId &&
                    wanted.timeZone == was.timeZone && wanted.recurrence == was.recurrence,
            ) { "Kind, course, time zone and repeat belong to the whole series: change them for following or all events." }
            val override = EventOverride(wanted.title, wanted.slot, wanted.location ?: "", wanted.notes ?: "")
                .simplifiedFor(event, occurrenceDate)
            val others = current.exceptions.filter { it.occurrenceDate != occurrenceDate }
            val exceptions = if (override.isEmpty) others else others + EventException(event.id, occurrenceDate, override)
            CalendarWrite(listOf(EventSnapshot(event.copy(updatedAt = now), exceptions.sortedBy { it.occurrenceDate })), emptyList())
        }
        EditScope.All -> CalendarWrite(listOf(reshape(event, current.exceptions, occurrenceDate, was, wanted, now)), emptyList())
        EditScope.Following -> {
            val head = EventSnapshot(
                event.copy(recurrence = rule.copy(until = occurrenceDate.minus(1, DateTimeUnit.DAY)), updatedAt = now),
                current.exceptions.filter { it.occurrenceDate < occurrenceDate },
            )
            val tail = event.copy(id = newId(), date = occurrenceDate, createdAt = now, updatedAt = now)
            val tailExceptions = current.exceptions.filter { it.occurrenceDate >= occurrenceDate }.map { it.copy(eventId = tail.id) }
            CalendarWrite(listOf(head, reshape(tail, tailExceptions, occurrenceDate, was, wanted, now)), emptyList())
        }
    }
}

/**
 * Plans deleting the occurrence scheduled for [occurrenceDate]: only it (an exception
 * that cancels it), it and every later one (the series ends the day before), or the
 * whole event. Cancelling the last remaining occurrence of a series that ends
 * deletes the event.
 */
fun planEventDelete(current: EventSnapshot, occurrenceDate: LocalDate, scope: EditScope, now: Instant): CalendarWrite {
    val event = current.event
    val rule = event.recurrence
    val deleteAll = CalendarWrite(emptyList(), listOf(event.id))
    if (rule == null || scope == EditScope.All || occurrenceDate <= event.date && scope == EditScope.Following) return deleteAll
    return when (scope) {
        EditScope.This -> {
            val exceptions = (current.exceptions.filter { it.occurrenceDate != occurrenceDate } + EventException(event.id, occurrenceDate, null))
                .sortedBy { it.occurrenceDate }
            val cancelled = exceptions.filter { it.isCancelled }.map { it.occurrenceDate }.toSet()
            val nothingLeft = rule.until?.let { until -> event.scheduledDates(event.date, until).all { it in cancelled } } ?: false
            if (nothingLeft) deleteAll else CalendarWrite(listOf(EventSnapshot(event.copy(updatedAt = now), exceptions)), emptyList())
        }
        else -> CalendarWrite(
            listOf(
                EventSnapshot(
                    event.copy(recurrence = rule.copy(until = occurrenceDate.minus(1, DateTimeUnit.DAY)), updatedAt = now),
                    current.exceptions.filter { it.occurrenceDate < occurrenceDate },
                ),
            ),
            emptyList(),
        )
    }
}

/**
 * The event with its date moved to its rule's first occurrence on or after it, so
 * [CalendarEvent.date] is always the first occurrence. Throws if the rule has none.
 */
fun CalendarEvent.anchored(): CalendarEvent {
    validateEvent(this)
    val rule = recurrence ?: return this
    val first = rule.firstOnOrAfter(date, start = date)
        ?: throw ValidationException("This repeat ends before its first date.")
    return if (first == date) this else copy(date = first)
}

/** The occurrence's current content, with its exception applied. */
private fun CalendarEvent.editAt(occurrenceDate: LocalDate, override: EventOverride?): EventEdit {
    val occurrence = occurrenceOn(occurrenceDate, override, timeZone ?: TimeZone.UTC)
    return occurrence.toEdit()
}

private fun EventEdit.normalized(): EventEdit {
    validateTimeRange(slot.start, slot.end)
    return copy(
        title = requireTitle(title, "An event"),
        slot = if (slot.start == null) slot.copy(end = null) else slot,
        location = normalizeOptional(location),
        notes = normalizeOptional(notes),
    )
}

/** This event with every field from [edit], on the edit's date; for one-off events. */
private fun CalendarEvent.withContent(edit: EventEdit, now: Instant) = copy(
    title = edit.title,
    kind = edit.kind,
    date = edit.slot.date,
    start = edit.slot.start,
    end = edit.slot.end,
    timeZone = if (edit.slot.start == null) null else edit.timeZone,
    courseId = edit.courseId,
    location = edit.location,
    notes = edit.notes,
    recurrence = edit.recurrence,
    updatedAt = now,
)

/**
 * Applies the fields that differ between [was] and [wanted] to the whole of [event],
 * moving its exceptions along with any change of date.
 */
private fun reshape(
    event: CalendarEvent,
    exceptions: List<EventException>,
    occurrenceDate: LocalDate,
    was: EventEdit,
    wanted: EventEdit,
    now: Instant,
): EventSnapshot {
    // Stopping the repeat: what's left is this occurrence, as it now is.
    if (wanted.recurrence == null) return EventSnapshot(event.withContent(wanted, now).anchored())

    val shift = was.slot.date.daysUntil(wanted.slot.date)
    val timesChanged = wanted.slot.start != was.slot.start || wanted.slot.end != was.slot.end
    val ruleChanged = wanted.recurrence != was.recurrence
    fun <T> pick(field: (EventEdit) -> T, series: T): T = if (field(wanted) != field(was)) field(wanted) else series

    val baseRule = if (ruleChanged) wanted.recurrence else event.recurrence ?: wanted.recurrence
    // A weekly rule on chosen days moves its days along with the series.
    val rule = if (!ruleChanged && shift != 0 && baseRule.weekdays.isNotEmpty()) {
        baseRule.copy(weekdays = baseRule.weekdays.map { it.plusDays(shift) }.toSet())
    } else baseRule
    val start = if (timesChanged) wanted.slot.start else event.start
    val updated = event.copy(
        title = pick({ it.title }, event.title),
        kind = wanted.kind,
        courseId = wanted.courseId,
        timeZone = if (start == null) null else wanted.timeZone,
        location = pick({ it.location }, event.location),
        notes = pick({ it.notes }, event.notes),
        date = event.date.plus(shift, DateTimeUnit.DAY),
        start = start,
        end = if (timesChanged) wanted.slot.end else event.end,
        recurrence = rule,
        updatedAt = now,
    ).anchored()

    val moved = exceptions.mapNotNull { exception ->
        val key = exception.occurrenceDate.plus(shift, DateTimeUnit.DAY)
        if (!updated.isScheduledOn(key)) return@mapNotNull null
        val override = exception.override ?: return@mapNotNull EventException(updated.id, key, null)
        // On the edited occurrence, what was just changed for all now comes from the series.
        val kept = if (exception.occurrenceDate != occurrenceDate) override else override.copy(
            title = override.title.takeIf { wanted.title == was.title },
            slot = override.slot.takeIf { wanted.slot == was.slot },
            location = override.location.takeIf { wanted.location == was.location },
            notes = override.notes.takeIf { wanted.notes == was.notes },
        )
        kept.simplifiedFor(updated, key).takeUnless { it.isEmpty }?.let { EventException(updated.id, key, it) }
    }
    return EventSnapshot(updated, moved)
}

/** Drops override fields that match what the series gives this occurrence anyway. */
private fun EventOverride.simplifiedFor(event: CalendarEvent, occurrenceDate: LocalDate) = EventOverride(
    title = title?.takeIf { it != event.title },
    slot = slot?.takeIf { it != EventSlot(occurrenceDate, event.start, event.end) },
    location = location?.takeIf { (it.ifEmpty { null }) != event.location },
    notes = notes?.takeIf { (it.ifEmpty { null }) != event.notes },
)

private fun DayOfWeek.plusDays(days: Int): DayOfWeek = DayOfWeek((isoDayNumber - 1 + days).mod(7) + 1)
