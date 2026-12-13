package app.daybook.data

import app.daybook.domain.MaxPrepMinutes
import app.daybook.domain.validateEstimate
import app.daybook.domain.model.Priority
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.daybook.data.db.Calendar_event
import app.daybook.data.db.DaybookDatabase
import app.daybook.data.db.Event_exception
import app.daybook.domain.CalendarWrite
import app.daybook.domain.EditScope
import app.daybook.domain.EventEdit
import app.daybook.domain.EventSnapshot
import app.daybook.domain.ValidationException
import app.daybook.domain.anchored
import app.daybook.domain.expandOccurrences
import app.daybook.domain.model.CalendarEvent
import app.daybook.domain.model.EventException
import app.daybook.domain.model.EventKind
import app.daybook.domain.model.EventOccurrence
import app.daybook.domain.model.EventOverride
import app.daybook.domain.model.EventSlot
import app.daybook.domain.normalizeOptional
import app.daybook.domain.planEventDelete
import app.daybook.domain.planEventEdit
import app.daybook.domain.repository.CalendarChange
import app.daybook.domain.repository.CalendarRepository
import app.daybook.domain.repository.NewEvent
import app.daybook.domain.requireTitle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlin.time.Clock

/**
 * Events in SQLite. Edits are planned by the domain ([planEventEdit],
 * [planEventDelete]) and written here in one transaction, so a change to a series
 * and its exceptions is never half applied.
 *
 * @param timeZone the device's zone: occurrences are shown in it, and new timed
 *   events happen in it unless given another
 */
class LocalCalendarRepository(
    database: DaybookDatabase,
    private val clock: Clock,
    private val dispatchers: AppDispatchers,
    private val timeZone: TimeZone,
) : CalendarRepository {
    private val queries = database.calendarEventQueries
    private val exceptions = database.eventExceptionQueries

    override fun observeOccurrences(from: LocalDate, to: LocalDate): Flow<List<EventOccurrence>> =
        // The query reads both tables, so it re-runs when either changes.
        queries.selectInRange(from = from.minus(2, DateTimeUnit.DAY).encode(), to = to.plus(2, DateTimeUnit.DAY).encode())
            .asFlow().mapToList(dispatchers.io)
            .map { rows ->
                val events = rows.map { it.toEvent() }
                val own = if (events.isEmpty()) emptyList() else withContext(dispatchers.io) {
                    exceptions.selectForEvents(events.map { it.id }).executeAsList().map { it.toException() }
                }
                expandOccurrences(events, own, from, to, timeZone)
            }

    override fun observeForCourse(courseId: String): Flow<List<CalendarEvent>> =
        queries.selectForCourse(courseId).asFlow().mapToList(dispatchers.io).map { rows -> rows.map { it.toEvent() } }

    override suspend fun add(event: NewEvent): CalendarEvent = io {
        val timed = event.start != null
        val created = CalendarEvent(
            id = newId(),
            title = requireTitle(event.title, "An event"),
            kind = event.kind,
            date = event.date,
            start = event.start,
            end = event.end.takeIf { timed },
            timeZone = if (timed) event.timeZone ?: timeZone else null,
            courseId = event.courseId,
            location = normalizeOptional(event.location),
            notes = normalizeOptional(event.notes),
            recurrence = event.recurrence,
            createdAt = clock.now(),
        ).anchored()
        queries.upsert(created.toRow())
        created
    }

    override suspend fun update(occurrence: EventOccurrence, edit: EventEdit, scope: EditScope): CalendarChange = write(occurrence) { current ->
        planEventEdit(current, occurrence.occurrenceDate, edit, scope, clock.now(), ::newId)
    }

    override suspend fun delete(occurrence: EventOccurrence, scope: EditScope): CalendarChange = write(occurrence) { current ->
        planEventDelete(current, occurrence.occurrenceDate, scope, clock.now())
    }

    override suspend fun revert(change: CalendarChange): Unit = io {
        queries.transaction { apply(CalendarWrite(save = change.before, delete = change.created)) }
    }

    override suspend fun setPrep(eventId: String, minutes: Int?, priority: Priority): Unit = io {
        validateEstimate(minutes, MaxPrepMinutes)
        queries.setPrep(prep_minutes = minutes?.toLong(), prep_priority = priority.level.toLong(), updated_at = clock.millis(), id = eventId)
    }

    /** Plans a change against the event as stored now (not as the screen last saw it) and writes it. */
    private suspend fun write(occurrence: EventOccurrence, plan: (EventSnapshot) -> CalendarWrite): CalendarChange = io {
        queries.transactionWithResult {
            val id = occurrence.event.id
            val event = queries.selectById(id).executeAsOneOrNull()?.toEvent()
                ?: throw ValidationException("This event was deleted.")
            val current = EventSnapshot(event, exceptions.selectForEvent(id).executeAsList().map { it.toException() })
            val write = plan(current)
            apply(write)
            CalendarChange(before = listOf(current), created = write.save.map { it.event.id }.filter { it != id })
        }
    }

    private fun apply(write: CalendarWrite) {
        write.delete.forEach { queries.delete(it) } // exceptions go with it (ON DELETE CASCADE)
        write.save.forEach { (event, own) ->
            exceptions.deleteForEvent(event.id)
            queries.upsert(event.toRow())
            own.forEach { exceptions.insert(it.toRow()) }
        }
    }

    private suspend fun <T> io(block: () -> T): T = withContext(dispatchers.io) { block() }
}

