package app.tfdn.lirelle.core.reader.tts

import app.tfdn.lirelle.core.library.model.TtsChapterBlock

private const val MaxUnicodeCodePoint = 0x10FFFF
private const val MinSupplementaryCodePoint = 0x10000
private const val HighSurrogateBase = 0xD800
private const val LowSurrogateBase = 0xDC00
private const val SurrogateMask = 0x3FF
private const val SurrogateShift = 10
private const val HexRadix = 16
private const val DecimalRadix = 10
private const val CommentOpen = "<!--"
private const val CommentClose = "-->"
private const val CdataOpen = "<![CDATA["
private const val CdataClose = "]]>"
private const val PiOpen = "<?"
private const val PiClose = "?>"
private const val ClosingTagOffset = 2
private const val SpaceChar = ' '

/**
 * Exact set of HTML block tags matching `tts.js` (and BookOrbit's `htmlToBlocks()` / Foliate's
 * `BLOCK_TAGS`) so extracted block indices align 1:1 with DOM block ranges in the reader WebView.
 */
internal val BlockTags: Set<String> = setOf(
    "article", "aside", "audio", "blockquote", "caption", "details", "dialog", "div",
    "dl", "dt", "dd", "figure", "footer", "form", "figcaption",
    "h1", "h2", "h3", "h4", "h5", "h6", "header", "hgroup", "hr",
    "li", "main", "math", "nav", "ol", "p", "pre", "section", "tr",
)

private val SkippedTags: Set<String> = setOf(
    "head", "script", "style", "noscript", "template", "svg", "title",
)

private val LineBreakTags: Set<String> = setOf("br")

private val NamedEntities: Map<String, String> = mapOf(
    "amp" to "&",
    "lt" to "<",
    "gt" to ">",
    "quot" to "\"",
    "apos" to "'",
    "nbsp" to "\u00A0",
    "ensp" to "\u2002",
    "emsp" to "\u2003",
    "thinsp" to "\u2009",
    "mdash" to "\u2014",
    "ndash" to "\u2013",
    "hellip" to "\u2026",
    "lsquo" to "\u2018",
    "rsquo" to "\u2019",
    "sbquo" to "\u201A",
    "ldquo" to "\u201C",
    "rdquo" to "\u201D",
    "bdquo" to "\u201E",
    "laquo" to "\u00AB",
    "raquo" to "\u00BB",
    "lsaquo" to "\u2039",
    "rsaquo" to "\u203A",
    "oelig" to "\u0153",
    "OElig" to "\u0152",
    "aelig" to "\u00E6",
    "AElig" to "\u00C6",
    "copy" to "\u00A9",
    "reg" to "\u00AE",
    "trade" to "\u2122",
    "deg" to "\u00B0",
    "times" to "\u00D7",
    "divide" to "\u00F7",
    "minus" to "\u2212",
    "euro" to "\u20AC",
    "agrave" to "\u00E0", "Agrave" to "\u00C0",
    "aacute" to "\u00E1", "Aacute" to "\u00C1",
    "acirc" to "\u00E2", "Acirc" to "\u00C2",
    "atilde" to "\u00E3", "Atilde" to "\u00C3",
    "auml" to "\u00E4", "Auml" to "\u00C4",
    "aring" to "\u00E5", "Aring" to "\u00C5",
    "ccedil" to "\u00E7", "Ccedil" to "\u00C7",
    "egrave" to "\u00E8", "Egrave" to "\u00C8",
    "eacute" to "\u00E9", "Eacute" to "\u00C9",
    "ecirc" to "\u00EA", "Ecirc" to "\u00CA",
    "euml" to "\u00EB", "Euml" to "\u00CB",
    "igrave" to "\u00EC", "Igrave" to "\u00CC",
    "iacute" to "\u00ED", "Iacute" to "\u00CD",
    "icirc" to "\u00EE", "Icirc" to "\u00CE",
    "iuml" to "\u00EF", "Iuml" to "\u00CF",
    "ntilde" to "\u00F1", "Ntilde" to "\u00D1",
    "ograve" to "\u00F2", "Ograve" to "\u00D2",
    "oacute" to "\u00F3", "Oacute" to "\u00D3",
    "ocirc" to "\u00F4", "Ocirc" to "\u00D4",
    "otilde" to "\u00F5", "Otilde" to "\u00D5",
    "ouml" to "\u00F6", "Ouml" to "\u00D6",
    "ugrave" to "\u00F9", "Ugrave" to "\u00D9",
    "uacute" to "\u00FA", "Uacute" to "\u00DA",
    "ucirc" to "\u00FB", "Ucirc" to "\u00DB",
    "uuml" to "\u00FC", "Uuml" to "\u00DC",
    "yacute" to "\u00FD", "Yacute" to "\u00DD",
    "yuml" to "\u00FF", "Yuml" to "\u0178",
    "szlig" to "\u00DF",
)

