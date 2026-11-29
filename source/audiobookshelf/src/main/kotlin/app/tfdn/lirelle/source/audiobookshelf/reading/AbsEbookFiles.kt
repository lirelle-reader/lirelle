package app.tfdn.lirelle.source.audiobookshelf.reading

import app.tfdn.lirelle.core.library.model.BookFile
import app.tfdn.lirelle.core.library.model.BookFileKind
import app.tfdn.lirelle.source.audiobookshelf.library.AbsFormats
import app.tfdn.lirelle.source.audiobookshelf.library.absUuid
import app.tfdn.lirelle.source.audiobookshelf.library.asItemFileId
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsEbookFileDto
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsItemDto

/**
 * The ebook of an item, as its book page lists it (spec 2026-11-29-069, §2): its primary ebook alone, when Lirelle
 * reads its format ([AbsFormats.ReadEbooks]). A comic (CBZ, CBR) is not offered: Audiobookshelf makes one item of
 * a series folder, serves only the whole archive of its first album and keeps one place per item, while Lirelle
 * reads comics page by page from the server. The supplementary ebooks (a read-aloud EPUB, the other albums, a
 * MOBI beside an EPUB) are not offered either. The ebook is not offered to keep ([BookFile.keepable] false) until
 * the downloads come (#70).
 */
internal object AbsEbookFiles {

    /**
     * The primary ebook of [item] as a book file, in a list of one; none for an item without one, or with one of a
     * format Lirelle does not read. Its content version is its file's inode, size and date: the reader keeps a file
     * fetched by it, and a file replaced on the server is fetched again.
     */
    fun of(item: AbsItemDto): List<BookFile> {
        val ebook = item.media.ebookFile ?: return emptyList()
        val ino = ebook.ino?.absUuid() ?: return emptyList()
        val format = formatOf(item, ebook) ?: return emptyList()
        val size = ebook.metadata.size
        return listOf(
            BookFile(
                id = item.id.asItemFileId(ino),
                kind = BookFileKind.Text,
                format = format.uppercase(),
                sizeBytes = size,
                isPrimary = true,
                narrationSeconds = null,
                chapterCount = null,
                contentVersion = "$ino:${size ?: ""}:${ebook.metadata.mtimeMs ?: ""}",
                keepable = false,
            ),
        )
    }

    /**
     * The ebook's format in lower case when Lirelle reads it: the one the item names ([AbsFormats.ebookFormat]),
     * else its file's extension.
     */
    private fun formatOf(item: AbsItemDto, ebook: AbsEbookFileDto): String? =
        (AbsFormats.ebookFormat(item) ?: ebook.metadata.ext?.removePrefix(".")?.trim()?.lowercase())
            ?.takeIf { it in AbsFormats.ReadEbooks }
}
