package app.tfdn.lirelle.source.audiobookshelf.reading

import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.ReadingPosition
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsMediaProgressDto
import java.time.Instant

// The ebook's place in the account's progress record and the app's place, one into the other, as Audiobookshelf's
// web readers write it (study §7): an EPUB's CFI, a PDF's page from 1 as text, and the progress from 0 to 1.

private const val Percent = 100.0

/** How a CFI starts: Audiobookshelf's web reader takes no other location of an EPUB for one. */
internal const val CfiPrefix = "epubcfi"

/** What stands between the location and the progress in an ebook version. */
private const val VersionSeparator = "|"

/**
 * The version of the ebook's place a record holds: its location and its progress together, as text, which the app
 * compares for equality only. Not `lastUpdate`: every audio write moves it, and a listening on the same item must not
 * pass for a reading elsewhere.
 */
internal val AbsMediaProgressDto.ebookVersion: String
    get() = placeVersion(ebookLocation, ebookProgress)

/** The version of a place made of [location] and [progress]: what a record holds after it is written. */
internal fun placeVersion(location: String?, progress: Double?): String =
    location.orEmpty() + VersionSeparator + (progress ?: 0.0)

/** Whether the record holds a place of the ebook: a location, or a progress past the start. */
internal val AbsMediaProgressDto.hasEbookPlace: Boolean
    get() = !ebookLocation.isNullOrBlank() || (ebookProgress ?: 0.0) > 0.0

/**
 * The ebook's place this record holds, for the file [fileId]: an EPUB's CFI (a location starting with `epubcfi`, as
 * Audiobookshelf's web reader reads one back), or a PDF's page from 1; its percentage, the ebook's progress (100
 * for a book finished); its date, when the record last moved, which an audio write moves too (the reader offers a
 * place only when it is somewhere else as well). A location of neither kind leaves the percentage, which the reader
 * opens at. No record, or one without an ebook place (an audio-only reading, an ebook never opened): at 0, with no
 * place and no date, as a file never opened.
 */
internal fun AbsMediaProgressDto?.readingPosition(fileId: FileId): ReadingPosition {
    if (this == null || !hasEbookPlace) return ReadingPosition(fileId, cfi = null, percent = 0.0, updatedAt = null)
    val location = ebookLocation?.trim().orEmpty()
    val cfi = location.takeIf { it.startsWith(CfiPrefix) }
    val page = location.takeIf { cfi == null }?.toIntOrNull()?.takeIf { it >= 1 }
    val percent = if (isFinished) Percent else ((ebookProgress ?: 0.0) * Percent).coerceIn(0.0, Percent)
    return ReadingPosition(fileId, cfi, percent, lastUpdate?.let(Instant::ofEpochMilli), page = page)
}
