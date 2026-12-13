package app.daybook.data

import app.daybook.domain.model.Frequency
import app.daybook.domain.model.RecurrenceRule
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.LocalTime
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Dispatcher for database and file work. Injected so tests can run it synchronously. */
class AppDispatchers(val io: CoroutineDispatcher)

/** Where the user's data lives; shown in Settings so it can be found and backed up. */
class StorageInfo(val databaseLocation: String)

/*
 * Column encodings, kept in one place so every table stores values the same way:
 * dates as ISO-8601 text (sorts correctly), times of day as minutes after midnight,
 * instants as UTC epoch milliseconds, IDs as random UUIDs (safe to merge across
 * devices if sync is ever added).
 */

internal fun newId(): String = Uuid.random().toString()

internal fun Clock.millis(): Long = now().toEpochMilliseconds()

internal fun LocalDate.encode(): String = toString()
internal fun String.toLocalDate(): LocalDate = LocalDate.parse(this)

internal fun LocalTime.encode(): Long = (hour * 60 + minute).toLong()
internal fun Long.toLocalTime(): LocalTime = LocalTime(hour = (this / 60).toInt(), minute = (this % 60).toInt())

internal fun Instant.encode(): Long = toEpochMilliseconds()
internal fun Long.toInstant(): Instant = Instant.fromEpochMilliseconds(this)

/** Weekdays as ISO day numbers, comma-separated and sorted: "1,3". */
internal fun Set<DayOfWeek>.encodeWeekdays(): String = map { it.isoDayNumber }.sorted().joinToString(",")

/**
 * A stored recurrence rule, or null if this version can't read it: synced from a newer
 * app (a frequency added later) or otherwise out of range. The record then shows as a
 * one-off on its date instead of failing every list it appears in.
 */
internal fun decodeRule(frequency: String, interval: Long, weekdays: String, until: String?): RecurrenceRule? {
    val freq = Frequency.entries.firstOrNull { it.name == frequency } ?: return null
    val days = weekdays.split(",").filter { it.isNotBlank() }.map { it.toIntOrNull()?.takeIf { n -> n in 1..7 } ?: return null }
    val end = until?.let { runCatching { it.toLocalDate() }.getOrNull() ?: return null }
    return runCatching { RecurrenceRule(freq, interval.toInt(), days.map { DayOfWeek(it) }.toSet(), end) }.getOrNull()
}

/**
 * Time zones as IANA ids. An id this device doesn't know (from a newer system) reads
 * as no zone, so the event floats at its clock time rather than failing to load.
 */
internal fun TimeZone.encode(): String = id
internal fun String.toTimeZoneOrNull(): TimeZone? = runCatching { TimeZone.of(this) }.getOrNull()
