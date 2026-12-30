package app.tfdn.lirelle.core.reader.tts

import kotlin.test.Test
import kotlin.test.assertEquals

class HtmlBlockExtractorTest {

    @Test
    fun extractsHeadingsAndParagraphsInOrder() {
        val html = """
            <html>
              <head><title>Ignored Title</title><style>p { color: red; }</style></head>
              <body>
                <h1>Chapitre premier</h1>
                <p>Première phrase.</p>
                <p>Deuxième phrase.</p>
              </body>
            </html>
        """.trimIndent()

        val blocks = extractHtmlBlocks(html)
        assertEquals(
            listOf("Chapitre premier", "Première phrase.", "Deuxième phrase."),
            blocks.map { it.text },
        )
        assertEquals(listOf(0, 1, 2), blocks.map { it.index })
    }

    @Test
    fun nestedBlocksMatchTtsJsWalk() {
        val html = """
            <body>
              <div class="chapter">
                <section>
                  <p>Un paragraphe.</p>
                  <blockquote><p>Une citation.</p></blockquote>
                </section>
              </div>
              <div>Intro<p>Milieu</p>Suite</div>
            </body>
        """.trimIndent()

        val blocks = extractHtmlBlocks(html)
        assertEquals(
            listOf("Un paragraphe.", "Une citation.", "Intro", "Milieu Suite"),
            blocks.map { it.text },
        )
    }

    @Test
    fun midSentenceLineBreaksAndBrCollapseToSingleSpace() {
        val html = """
            <body>
              <p>Je me souviens encore de cette
              matinée de septembre,<br/>quand la cloche<br />sonna
              dans la cour.</p>
            </body>
        """.trimIndent()

        val blocks = extractHtmlBlocks(html)
        assertEquals(
            listOf("Je me souviens encore de cette matinée de septembre, quand la cloche sonna dans la cour."),
            blocks.map { it.text },
        )
    }

    @Test
    fun footnotesSkipInlineNoterefAndKeepAsideBlock() {
        val html = """
            <body>
              <p>Un mot annoté<sup><a epub:type="noteref" href="#n1">1</a></sup> et la suite.</p>
              <aside epub:type="footnote" id="n1"><p>1. Explication détaillée.</p></aside>
            </body>
        """.trimIndent()

        val blocks = extractHtmlBlocks(html)
        assertEquals(
            listOf("Un mot annoté et la suite.", "1. Explication détaillée."),
            blocks.map { it.text },
        )
    }

    @Test
    fun poeAndEpub2FootnoteCalloutsAreSkipped() {
        val html = """
            <body>
              <p>— Il n’y a pas du tout d’étain sur lui<sup id="cite_ref-1" class="reference"><a xmlns:epub="http://www.idpf.org/2007/ops" href="#cite_note-1" epub:type="noteref">[1]</a></sup>, massa Will.</p>
              <p>On a passé le CANPASS<sup><a class="refnote" href="chunk005_chapter.xhtml#note_N1">1</a></sup>, puis la douane.</p>
              <p>Des pantoufles de vair<a href="#note_2"><sup>2</sup></a>, reprit-elle.</p>
            </body>
        """.trimIndent()

        val blocks = extractHtmlBlocks(html)
        assertEquals(
            listOf(
                "— Il n’y a pas du tout d’étain sur lui, massa Will.",
                "On a passé le CANPASS, puis la douane.",
                "Des pantoufles de vair, reprit-elle.",
            ),
            blocks.map { it.text },
        )
    }

    @Test
    fun normalSuperscriptsAndBodyLinksArePreserved() {
        val html = """
            <body>
              <p>Au 20<sup>e</sup> siècle, le 1<sup>er</sup> mai, 10<sup>6</sup> m<sup>2</sup>.</p>
              <p>Voir le <a href="ch2.xhtml#sec1">chapitre 2</a>.</p>
            </body>
        """.trimIndent()

        val blocks = extractHtmlBlocks(html)
        assertEquals(
            listOf(
                "Au 20e siècle, le 1er mai, 106 m2.",
                "Voir le chapitre 2.",
            ),
            blocks.map { it.text },
        )
    }

