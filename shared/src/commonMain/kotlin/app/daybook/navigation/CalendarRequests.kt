package app.daybook.navigation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.datetime.LocalDate

/**
 * A day (and an item on it) that another screen asks the Calendar to open on: the journal's
 * week strip and its schedule entries lead there. The Calendar takes the request when it
 * next shows, then clears it.
 */
class CalendarRequests {
    data class Request(val date: LocalDate, val selectKey: String? = null)

    private val pending = MutableStateFlow<Request?>(null)
    val request: StateFlow<Request?> = pending.asStateFlow()

    fun open(date: LocalDate, selectKey: String? = null) {
        pending.value = Request(date, selectKey)
    }

    /** Clears [request] once the Calendar has shown it. */
    fun taken(request: Request) {
        pending.compareAndSet(request, null)
    }
}
