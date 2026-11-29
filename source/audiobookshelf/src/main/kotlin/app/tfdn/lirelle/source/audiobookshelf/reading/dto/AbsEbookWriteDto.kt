package app.tfdn.lirelle.source.audiobookshelf.reading.dto

import kotlinx.serialization.Serializable

// What Lirelle sends to Audiobookshelf when it reads an ebook. A field always sent has no default (`AbsJson` leaves
// a default out of what it writes); one sent only sometimes is null by default, and left out then.

/**
 * The ebook's part of a progress record, and nothing else: the audio's place in the same record is left alone. The
 * location is an EPUB's CFI or a PDF's page from 1, as text; the progress from 0 to 1; the date in milliseconds since
 * the epoch, which the server keeps as the record's. [isFinished] is sent only to change the finished mark: `true`
 * at the end of the book; `false` to clear the mark of a book read again.
 */
@Serializable
internal data class AbsEbookWriteDto(
    val ebookLocation: String,
    val ebookProgress: Double,
    val lastUpdate: Long,
    val isFinished: Boolean? = null,
)