/**
 * Extracts spoken text blocks from an XHTML/HTML chapter string in pure Kotlin.
 * Mirrors `tts.js`'s `collectBlockRanges` walk over [BlockTags] so local TTS chapter blocks match
 * the reader WebView's block indices 1:1.
 */
fun extractHtmlBlocks(html: String): List<TtsChapterBlock> = BlockScanner(html).extract()

private class BlockScanner(private val html: String) {
    private val blocks = mutableListOf<TtsChapterBlock>()
    private val current = StringBuilder()
    private val noterefFallback = StringBuilder()
    private val rawSkip = NestedTagSkipper()
    private val noterefSkip = NestedTagSkipper()
    private val footnotes = FootnoteContext()
    private var lastWasSpace = true
    private var seenBody = false
    private var afterBody = false
    private var seenBlockTag = false
    private var index = 0

    fun extract(): List<TtsChapterBlock> {
        while (index < html.length && !afterBody) {
            if (html[index] == '<') {
                handleMarkup()
            } else {
                handleText()
            }
        }
        flushBlock()
        return blocks
    }

    private fun handleMarkup() {
        when {
            html.startsWith(CommentOpen, index) -> index = indexAfter(html, index + CommentOpen.length, CommentClose)
            html.startsWith(PiOpen, index) -> index = indexAfter(html, index + PiOpen.length, PiClose)
            html.startsWith(CdataOpen, index) -> {
                val contentStart = index + CdataOpen.length
                val end = html.indexOf(CdataClose, startIndex = contentStart)
                val slice = if (end < 0) html.substring(contentStart) else html.substring(contentStart, end)
                when {
                    rawSkip.active -> Unit
                    noterefSkip.active -> noterefFallback.append(slice)
                    else -> appendRaw(slice)
                }
                index = if (end < 0) html.length else end + CdataClose.length
            }
            html.startsWith("<!", index) -> index = indexAfter(html, index + ClosingTagOffset, ">")
            else -> handleTag()
        }
    }

    private fun handleTag() {
        val tagEnd = findTagEnd(html, index + 1)
        if (tagEnd < 0) {
            if (!rawSkip.active && !noterefSkip.active) appendRaw("<")
            if (noterefSkip.active) noterefFallback.append('<')
            index++
            return
        }
        val inner = html.substring(index + 1, tagEnd).trim()
        index = tagEnd + 1
        val isClosing = inner.startsWith('/')
        val isSelfClosing = !isClosing && inner.endsWith('/')
        val nameStart = if (isClosing) 1 else 0
        val nameEnd = readTagNameEnd(inner, nameStart)
        val tagName = inner.substring(nameStart, nameEnd).lowercase()
        if (tagName.isEmpty()) return
        if (rawSkip.consume(tagName, isClosing, isSelfClosing)) return
        if (noterefSkip.consume(tagName, isClosing, isSelfClosing)) {
            if (tagName in BlockTags) handleBlockTag(isClosing)
            return
        }
        val attrs = if (!isClosing && !isSelfClosing && tagName in InlineNoterefTags) {
            parseTagAttributes(inner, nameEnd)
        } else {
            emptyMap()
        }
        dispatchTag(tagName, isClosing, isSelfClosing, attrs)
    }

    private fun dispatchTag(
        tagName: String,
        isClosing: Boolean,
        isSelfClosing: Boolean,
        attrs: Map<String, String>,
    ) {
        val isOpening = !isClosing && !isSelfClosing
        when {
            tagName == "body" && !isClosing -> resetForBody()
            tagName == "body" && seenBody -> afterBody = true
            isOpening && tagName in SkippedTags -> rawSkip.enter(tagName)
            isOpening && footnotes.isCallout(tagName, attrs) -> noterefSkip.enter(tagName)
            tagName == "sup" || tagName == "a" -> footnotes.onTag(tagName, isClosing, isSelfClosing, attrs)
            tagName in LineBreakTags -> appendSeparator()
            tagName in BlockTags -> handleBlockTag(isClosing)
        }
    }

