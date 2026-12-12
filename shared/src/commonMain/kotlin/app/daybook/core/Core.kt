package app.daybook.core

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

/** State of a value that is read asynchronously. "Empty" is Ready with an empty value. */
sealed interface Async<out T> {
    data object Loading : Async<Nothing>
    data class Failed(val message: String) : Async<Nothing>
    data class Ready<T>(val value: T) : Async<T>
}

/** Platform facts the shared code needs. */
object Platform {
    /** True on macOS and iOS: shortcuts use Cmd and are displayed with symbols. */
    val isApple: Boolean = isApplePlatform()
}

internal expect fun isApplePlatform(): Boolean

/** Dispatcher for database and file work. Injected so tests can run it synchronously. */
class AppDispatchers(val io: CoroutineDispatcher)

/** Where the user's data lives; shown in Settings so it can be found and backed up. */
class StorageInfo(val databaseLocation: String)

/**
 * The current local date, re-emitted when the day changes so "Today" and "Overdue"
 * stay correct if the app stays open past midnight.
 */
class DayTicker(private val clock: Clock, private val timeZone: TimeZone) {
    fun today(): LocalDate = clock.todayIn(timeZone)

    val days: Flow<LocalDate> = flow {
        while (true) {
            emit(today())
            delay(1.minutes)
        }
    }.distinctUntilChanged()
}