private fun CalendarEvent.toRow() = Calendar_event(
    id = id,
    title = title,
    kind = kind.name,
    course_id = courseId,
    date = date.encode(),
    start_minute = start?.encode(),
    end_minute = end?.encode(),
    time_zone = timeZone?.encode(),
    location = location,
    notes = notes,
    frequency = recurrence?.frequency?.name,
    repeat_interval = (recurrence?.interval ?: 1).toLong(),
    weekdays = recurrence?.weekdays?.encodeWeekdays().orEmpty(),
    until_date = recurrence?.until?.encode(),
    created_at = createdAt.encode(),
    updated_at = updatedAt.encode(),
    prep_minutes = prepMinutes?.toLong(),
    prep_priority = prepPriority.level.toLong(),
)

private fun Calendar_event.toEvent() = CalendarEvent(
    id = id,
    title = title,
    // Unknown kinds (from a newer app version) degrade to an appointment instead of failing.
    kind = EventKind.entries.firstOrNull { it.name == kind } ?: EventKind.Appointment,
    date = date.toLocalDate(),
    start = start_minute?.toLocalTime(),
    end = end_minute?.toLocalTime(),
    timeZone = time_zone?.toTimeZoneOrNull(),
    courseId = course_id,
    location = location,
    notes = notes,
    recurrence = frequency?.let { decodeRule(it, repeat_interval, weekdays, until_date) },
    createdAt = created_at.toInstant(),
    updatedAt = updated_at.toInstant(),
    prepMinutes = prep_minutes?.toInt(),
    prepPriority = Priority.ofLevel(prep_priority.toInt()),
)

private fun EventException.toRow(): Event_exception {
    val o = override
    return Event_exception(
        event_id = eventId,
        occurrence_date = occurrenceDate.encode(),
        cancelled = o == null,
        title = o?.title,
        date = o?.slot?.date?.encode(),
        start_minute = o?.slot?.start?.encode(),
        end_minute = o?.slot?.end?.encode(),
        location = o?.location,
        notes = o?.notes,
    )
}

private fun Event_exception.toException() = EventException(
    eventId = event_id,
    occurrenceDate = occurrence_date.toLocalDate(),
    override = if (cancelled) null else EventOverride(
        title = title,
        slot = date?.let { EventSlot(it.toLocalDate(), start_minute?.toLocalTime(), end_minute?.toLocalTime()) },
        location = location,
        notes = notes,
    ),
)
