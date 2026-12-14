package app.daybook.platform

import kotlin.coroutines.resume
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.NSError
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotification
import platform.UserNotifications.UNNotificationPresentationOptionBanner
import platform.UserNotifications.UNNotificationPresentationOptionList
import platform.UserNotifications.UNNotificationPresentationOptionSound
import platform.UserNotifications.UNNotificationPresentationOptions
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNTimeIntervalNotificationTrigger
import platform.UserNotifications.UNUserNotificationCenter
import platform.UserNotifications.UNUserNotificationCenterDelegateProtocol
import platform.darwin.NSObject

/**
 * Local notifications, scheduled on the phone: they fire at their time whether the app
 * is open, in the background or closed. Nothing is sent to a server.
 */
actual object Alerts {
    private val center: UNUserNotificationCenter get() = UNUserNotificationCenter.currentNotificationCenter()

    /**
     * Shows an alert as a banner with its sound while the app is open, too: by default iOS
     * keeps quiet about an app's own notifications while it is in front. Held here, as the
     * centre keeps its delegate weakly.
     */
    private var foreground: NSObject? = null

    private fun installForegroundDelegate() {
        if (foreground != null) return
        val delegate = object : NSObject(), UNUserNotificationCenterDelegateProtocol {
            override fun userNotificationCenter(
                center: UNUserNotificationCenter,
                willPresentNotification: UNNotification,
                withCompletionHandler: (UNNotificationPresentationOptions) -> Unit,
            ) {
                withCompletionHandler(UNNotificationPresentationOptionBanner or UNNotificationPresentationOptionList or UNNotificationPresentationOptionSound)
            }
        }
        foreground = delegate
        center.delegate = delegate
    }

    actual suspend fun requestPermission(): Boolean {
        installForegroundDelegate()
        return suspendCancellableCoroutine { cont ->
            center.requestAuthorizationWithOptions(UNAuthorizationOptionAlert or UNAuthorizationOptionSound) { granted: Boolean, _: NSError? ->
                if (cont.isActive) cont.resume(granted)
            }
        }
    }

    actual fun schedule(id: String, at: Instant, title: String, body: String) {
        installForegroundDelegate()
        val content = UNMutableNotificationContent().apply {
            setTitle(title)
            setBody(body)
            setSound(UNNotificationSound.defaultSound)
        }
        // A trigger needs a positive interval: an alert already due fires in a second.
        val seconds = maxOf(1.0, (at - Clock.System.now()).inWholeMilliseconds / 1000.0)
        val trigger = UNTimeIntervalNotificationTrigger.triggerWithTimeInterval(seconds, repeats = false)
        center.addNotificationRequest(UNNotificationRequest.requestWithIdentifier(id, content, trigger), withCompletionHandler = null)
    }

    actual fun cancel(id: String) {
        center.removePendingNotificationRequestsWithIdentifiers(listOf(id))
        center.removeDeliveredNotificationsWithIdentifiers(listOf(id))
    }
}
