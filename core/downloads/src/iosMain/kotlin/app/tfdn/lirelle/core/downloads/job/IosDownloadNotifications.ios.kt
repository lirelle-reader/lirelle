package app.tfdn.lirelle.core.downloads.job

import app.tfdn.lirelle.core.ids.BookId
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNUserNotificationCenter

private const val DonePrefix = "download-done-"
private const val FailedPrefix = "download-failed-"

/**
 * `UNUserNotificationCenter` wrapper for reporting background download completion and failures on iOS.
 */
class IosDownloadNotifications(
    private val centerProvider: () -> UNUserNotificationCenter = {
        UNUserNotificationCenter.currentNotificationCenter()
    },
) {

    /** Requests alert + sound notification authorization from the user when needed. */
    suspend fun requestAuthorization(): Boolean = suspendCancellableCoroutine { continuation ->
        centerProvider().requestAuthorizationWithOptions(
            options = UNAuthorizationOptionAlert or UNAuthorizationOptionSound,
        ) { granted, _ ->
            if (continuation.isActive) continuation.resume(granted)
        }
    }

    /** Posts a local notification when [bookId] finishes downloading. */
    fun notifyCompleted(bookId: BookId, title: String, body: String) {
        post(identifier = "$DonePrefix${bookId.value}", title = title, body = body)
    }

    /** Posts a local notification when [bookId] fails to download. */
    fun notifyFailed(bookId: BookId, title: String, body: String) {
        post(identifier = "$FailedPrefix${bookId.value}", title = title, body = body)
    }

    /** Removes any pending or delivered download notifications for [bookId]. */
    fun cancel(bookId: BookId) {
        val ids = listOf("$DonePrefix${bookId.value}", "$FailedPrefix${bookId.value}")
        val center = centerProvider()
        center.removePendingNotificationRequestsWithIdentifiers(ids)
        center.removeDeliveredNotificationsWithIdentifiers(ids)
    }

    private fun post(identifier: String, title: String, body: String) {
        centerProvider().addNotificationRequest(
            buildDownloadNotificationRequest(identifier, title, body),
            withCompletionHandler = null,
        )
    }
}

internal fun buildDownloadNotificationRequest(
    identifier: String,
    title: String,
    body: String,
): UNNotificationRequest {
    val content = UNMutableNotificationContent().apply {
        setTitle(title)
        setBody(body)
        setSound(UNNotificationSound.defaultSound)
    }
    return UNNotificationRequest.requestWithIdentifier(
        identifier = identifier,
        content = content,
        trigger = null,
    )
}