    private fun resetForBody() {
        seenBody = true
        blocks.clear()
        current.clear()
        noterefFallback.clear()
        rawSkip.reset()
        noterefSkip.reset()
        footnotes.reset()
        lastWasSpace = true
        seenBlockTag = false
    }

    private fun handleBlockTag(isClosing: Boolean) {
        if (isClosing) {
            appendSeparator()
        } else if (!seenBlockTag) {
            // Match tts.js collectBlockRanges: leading text before the first block element is ignored.
            current.clear()
            noterefFallback.clear()
            lastWasSpace = true
            seenBlockTag = true
        } else {
            flushBlock()
        }
    }

    private fun handleText() {
        val nextTag = html.indexOf('<', startIndex = index)
        val end = if (nextTag < 0) html.length else nextTag
        if (!rawSkip.active) {
            val decoded = decodeHtmlEntities(html.substring(index, end))
            if (noterefSkip.active) noterefFallback.append(decoded) else appendRaw(decoded)
        }
        index = end
    }

    private fun appendRaw(text: String) {
        for (ch in text) {
            if (isCollapsibleSpace(ch)) {
                appendSeparator()
            } else {
                current.append(ch)
                lastWasSpace = false
            }
        }
    }

    private fun appendSeparator() {
        if (!lastWasSpace && current.isNotEmpty()) {
            current.append(SpaceChar)
            lastWasSpace = true
        }
    }

    private fun flushBlock() {
        val text = current.toString().trim().ifEmpty { noterefFallback.toString().trim() }
        current.clear()
        noterefFallback.clear()
        lastWasSpace = true
        if (text.isNotEmpty()) {
            blocks += TtsChapterBlock(index = blocks.size, text = text)
        }
    }
}

private fun isCollapsibleSpace(ch: Char): Boolean =
    ch == ' ' || ch == '\t' || ch == '\n' || ch == '\r' || ch == '\u00A0' || ch == '\u202F'

private fun findTagEnd(html: String, start: Int): Int {
    var quote: Char? = null
    for (i in start until html.length) {
        val ch = html[i]
        when {
            quote != null -> if (ch == quote) quote = null
            ch == '"' || ch == '\'' -> quote = ch
            ch == '>' -> return i
        }
    }
    return -1
}

private fun indexAfter(html: String, start: Int, delimiter: String): Int {
    val close = html.indexOf(delimiter, startIndex = start)
    return if (close < 0) html.length else close + delimiter.length
}

internal fun isTagNameChar(ch: Char): Boolean = ch.isLetterOrDigit() || ch == '-' || ch == ':' || ch == '_'

/**
 * Decodes standard HTML/XML named entities and decimal/hex numeric character references in pure Kotlin.
 * Unknown entities are preserved verbatim.
 */
internal fun decodeHtmlEntities(input: String): String {
    if ('&' !in input) return input
    val out = StringBuilder(input.length)
    var i = 0
    while (i < input.length) {
        val ch = input[i]
        if (ch != '&') {
            out.append(ch)
            i++
            continue
        }
        val windowEnd = minOf(input.length, i + MaxEntityLength + 1)
        val relativeSemi = input.substring(i + 1, windowEnd).indexOf(';')
        val semi = if (relativeSemi < 0) -1 else i + 1 + relativeSemi
        val decoded = if (semi > i + 1 && semi - i <= MaxEntityLength) {
            resolveEntity(input.substring(i + 1, semi))
        } else {
            null
        }
        if (decoded != null) {
            out.append(decoded)
            i = semi + 1
        } else {
            out.append(ch)
            i++
        }
    }
    return out.toString()
}

private const val MaxEntityLength = 12

private fun resolveEntity(entity: String): String? = when {
    entity.startsWith("#x", ignoreCase = true) ->
        entity.substring(ClosingTagOffset).toIntOrNull(HexRadix)?.let(::codePointToString)
    entity.startsWith('#') ->
        entity.substring(1).toIntOrNull(DecimalRadix)?.let(::codePointToString)
    else -> NamedEntities[entity] ?: NamedEntities[entity.lowercase()]
}

private fun codePointToString(codePoint: Int): String? {
    if (codePoint <= 0 || codePoint > MaxUnicodeCodePoint) return null
    if (codePoint < MinSupplementaryCodePoint) return codePoint.toChar().toString()
    val adjusted = codePoint - MinSupplementaryCodePoint
    val high = (HighSurrogateBase + (adjusted shr SurrogateShift)).toChar()
    val low = (LowSurrogateBase + (adjusted and SurrogateMask)).toChar()
    return "$high$low"
}
