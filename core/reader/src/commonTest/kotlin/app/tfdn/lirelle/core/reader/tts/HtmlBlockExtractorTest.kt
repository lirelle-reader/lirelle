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
    fun footnotesKeepInlineRefAndSeparateAsideBlock() {
        val html = """
            <body>
              <p>Un mot annoté<sup><a epub:type="noteref" href="#n1">1</a></sup> et la suite.</p>
              <aside epub:type="footnote" id="n1"><p>1. Explication détaillée.</p></aside>
            </body>
        """.trimIndent()

        val blocks = extractHtmlBlocks(html)
        assertEquals(
            listOf("Un mot annoté1 et la suite.", "1. Explication détaillée."),
            blocks.map { it.text },
        )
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
}
