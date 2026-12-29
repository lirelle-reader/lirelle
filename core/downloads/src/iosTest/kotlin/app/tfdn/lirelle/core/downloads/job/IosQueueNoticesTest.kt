package app.tfdn.lirelle.core.downloads.job

import app.tfdn.lirelle.core.downloads.QueueEntry
import app.tfdn.lirelle.core.downloads.QueueState
import app.tfdn.lirelle.core.downloads.model.DownloadFormat
import app.tfdn.lirelle.core.downloads.model.DownloadedBook
import app.tfdn.lirelle.core.downloads.model.FormatRecord
import app.tfdn.lirelle.core.downloads.model.FormatState
import app.tfdn.lirelle.core.downloads.model.WaitReason
import app.tfdn.lirelle.core.ids.BookId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import platform.UserNotifications.UNNotificationRequest

class IosQueueNoticesTest {

    @Test
    fun postsAndCancelsWifiWaitNoticeAndRespectsDismissal() = runTest {
        val posted = mutableListOf<UNNotificationRequest>()
        val removed = mutableListOf<List<String>>()
        var delivered = false
        val queue = MutableStateFlow(QueueState(null, emptyList(), null, null))
        val notices = newNotices(posted, removed, queue, MutableStateFlow(emptyList())) { delivered }
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { notices.run() }

        queue.value = QueueState(
            active = null,
            waiting = listOf(
                QueueEntry(BookId("1"), listOf(DownloadFormat.Text), 0, 5_000_000, null),
                QueueEntry(BookId("2"), listOf(DownloadFormat.Text), 0, 10_000_000, null),
            ),
            waitReason = WaitReason.UnmeteredOnly,
            leftBytes = 15_000_000L,
        )
        assertEquals(1, posted.size)
        assertEquals(queueWaitingId("p1"), posted.last().identifier)
        assertEquals("Waiting for an unmetered network", posted.last().content.title)
        assertEquals("2 books · 15 MB left", posted.last().content.body)
        assertEquals(DownloadWifiWaitCategoryId, posted.last().content.categoryIdentifier)
        assertEquals("p1", posted.last().content.userInfo[DownloadProfileIdUserInfoKey])

        // User dismissed the notice (delivered = false); queuing another book must not re-post during same wait.
        delivered = false
        queue.value = queue.value.copy(leftBytes = 20_000_000L)
        assertEquals(1, posted.size)

        // Transition out of Wi-Fi wait must cancel the Wi-Fi wait notice.
        removed.clear()
        queue.value = QueueState(
            active = QueueEntry(BookId("1"), listOf(DownloadFormat.Text), 0, 5_000_000, null),
            waiting = emptyList(),
            waitReason = null,
            leftBytes = 5_000_000L,
        )
        assertTrue(removed.any { queueWaitingId("p1") in it })
        job.cancel()
    }

    @Test
    fun postsDoneBatchNoticeAndSuppressesAfterClose() = runTest {
        val posted = mutableListOf<UNNotificationRequest>()
        val removed = mutableListOf<List<String>>()
        val queue = MutableStateFlow(QueueState(null, emptyList(), null, null))
        val books = MutableStateFlow<List<DownloadedBook>>(emptyList())
        val notices = newNotices(posted, removed, queue, books)
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { notices.run() }

        books.value = listOf(bookRecord(BookId("1"), FormatState.Downloading(1_000_000L, 5_000_000L)))
        books.value = listOf(bookRecord(BookId("1"), FormatState.Complete(5_000_000L)))
        assertEquals(1, posted.size)
        assertEquals(queueDoneId("p1"), posted.last().identifier)
        assertEquals("Downloads finished", posted.last().content.title)
        assertEquals("1 book downloaded · 5 MB", posted.last().content.body)

        notices.close()
        assertEquals(listOf(queueWaitingId("p1"), queueDoneId("p1")), removed.last())

        queue.value = QueueState(
            active = null,
            waiting = listOf(QueueEntry(BookId("3"), listOf(DownloadFormat.Text), 0, null, null)),
            waitReason = WaitReason.UnmeteredOnly,
            leftBytes = null,
        )
        assertEquals(1, posted.size)
        job.cancel()
    }

    @Test
    fun formatsEnglishAndFrenchStringsAccurately() {
        val en = IosQueueNoticeStrings(
            localeTag = { "en-US" },
            bundleLookup = { null },
            formatBytes = { "${it / 1_000_000} MB" },
        )
        assertEquals("Waiting for an unmetered network", en.waitingWifiTitle())
        assertEquals("1 book", en.waitingWifiBody(1, null))
        assertEquals("2 books · 120 MB left", en.waitingWifiBody(2, 120_000_000L))
        assertEquals("Downloads finished", en.doneTitle())
        assertEquals("1 book downloaded · 50 MB", en.doneBody(Batch(1, 50_000_000L, 0)))
        assertEquals("2 books downloaded · 1 failed", en.doneBody(Batch(2, 50_000_000L, 1)))
        assertEquals("2 failed", en.doneBody(Batch(0, 0L, 2)))

        val fr = IosQueueNoticeStrings(
            localeTag = { "fr-FR" },
            bundleLookup = { null },
            formatBytes = { "${it / 1_000_000} Mo" },
        )
        assertEquals("En attente d'un réseau non limité", fr.waitingWifiTitle())
        assertEquals("1 livre", fr.waitingWifiBody(1, null))
        assertEquals("2 livres · 120 Mo restants", fr.waitingWifiBody(2, 120_000_000L))
        assertEquals("Téléchargements terminés", fr.doneTitle())
        assertEquals("1 livre téléchargé · 50 Mo", fr.doneBody(Batch(1, 50_000_000L, 0)))
        assertEquals("2 livres téléchargés · 1 en échec", fr.doneBody(Batch(2, 50_000_000L, 1)))
        assertEquals("2 en échec", fr.doneBody(Batch(0, 0L, 2)))
    }

    private fun bookRecord(bookId: BookId, state: FormatState): DownloadedBook = DownloadedBook(
        bookId = bookId,
        formats = listOf(
            FormatRecord(
                format = DownloadFormat.Text,
                state = state,
                files = emptyList(),
                fileId = null,
                version = null,
                askedAt = Instant.fromEpochSeconds(0),
            ),
        ),
        downloadedAt = Instant.fromEpochSeconds(0),
        lastOpenedAt = null,
    )

    private fun newNotices(
        posted: MutableList<UNNotificationRequest>,
        removed: MutableList<List<String>>,
        queue: MutableStateFlow<QueueState>,
        books: MutableStateFlow<List<DownloadedBook>>,
        isDelivered: suspend (String) -> Boolean = { true },
    ): IosQueueNotices = IosQueueNotices(
        profileId = "p1",
        queue = queue,
        books = books,
        notifications = IosDownloadNotifications(
            postRequest = { posted += it },
            removeIdentifiers = { removed += it },
            isDelivered = isDelivered,
        ),
        strings = IosQueueNoticeStrings(
            localeTag = { "en-US" },
            bundleLookup = { null },
            formatBytes = { "${it / 1_000_000} MB" },
        ),
    )
}
