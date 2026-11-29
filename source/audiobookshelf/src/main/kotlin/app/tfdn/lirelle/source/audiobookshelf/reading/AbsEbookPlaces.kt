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
 * Audiobookshelf's web reader reads one back), or a PDF's page from 1; its percentage, the ebook's own progress,
 * finished or not (a book read again keeps its finished mark); its date [since], when this version of the place
 * stands from as far as this profile knows ([AbsEbookSight.since]), not the record's date, which an audio write moves
 * too: a listening does not make the place newer. A location of neither kind leaves the percentage, which the reader
 * opens at. A finished record without an ebook place (finished by listening, or marked by hand) is at the end, 100 %,
 * with no place. No record, or one without an ebook place and not finished (an audio-only reading, an ebook never
 * opened): at 0, with no place and no date, as a file never opened.
 */
internal fun AbsMediaProgressDto?.readingPosition(fileId: FileId, since: Instant): ReadingPosition {
    if (this == null) return ReadingPosition(fileId, cfi = null, percent = 0.0, updatedAt = null)
    if (!hasEbookPlace) {
        return if (isFinished) {
            ReadingPosition(fileId, cfi = null, percent = Percent, updatedAt = since)
        } else {
            ReadingPosition(fileId, cfi = null, percent = 0.0, updatedAt = null)
        }
    }
    val location = ebookLocation?.trim().orEmpty()
    val cfi = location.takeIf { it.startsWith(CfiPrefix) }
    val page = location.takeIf { cfi == null }?.toIntOrNull()?.takeIf { it >= 1 }
    val percent = ((ebookProgress ?: 0.0) * Percent).coerceIn(0.0, Percent)
    return ReadingPosition(fileId, cfi, percent, since, page = page)
}

/**
 * An ebook's place to write, as Audiobookshelf's web readers write it (study §7), so that each app resumes the
 * other: an EPUB's CFI and the reader's fraction; a PDF's page from 1, as text, and the share of the pages before
 * it, `(page − 1) / pages`. The page reader gives a page's fraction as the pages shown over the pages, `page / pages`
 * for a page shown alone: the share before it is that fraction times `(page − 1) / page`, without the page count,
 * which the source does not know (a spread of two counts its second page: a little ahead). [end] is the end of the
 * book (100 %).
 */
internal data class AbsEbookPlace(val location: String, val progress: Double, val end: Boolean) {

    /** The version the record holds once this place is written. */
    val version: String get() = placeVersion(location, progress)

    companion object {
        /** The place of [page], else of [cfi], at [percent] (0 to 100); null for a place with neither. */
        fun of(cfi: String?, percent: Double, page: Int?): AbsEbookPlace? {
            val fraction = (percent / Percent).coerceIn(0.0, 1.0)
            val end = percent >= Percent
            if (page != null) {
                val number = page.coerceAtLeast(1)
                return AbsEbookPlace(number.toString(), fraction * (number - 1) / number, end)
            }
            return cfi?.takeIf { it.startsWith(CfiPrefix) }?.let { AbsEbookPlace(it, fraction, end) }
        }
    }
}