    @Test
    fun footnoteOnlyBlockIsRetainedToKeepBlockIndexParity() {
        val html = """
            <body>
              <p><sup><a epub:type="noteref" href="#n1">1</a></sup></p>
              <p>Paragraphe suivant.</p>
            </body>
        """.trimIndent()

        val blocks = extractHtmlBlocks(html)
        assertEquals(listOf("1", "Paragraphe suivant."), blocks.map { it.text })
        assertEquals(listOf(0, 1), blocks.map { it.index })
    }

    @Test
    fun foreignLanguageSpansAndTypographicEntitiesArePreserved() {
        val html = """
            <body>
              <p>&laquo;&nbsp;It&#x2019;s a <span xml:lang="en">wonderful</span> day&nbsp;&raquo;&nbsp;&mdash;&nbsp;dit-il&#8230; L&rsquo;c&oelig;ur l&eacute;ger.</p>
            </body>
        """.trimIndent()

        val blocks = extractHtmlBlocks(html)
        assertEquals(
            listOf("« It’s a wonderful day » — dit-il… L’cœur léger."),
            blocks.map { it.text },
        )
    }

    @Test
    fun skipsHeadScriptStyleSvgCommentsAndProcessingInstructions() {
        val html = """
            <?xml version="1.0" encoding="utf-8"?>
            <html>
              <head><title>Nope</title><script>var a = 1;</script></head>
              <body>
                <!-- comment hidden -->
                <svg><text>vector label</text></svg>
                <style>.x { display: none; }</style>
                <noscript><p>hidden noscript</p></noscript>
                <p>Visible text.</p>
              </body>
            </html>
        """.trimIndent()

        val blocks = extractHtmlBlocks(html)
        assertEquals(listOf("Visible text."), blocks.map { it.text })
    }

    @Test
    fun fallsBackToBodyTextWhenNoBlockTagsExist() {
        val html = "<html><body>Just plain text inside body.</body></html>"
        val blocks = extractHtmlBlocks(html)
        assertEquals(listOf("Just plain text inside body."), blocks.map { it.text })
    }

    @Test
    fun emptyOrImageOnlyBodyReturnsNoBlocks() {
        val html = """<html><body><div class="cover"><img src="cover.jpg" alt="Cover"/></div></body></html>"""
        assertEquals(emptyList(), extractHtmlBlocks(html))
    }

    @Test
    fun wbrDoesNotInsertWhitespace() {
        val html = "<body><p>read<wbr/>along</p></body>"
        assertEquals(listOf("readalong"), extractHtmlBlocks(html).map { it.text })
    }

    @Test
    fun commentedClosingBodyDoesNotTruncateChapter() {
        val html = "<body><p>One</p><!-- </body> --><p>Two</p></body>"
        assertEquals(listOf("One", "Two"), extractHtmlBlocks(html).map { it.text })
    }

    @Test
    fun leadingLooseTextBeforeFirstBlockTagIsIgnored() {
        val html = "<body>Lead<p>One</p><p>Two</p></body>"
        assertEquals(listOf("One", "Two"), extractHtmlBlocks(html).map { it.text })
    }

    @Test
    fun manyBareAmpersandsDecodeLinearlyWithoutDroppingText() {
        val raw = "& ".repeat(200) + "end;"
        val html = "<body><p>$raw</p></body>"
        assertEquals(listOf(raw.trim()), extractHtmlBlocks(html).map { it.text })
    }

    @Test
    fun blockElementInsideNoterefPreservesBlockBoundaries() {
        val html = "<body><div>Start" +
            """<a epub:type="noteref" href="notes.xhtml#n"><div>1</div></a>""" +
            "End</div><p>Next</p></body>"
        assertEquals(listOf("Start", "End", "Next"), extractHtmlBlocks(html).map { it.text })
    }
}
