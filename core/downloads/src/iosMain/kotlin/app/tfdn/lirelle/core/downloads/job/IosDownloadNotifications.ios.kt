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
private const val QueueWaitingPrefix = "download-queue-waiting-"
private const val QueueDonePrefix = "download-queue-done-"

/** `UNNotificationCategory` identifier for the Wi-Fi wait notification with the "Download now" action. */
const val DownloadWifiWaitCategoryId = "DOWNLOAD_WIFI_WAIT"

/** `UNNotificationAction` identifier for allowing queued downloads on cellular immediately. */
const val DownloadNowActionId = "DOWNLOAD_NOW"

/** `userInfo` key carrying the owning profile's id on queue notifications. */
const val DownloadProfileIdUserInfoKey = "profileId"

/**
 * `UNUserNotificationCenter` wrapper for reporting background download completion, failures,
 * and Wi-Fi wait notices on iOS.
 */
class IosDownloadNotifications(
    private val centerProvider: () -> UNUserNotificationCenter = {
        UNUserNotificationCenter.currentNotificationCenter()
    },
    private val postRequest: ((UNNotificationRequest) -> Unit)? = null,
    private val removeIdentifiers: ((List<String>) -> Unit)? = null,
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

    /** Posts or updates the queue-wide Wi-Fi wait notification for [profileId]. */
    fun notifyWifiWait(profileId: String, title: String, body: String) {
        post(
            identifier = queueWaitingId(profileId),
            title = title,
            body = body,
            categoryIdentifier = DownloadWifiWaitCategoryId,
            userInfo = mapOf(DownloadProfileIdUserInfoKey to profileId),
        )
    }

    /** Dismisses the queue-wide Wi-Fi wait notification for [profileId]. */
    fun cancelWifiWait(profileId: String) {
        remove(listOf(queueWaitingId(profileId)))
    }

    /** Posts the queue-wide batch completion notification for [profileId]. */
    fun notifyQueueDone(profileId: String, title: String, body: String) {
        post(
            identifier = queueDoneId(profileId),
            title = title,
            body = body,
            userInfo = mapOf(DownloadProfileIdUserInfoKey to profileId),
        )
    }

    /** Removes all pending and delivered queue notifications belonging to [profileId]. */
    fun cancelProfileQueueNotices(profileId: String) {
        remove(listOf(queueWaitingId(profileId), queueDoneId(profileId)))
    }

    /** Removes any pending or delivered download notifications for [bookId]. */
    fun cancel(bookId: BookId) {
        remove(listOf("$DonePrefix${bookId.value}", "$FailedPrefix${bookId.value}"))
    }

    private fun post(
        identifier: String,
        title: String,
        body: String,
        categoryIdentifier: String? = null,
        userInfo: Map<Any?, Any?> = emptyMap(),
    ) {
        val request = buildDownloadNotificationRequest(
            identifier = identifier,
            title = title,
            body = body,
            categoryIdentifier = categoryIdentifier,
            userInfo = userInfo,
        )
        val hook = postRequest
        if (hook != null) {
            hook(request)
        } else {
            centerProvider().addNotificationRequest(request, withCompletionHandler = null)
        }
    }

    private fun remove(ids: List<String>) {
        val hook = removeIdentifiers
        if (hook != null) {
            hook(ids)
        } else {
            val center = centerProvider()
            center.removePendingNotificationRequestsWithIdentifiers(ids)
            center.removeDeliveredNotificationsWithIdentifiers(ids)
        }
    }
}

internal fun queueWaitingId(profileId: String): String = "$QueueWaitingPrefix$profileId"

internal fun queueDoneId(profileId: String): String = "$QueueDonePrefix$profileId"

internal fun buildDownloadNotificationRequest(
    identifier: String,
    title: String,
    body: String,
    categoryIdentifier: String? = null,
    userInfo: Map<Any?, Any?> = emptyMap(),
): UNNotificationRequest {
    val content = UNMutableNotificationContent().apply {
        setTitle(title)
        setBody(body)
        setSound(UNNotificationSound.defaultSound)
        if (categoryIdentifier != null) {
            setCategoryIdentifier(categoryIdentifier)
        }
        if (userInfo.isNotEmpty()) {
            setUserInfo(userInfo)
        }
    }
    return UNNotificationRequest.requestWithIdentifier(
        identifier = identifier,
        content = content,
        trigger = null,
    )
}
