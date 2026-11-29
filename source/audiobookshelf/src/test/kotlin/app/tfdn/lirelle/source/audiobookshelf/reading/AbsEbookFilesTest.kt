package app.tfdn.lirelle.source.audiobookshelf.reading

import app.tfdn.lirelle.core.ids.FileId
import app.tfdn.lirelle.core.library.model.BookFileKind
import app.tfdn.lirelle.core.library.model.PagedKind
import app.tfdn.lirelle.source.audiobookshelf.library.AbsBooks
import app.tfdn.lirelle.source.audiobookshelf.library.AbsReadings
import app.tfdn.lirelle.source.audiobookshelf.library.dto.AbsItemDto
import app.tfdn.lirelle.source.audiobookshelf.network.AbsJson
import app.tfdn.lirelle.source.audiobookshelf.testing.RecordedOn
import app.tfdn.lirelle.source.audiobookshelf.testing.expandedItem
import app.tfdn.lirelle.source.audiobookshelf.testing.recordedObject
import app.tfdn.lirelle.source.audiobookshelf.testing.with
import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Test

/** The recorded item [name] of [on] with its primary ebook made a file of [format], as named by the server. */
private fun withEbookFormat(name: String, format: String, on: RecordedOn = RecordedOn.Latest): AbsItemDto {
    val item = recordedObject(name, on)
    val media = item.getValue("media").jsonObject
    val ebook = media.getValue("ebookFile").jsonObject.with("ebookFormat", JsonPrimitive(format))
    val edited = item.with("media", media.with("ebookFile", ebook).with("ebookFormat", JsonPrimitive(format)))
    return AbsJson.decodeFromString(edited.toString())
}

/**
 * An item's primary ebook is one of its book page's files when Lirelle reads its format: an EPUB, a MOBI, an AZW3
 * in the book reader, a PDF in the page reader. A comic, and the supplementary ebooks (a read-aloud EPUB, the
 * other albums), are not. The ebook is not offered to keep until #70.
 */
class AbsEbookFilesTest {

    private val books = AbsBooks("https://abs.example")

    @Test
    fun `an EPUB is the item's primary file, with its format and size, on both versions`() {
        for (on in RecordedOn.entries) {
            val item = expandedItem("item-indes-noires-expanded", on)
            val ebook = item.media.ebookFile!!

            val file = AbsEbookFiles.of(item).single()

            assertThat(file.id).isEqualTo(FileId(item.id + ":" + ebook.ino))
            assertThat(file.kind).isEqualTo(BookFileKind.Text)
            assertThat(file.format).isEqualTo("EPUB")
            assertThat(file.sizeBytes).isEqualTo(ebook.metadata.size)
            assertThat(file.isPrimary).isTrue()
            assertThat(file.keepable).isFalse()
            assertThat(file.narrationSeconds).isNull()
            assertThat(file.contentVersion)
                .isEqualTo(ebook.ino + ":" + ebook.metadata.size + ":" + ebook.metadata.mtimeMs)
        }
    }

    @Test
    fun `an EPUB opens in the book reader, a PDF in the page reader, on both versions`() {
        for (on in RecordedOn.entries) {
            val epub = books.detail(expandedItem("item-indes-noires-expanded", on), AbsReadings.None, "Livres")
            val pdf = books.detail(expandedItem("item-esperanto-expanded", on), AbsReadings.None, "Livres")

            assertThat(epub.readerFile?.format).isEqualTo("EPUB")
            assertThat(epub.isPaged).isFalse()
            assertThat(pdf.pagedFile?.format).isEqualTo("PDF")
            assertThat(pdf.pagedKind).isEqualTo(PagedKind.Pdf)
            assertThat(pdf.readerFile).isNull()
        }
    }

    @Test
    fun `a MOBI and an AZW3 open in the book reader`() {
        for (format in listOf("mobi", "azw3")) {
            val detail = books.detail(withEbookFormat("item-indes-noires-expanded", format), AbsReadings.None, "")

            assertThat(detail.readerFile?.format).isEqualTo(format.uppercase())
        }
    }

    @Test
    fun `a comic is not offered, on both versions`() {
        for (on in RecordedOn.entries) {
            val item = expandedItem("item-asterix-expanded", on)
            val detail = books.detail(item, AbsReadings.None, "BD")

            assertThat(AbsEbookFiles.of(item)).isEmpty()
            assertThat(detail.files).isEmpty()
            assertThat(detail.readerFile).isNull()
            assertThat(detail.isPaged).isFalse()
        }
        assertThat(AbsEbookFiles.of(withEbookFormat("item-indes-noires-expanded", "cbr"))).isEmpty()
    }

    @Test
    fun `an audiobook with an EPUB lists the EPUB before its tracks, and not its read-aloud EPUB`() {
        for (on in RecordedOn.entries) {
            val item = expandedItem("item-h2g2-expanded", on)

            val detail = books.detail(item, AbsReadings.None, "Livres")

            val text = detail.files.filter { it.kind == BookFileKind.Text }
            assertThat(text).hasSize(1)
            assertThat(text.single().id).isEqualTo(FileId(item.id + ":1032806435432659464"))
            assertThat(detail.files.first()).isEqualTo(text.single())
            assertThat(detail.files.count { it.kind == BookFileKind.Audio }).isEqualTo(37)
            assertThat(detail.readerFile).isEqualTo(text.single())
            assertThat(detail.hasAudioFiles).isTrue()
        }
    }

    @Test
    fun `an item without an ebook, or with an ebook of no format Lirelle reads, lists none`() {
        val item = recordedObject("item-indes-noires-expanded")
        val media = item.getValue("media").jsonObject
        val without = item.with("media", media.with("ebookFile", JsonNull).with("ebookFormat", JsonNull))

        assertThat(AbsEbookFiles.of(AbsJson.decodeFromString(without.toString()))).isEmpty()
        assertThat(AbsEbookFiles.of(withEbookFormat("item-indes-noires-expanded", "txt"))).isEmpty()
    }
}
