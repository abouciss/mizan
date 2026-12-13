package app.daybook.domain

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Local wall-clock time as flows, so screens stay correct while the app is open:
 * "Today" rolls over at midnight and schedule rows know which class is on now.
 */
class DayTicker(private val clock: Clock, private val timeZone: TimeZone) {
    fun now(): LocalDateTime = clock.now().toLocalDateTime(timeZone)

    fun today(): LocalDate = now().date

    /** When [date] began here; used to find things completed "today". */
    fun startOf(date: LocalDate): Instant = date.atStartOfDayIn(timeZone)

    /** The local date at [instant]. */
    fun dateOf(instant: Instant): LocalDate = instant.toLocalDateTime(timeZone).date

    /** The current minute, re-emitted when it changes. */
    val minutes: Flow<LocalDateTime> = flow {
        while (true) {
            val now = now()
            emit(LocalDateTime(now.date, kotlinx.datetime.LocalTime(now.hour, now.minute)))
            delay((60 - now.second).seconds)
        }
    }.distinctUntilChanged()
}
