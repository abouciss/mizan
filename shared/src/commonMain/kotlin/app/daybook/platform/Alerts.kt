package app.daybook.platform

import kotlin.time.Instant

/**
 * Alerts at a time, even when the app is in the background: the end of a study session
 * or a break. On the iPhone these are local notifications, scheduled on the device.
 */
expect object Alerts {
    /** Asks for permission to alert, once; later calls return the answer. */
    suspend fun requestPermission(): Boolean

    /** Alerts at [at]; a later call with the same [id] replaces it. */
    fun schedule(id: String, at: Instant, title: String, body: String)

    fun cancel(id: String)
}
