package app.daybook.platform

import kotlin.time.Instant

/** The desktop shows the timer in its window; it schedules nothing outside it. */
actual object Alerts {
    actual suspend fun requestPermission(): Boolean = true
    actual fun schedule(id: String, at: Instant, title: String, body: String) = Unit
    actual fun cancel(id: String) = Unit
}
