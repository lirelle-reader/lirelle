package app.tfdn.lirelle.core.downloads.job

import app.tfdn.lirelle.core.downloads.Downloads
import app.tfdn.lirelle.core.downloads.QueueState
import app.tfdn.lirelle.core.downloads.model.DownloadedBook
import app.tfdn.lirelle.core.downloads.model.WaitReason
import app.tfdn.lirelle.core.ids.platform.PlatformLock
import app.tfdn.lirelle.core.ids.platform.defaultLocaleTag
import app.tfdn.lirelle.core.ids.platform.withLock
import app.tfdn.lirelle.core.session.profile.ProfileScope
import app.tfdn.lirelle.core.session.profile.ProfileSession
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import platform.Foundation.NSBundle
import platform.Foundation.NSByteCountFormatter
import platform.Foundation.NSByteCountFormatterCountStyleDecimal

private data class IosWifiWait(val books: Int, val leftBytes: Long?)

private fun QueueState.wifiWait(): IosWifiWait? {
    if (active != null || waitReason != WaitReason.UnmeteredOnly) return null
    return IosWifiWait(waiting.count { it.failure == null }.coerceAtLeast(1), leftBytes)
}

/**
 * Mirrors Android's `QueueNotices` on iOS using `UNUserNotificationCenter`:
 * - posts a Wi-Fi wait notice (with a "Download now" action) when the queue waits for an unmetered network,
 *   and dismisses it once the queue stops waiting;
 * - posts a batch completion notice each time the queue empties after downloads/updates complete or fail;
 * - cancels all profile notices and suppresses further posts when [close] is called on profile switch/sign-out.
 */
@SingleIn(ProfileScope::class)
class IosQueueNotices internal constructor(
    private val profileId: String,
    private val queue: Flow<QueueState>,
    private val books: Flow<List<DownloadedBook>>,
    private val notifications: IosDownloadNotifications,
    private val strings: IosQueueNoticeStrings = IosQueueNoticeStrings(),
) {
    @Inject
    constructor(
        session: ProfileSession,
        downloads: Downloads,
        notifications: IosDownloadNotifications,
    ) : this(
        profileId = session.profileId,
        queue = downloads.queue,
        books = downloads.books,
        notifications = notifications,
    )

    private val lock = PlatformLock()
    private var closed = false

    /** Dismisses this profile's queue notifications and prevents further posts. */
    fun close() = lock.withLock {
        closed = true
        notifications.cancelProfileQueueNotices(profileId)
    }

    /** Follows the queue and books flows until cancelled. */
    suspend fun run() {
        coroutineScope {
            launch { followWait() }
            launch { followBatches() }
        }
    }

    private suspend fun followWait() {
        var waiting = false
        queue.map { it.wifiWait() }.distinctUntilChanged().collect { wait ->
            if (wait == null) {
                notifications.cancelWifiWait(profileId)
            } else if (!waiting || notifications.isWifiWaitDelivered(profileId)) {
                val title = strings.waitingWifiTitle()
                val body = strings.waitingWifiBody(wait.books, wait.leftBytes)
                lock.withLock {
                    if (!closed) {
                        notifications.notifyWifiWait(profileId, title, body)
                    }
                }
            }
            waiting = wait != null
        }
    }

    private suspend fun followBatches() {
        val count = BatchCount()
        books.collect { currentBooks ->
            count.follow(currentBooks)
            if (currentBooks.nothingLeft()) {
                count.take()?.let { batch ->
                    val title = strings.doneTitle()
                    val body = strings.doneBody(batch)
                    lock.withLock {
                        if (!closed) {
                            notifications.notifyQueueDone(profileId, title, body)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Bilingual (EN / FR) notification formatter for iOS download queue notices.
 * Reads from `Localizable.strings` in the app bundle when present, falling back to built-in
 * EN/FR copy based on [localeTag] so unit tests in `:core:downloads` are deterministic.
 */
internal class IosQueueNoticeStrings(
    private val localeTag: () -> String = ::defaultLocaleTag,
    private val bundleLookup: (key: String) -> String? = ::mainBundleLocalizedString,
    private val formatBytes: (Long) -> String = ::formatDecimalBytes,
) {
    private val isFrench: Boolean
        get() = localeTag().lowercase().startsWith("fr")

    fun waitingWifiTitle(): String = lookup(
        key = "downloads_notification_waiting_wifi",
        en = "Waiting for an unmetered network",
        fr = "En attente d'un réseau non limité",
    )

    fun waitingWifiBody(books: Int, leftBytes: Long?): String {
        val countText = booksCount(books)
        val sizeText = leftBytes?.takeIf { it > 0L }?.let(formatBytes) ?: return countText
        return lookup(
            key = "downloads_notification_waiting_left",
            en = "%1\$@ · %2\$@ left",
            fr = "%1\$@ · %2\$@ restants",
        ).formatTwo(countText, sizeText)
    }

    fun doneTitle(): String = lookup(
        key = "downloads_notification_done",
        en = "Downloads finished",
        fr = "Téléchargements terminés",
    )

    fun doneBody(batch: Batch): String {
        val booksText = doneBooks(batch.books)
        val failedText = doneFailed(batch.failed)
        return when {
            batch.books == 0 -> failedText
            batch.failed > 0 -> "$booksText · $failedText"
            batch.bytes > 0L -> "$booksText · ${formatBytes(batch.bytes)}"
            else -> booksText
        }
    }

    private fun booksCount(count: Int): String = if (count == 1) {
        lookup(
            key = "downloads_notification_books_one",
            en = "%d book",
            fr = "%d livre",
        ).formatInt(count)
    } else {
        lookup(
            key = "downloads_notification_books_other",
            en = "%d books",
            fr = "%d livres",
        ).formatInt(count)
    }

    private fun doneBooks(count: Int): String = if (count == 1) {
        lookup(
            key = "downloads_notification_done_books_one",
            en = "%d book downloaded",
            fr = "%d livre téléchargé",
        ).formatInt(count)
    } else {
        lookup(
            key = "downloads_notification_done_books_other",
            en = "%d books downloaded",
            fr = "%d livres téléchargés",
        ).formatInt(count)
    }

    private fun doneFailed(count: Int): String = if (count == 1) {
        lookup(
            key = "downloads_notification_done_failed_one",
            en = "%d failed",
            fr = "%d en échec",
        ).formatInt(count)
    } else {
        lookup(
            key = "downloads_notification_done_failed_other",
            en = "%d failed",
            fr = "%d en échec",
        ).formatInt(count)
    }

    private fun lookup(key: String, en: String, fr: String): String =
        bundleLookup(key) ?: if (isFrench) fr else en
}

private fun String.formatInt(value: Int): String = replace("%d", value.toString())

private fun String.formatTwo(first: String, second: String): String =
    replace("%1\$@", first).replace("%2\$@", second)

private fun mainBundleLocalizedString(key: String): String? {
    val sentinel = "__LIRELLE_MISSING__"
    val resolved = NSBundle.mainBundle.localizedStringForKey(key, value = sentinel, table = null)
    return resolved.takeIf { it != sentinel && it != key }
}

private fun formatDecimalBytes(bytes: Long): String =
    NSByteCountFormatter.stringFromByteCount(bytes, countStyle = NSByteCountFormatterCountStyleDecimal)
