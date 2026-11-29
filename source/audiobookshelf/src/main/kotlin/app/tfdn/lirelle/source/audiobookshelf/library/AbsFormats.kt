package app.tfdn.lirelle.source.audiobookshelf.library

import app.tfdn.lirelle.core.library.model.CoverShape
import app.tfdn.lirelle.core.library.model.FormatFilter
import app.tfdn.lirelle.core.library.model.MediaProfile
import app.tfdn.lirelle.core.library.model.PagedKind
import app.tfdn.lirelle.core.library.model.isEpubFormat
import app.tfdn.lirelle.core.library.model.pagedKindOf
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsItemDto
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsMediaDto

/**
 * What an Audiobookshelf item holds, from whichever shape of it came: audio when it counts tracks or audio files,
 * or lists some (a whole item on 2.26 counts nothing); its ebook's format from the format it names, else from its
 * ebook file. An EPUB, a MOBI, an AZW3 or a PDF is read (#69); a comic (CBZ, CBR) is listed and filtered as one,
 * but not read (spec 2026-11-29-069, §2).
 */
internal object AbsFormats {

    /** The ebooks the book reader lays out: EPUB, MOBI, AZW3. */
    val ReflowableEbooks = setOf("epub", "mobi", "azw3")

    /** The ebooks the page reader shows: PDF. A comic (CBZ, CBR) is not read (spec 2026-11-29-069, §2). */
    val PagedEbooks = setOf("pdf")

    /** Every ebook format Lirelle reads, in one reader or the other. */
    val ReadEbooks = ReflowableEbooks + PagedEbooks

    /** The format of the item's ebook, in lower case; null for an item without one. */
    fun ebookFormat(item: AbsItemDto): String? = item.media.ebookFormat()

    /** Whether the item has an ebook Lirelle reads: an EPUB, a MOBI, an AZW3 or a PDF. */
    fun readsEbook(item: AbsItemDto): Boolean = ebookFormat(item) in ReadEbooks

    /**
     * Whether Lirelle reads the item's ebook, when it has one: false for an ebook of another format (a comic: CBZ,
     * CBR, spec 2026-11-29-069, §2), so that Read is offered nowhere for it; true for an item without an ebook,
     * whose media say the rest.
     */
    fun readable(item: AbsItemDto): Boolean = ebookFormat(item)?.let { it in ReadEbooks } ?: true

    /** The format groups the item is in: an audiobook with an EPUB is in both. */
    fun of(item: AbsItemDto): Set<FormatFilter> = buildSet {
        if (item.media.hasAudio) add(FormatFilter.Audio)
        val ebook = item.media.ebookFormat()
        when {
            isEpubFormat(ebook) -> add(FormatFilter.Epub)
            pagedKindOf(ebook) == PagedKind.Pdf -> add(FormatFilter.Pdf)
            pagedKindOf(ebook) == PagedKind.Comic -> add(FormatFilter.Comics)
        }
    }

    /** What the item offers: audio, an ebook of any format, both, or nothing told (as text, the app's default). */
    fun media(item: AbsItemDto): MediaProfile {
        val audio = item.media.hasAudio
        val text = item.media.ebookFormat() != null
        return when {
            audio && text -> MediaProfile.TextAndAudio
            audio -> MediaProfile.AudioOnly
            else -> MediaProfile.TextOnly
        }
    }

    /**
     * The shape of the item's cover: square for a book that is audio only, a book's for any other, whatever its
     * library's settings say. An ebook of any format, one Lirelle does not read (MOBI, AZW3) too, has a portrait
     * cover, with audio or not, and a library set to square covers would crop it; an item with neither has none to
     * crop and gets the app's default. The formats are those of [media], so a whole item on 2.26 is read by its
     * tracks and its ebook file.
     */
    fun coverShape(item: AbsItemDto): CoverShape =
        if (media(item) == MediaProfile.AudioOnly) CoverShape.Square else CoverShape.Portrait

    /** What the pages of the item's ebook are, for a PDF or a comic; null for any other item. */
    fun pagedKind(item: AbsItemDto): PagedKind? = pagedKindOf(item.media.ebookFormat())
}

/** The item has audio: counted on a list's item and on 2.38's whole item, listed on 2.26's. */
private val AbsMediaDto.hasAudio: Boolean
    get() = (numTracks ?: 0) > 0 || (numAudioFiles ?: 0) > 0 || tracks.isNotEmpty() || audioFiles.isNotEmpty()

/** The format of the item's ebook, in lower case; null for an item without one. */
private fun AbsMediaDto.ebookFormat(): String? =
    (ebookFormat ?: ebookFile?.ebookFormat)?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
