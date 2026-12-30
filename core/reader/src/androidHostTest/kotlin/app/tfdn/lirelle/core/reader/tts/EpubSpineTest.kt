package app.tfdn.lirelle.core.reader.tts

import app.tfdn.lirelle.core.reader.archive.EpubArchive
import app.tfdn.lirelle.core.reader.archive.epub
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toOkioPath
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EpubSpineTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val sampleOpf = """
        <?xml version="1.0" encoding="UTF-8"?>
        <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
          <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
            <dc:title>Le Temps des secrets</dc:title>
            <dc:language>fr-FR</dc:language>
          </metadata>
          <manifest>
            <item id="ch1" href="text/Chapitre%201.xhtml" media-type="application/xhtml+xml"/>
            <item id="div" href="text/divider.xhtml" media-type="application/xhtml+xml"/>
            <item id="ch2" href="text/ch2.xhtml" media-type="application/xhtml+xml"/>
            <item id="bad" href="../../escape.xhtml" media-type="application/xhtml+xml"/>
          </manifest>
          <spine>
            <itemref idref="ch1"/>
            <itemref idref="div"/>
            <itemref idref="ch2"/>
            <itemref idref="bad"/>
          </spine>
        </package>
    """.trimIndent()

    @Test
    fun `parses language, percent-decoded hrefs, and ignores escaping paths`() {
        val file = epub(
            folder.newFile("book.epub").toOkioPath(),
            "OEBPS/content.opf" to sampleOpf,
            "OEBPS/text/Chapitre 1.xhtml" to "<html><body><p>Premier</p></body></html>",
            "OEBPS/text/divider.xhtml" to "<html><body><img src='sep.png'/></body></html>",
            "OEBPS/text/ch2.xhtml" to "<html><body><p>Second</p></body></html>",
        )

        EpubArchive(file).use { archive ->
            val spine = parseEpubSpine(archive)
            assertThat(spine).isNotNull()
            assertThat(spine!!.language).isEqualTo("fr")
            assertThat(spine.sections).containsExactly(
                "OEBPS/text/Chapitre 1.xhtml",
                "OEBPS/text/divider.xhtml",
                "OEBPS/text/ch2.xhtml",
            ).inOrder()
        }
    }

    @Test
    fun `rejects opf containing doctype`() {
        val file = epub(
            folder.newFile("doctype.epub").toOkioPath(),
            "OEBPS/content.opf" to """<!DOCTYPE package SYSTEM "http://evil"><package/>""",
        )

        EpubArchive(file).use { archive ->
            assertThat(parseEpubSpine(archive)).isNull()
        }
    }

    @Test
    fun `local chapter source reads chapters, skips divider, handles bounds, and closes idempotently`() =
        runTest {
            val file = epub(
                folder.newFile("source.epub").toOkioPath(),
                "OEBPS/content.opf" to sampleOpf,
                "OEBPS/text/Chapitre 1.xhtml" to "<html><body><p>Premier</p></body></html>",
                "OEBPS/text/divider.xhtml" to "<html><body><img src='sep.png'/></body></html>",
                "OEBPS/text/ch2.xhtml" to "<html><body><p>Second</p></body></html>",
            )

            val source = LocalEpubChapterSource(file)
            assertThat(source.language()).isEqualTo("fr")
            assertThat(source.chapterCount()).isEqualTo(3)
            assertThat(source.chapterText(0)?.blocks?.map { it.text }).containsExactly("Premier")
            assertThat(source.chapterText(1)?.blocks).isEmpty()
            assertThat(source.chapterText(2)?.blocks?.map { it.text }).containsExactly("Second")
            assertThat(source.chapterText(3)).isNull()

            source.close()
            source.close()
            assertThat(source.chapterText(0)).isNull()
        }
}
