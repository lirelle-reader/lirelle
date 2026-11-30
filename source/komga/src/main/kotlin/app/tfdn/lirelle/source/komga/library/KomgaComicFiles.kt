package app.tfdn.lirelle.source.komga.library

import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.BookFile
import app.tfdn.lirelle.core.library.model.BookFileKind
import app.tfdn.lirelle.core.library.model.PagedKind
import app.tfdn.lirelle.core.library.model.VolumeGroup
import app.tfdn.lirelle.source.komga.network.dto.BookDto

/** The media profile of a book Komga reads as pictures (Readium's name for them). */
private const val DivinaProfile = "DIVINA"

/** The media profile of a PDF on Komga. */
private const val PdfProfile = "PDF"

/** The media profile of an EPUB on Komga. */
private const val EpubProfile = "EPUB"

/** The status of a book's media once Komga has analysed it and serves its file or pages. */
private const val ReadyStatus = "READY"

/**
 * The paged reader a book's card opens, whatever the state of its media: a comic (`DIVINA`) or a PDF (`PDF`), whose
 * reader reads a kept copy while Komga serves none of it, or says it is unavailable. Null for an EPUB (which opens
 * the book reader) and for a book whose profile Komga does not know yet.
 */
internal fun pagedKindOf(dto: BookDto): PagedKind? = when (dto.media.mediaProfile) {
    DivinaProfile -> PagedKind.Comic
    PdfProfile -> PagedKind.Pdf
    else -> null
}

/** Whether Komga reads the book's file as an EPUB. */
internal fun isEpub(dto: BookDto): Boolean = dto.media.mediaProfile == EpubProfile

/** Whether [dto] opens in the reader of [group]: comics and PDFs in the page reader, EPUBs in the book reader. */
internal fun matchesGroup(dto: BookDto, group: VolumeGroup): Boolean = when (group) {
    VolumeGroup.Comics -> pagedKindOf(dto) != null
    VolumeGroup.Epub -> isEpub(dto)
}

/**
 * Whether Komga holds the book's file but serves none of it for now: its media is not ready, as Komga has not
 * analysed the file yet, analyses it again since it changed, or could not analyse it.
 */
internal fun filesUnavailable(dto: BookDto): Boolean = dto.media.status != ReadyStatus

/**
 * The book's one file once Komga has analysed it (`READY`): a comic (`DIVINA`), a PDF (`PDF`), or an EPUB (`EPUB`).
 * Its id is the book's, its version the date of its file on the server's disk. Null for a book Komga has not
 * analysed, whose file changed since (`OUTDATED`), or whose profile the app does not read.
 */
internal fun bookFileOf(dto: BookDto): BookFile? {
    if (dto.media.status != ReadyStatus) return null
    val format = when (dto.media.mediaProfile) {
        DivinaProfile -> archiveFormatOf(dto.media.mediaType)
        PdfProfile -> "PDF"
        EpubProfile -> "EPUB"
        else -> return null
    }
    return BookFile(
        id = FileId(dto.id),
        kind = BookFileKind.Text,
        format = format,
        sizeBytes = dto.sizeBytes.takeIf { it > 0 },
        isPrimary = true,
        narrationSeconds = null,
        chapterCount = null,
        contentVersion = dto.fileLastModified?.trim()?.takeIf { it.isNotEmpty() },
    )
}

/** The comic format of an archive of this media type (`application/x-rar-compressed; version=5` is a CBR). */
private fun archiveFormatOf(mediaType: String): String {
    val type = mediaType.substringBefore(';').trim().lowercase()
    return when {
        "rar" in type -> "CBR"
        "7z" in type -> "CB7"
        else -> "CBZ"
    }
}
