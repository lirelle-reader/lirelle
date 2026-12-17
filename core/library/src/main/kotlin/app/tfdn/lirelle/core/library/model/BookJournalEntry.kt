package app.tfdn.lirelle.core.library.model

import app.tfdn.lirelle.core.ids.BookId
import kotlin.time.Instant

/** Whether a journal query lists active entries or entries in the trash. */
enum class BookJournalStatus { Active, Trashed }

/**
 * A dated reading-journal entry attached to a book.
 *
 * @property clientId client-generated UUID identifying the entry across idempotent retries and updates.
 * @property body required reflection text (trimmed, non-blank).
 * @property quote optional passage quoted from the book.
 * @property chapterTitle optional chapter label captured when the entry was created.
 * @property positionPercent optional reading progress percentage (`0.0..100.0`) captured on creation.
 * @property cfi optional EPUB CFI captured on creation.
 * @property positionSeconds optional audiobook timestamp in seconds captured on creation.
 * @property deletedAt non-null when the entry is in the trash.
 */
data class BookJournalEntry(
    val clientId: String,
    val bookId: BookId,
    val body: String,
    val quote: String? = null,
    val chapterTitle: String? = null,
    val positionPercent: Double? = null,
    val cfi: String? = null,
    val positionSeconds: Double? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
)

/** Payload for creating a new journal entry. */
data class BookJournalDraft(
    val body: String,
    val quote: String? = null,
    val chapterTitle: String? = null,
    val positionPercent: Double? = null,
    val cfi: String? = null,
    val positionSeconds: Double? = null,
)
