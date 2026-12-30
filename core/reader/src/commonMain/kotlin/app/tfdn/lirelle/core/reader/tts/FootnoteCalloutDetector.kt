package app.tfdn.lirelle.core.reader.tts

internal val InlineNoterefTags: Set<String> = setOf("a", "sup", "span")

private val NoterefClassTokens: Set<String> = setOf(
    "noteref", "refnote", "footnoteref", "footnote-ref", "footnote_ref",
)
private val WhitespaceRegex = Regex("\\s+")

/** Tracks depth inside a skipped tag tree (e.g., `<script>`, `<svg>`, or inline footnote callouts). */
internal class NestedTagSkipper {
    private var activeTag: String? = null
    private var depth: Int = 0

    val active: Boolean
        get() = activeTag != null

    fun enter(tagName: String) {
        activeTag = tagName
        depth = 1
    }

    /** Consumes [tagName] when currently skipping; returns `true` if the tag was swallowed. */
    fun consume(tagName: String, isClosing: Boolean, isSelfClosing: Boolean): Boolean {
        val current = activeTag ?: return false
        if (tagName == current && !isSelfClosing) {
            if (isClosing) {
                depth--
                if (depth <= 0) activeTag = null
            } else {
                depth++
            }
        }
        return true
    }

    fun reset() {
        activeTag = null
        depth = 0
    }
}

/** Tracks `<sup>` and fragment `<a>` nesting to detect EPUB 2 & EPUB 3 inline footnote callouts. */
internal class FootnoteContext {
    private var supDepth: Int = 0
    private val anchorIsFragment = ArrayDeque<Boolean>()

    fun isCallout(tagName: String, attrs: Map<String, String>): Boolean {
        if (tagName !in InlineNoterefTags) return false
        val hasSemanticNoteref = attrs["epub:type"].hasWhitespaceToken("noteref") ||
            attrs["role"].hasWhitespaceToken("doc-noteref")
        val isSupFragmentAnchor = tagName == "a" && supDepth > 0 && attrs["href"]?.contains('#') == true
        val isFragmentAnchorSup = tagName == "sup" && anchorIsFragment.lastOrNull() == true
        val isClassNoteref = tagName == "a" && attrs["href"] != null &&
            attrs["class"]?.hasAnyWhitespaceToken(NoterefClassTokens) == true
        return hasSemanticNoteref || isSupFragmentAnchor || isFragmentAnchorSup || isClassNoteref
    }

    fun onTag(tagName: String, isClosing: Boolean, isSelfClosing: Boolean, attrs: Map<String, String>) {
        if (isSelfClosing) return
        when (tagName) {
            "sup" -> supDepth = if (isClosing) (supDepth - 1).coerceAtLeast(0) else supDepth + 1
            "a" -> {
                if (isClosing) {
                    if (anchorIsFragment.isNotEmpty()) anchorIsFragment.removeLast()
                } else {
                    anchorIsFragment.addLast(attrs["href"]?.contains('#') == true)
                }
            }
        }
    }

    fun reset() {
        supDepth = 0
        anchorIsFragment.clear()
    }
}

internal fun readTagNameEnd(inner: String, start: Int): Int {
    var end = start
    while (end < inner.length && isTagNameChar(inner[end])) {
        end++
    }
    return end
}

internal fun parseTagAttributes(inner: String, start: Int): Map<String, String> {
    if (start >= inner.length) return emptyMap()
    val attrs = mutableMapOf<String, String>()
    var i = start
    while (i < inner.length) {
        i = skipWhitespace(inner, i)
        if (i >= inner.length || inner[i] == '/') break
        val nameEnd = readTagNameEnd(inner, i)
        if (nameEnd == i) {
            i++
        } else {
            val name = inner.substring(i, nameEnd).lowercase()
            val afterName = skipWhitespace(inner, nameEnd)
            if (afterName < inner.length && inner[afterName] == '=') {
                val (value, nextIndex) = readAttributeValue(inner, skipWhitespace(inner, afterName + 1))
                attrs[name] = value
                i = nextIndex
            } else {
                attrs[name] = ""
                i = afterName
            }
        }
    }
    return attrs
}

private fun String?.hasWhitespaceToken(expected: String): Boolean =
    this != null && split(WhitespaceRegex).any { it.equals(expected, ignoreCase = true) }

private fun String.hasAnyWhitespaceToken(expected: Set<String>): Boolean =
    split(WhitespaceRegex).any { it.lowercase() in expected }

private fun skipWhitespace(text: String, start: Int): Int {
    var i = start
    while (i < text.length && text[i].isWhitespace()) i++
    return i
}

private fun readAttributeValue(inner: String, start: Int): Pair<String, Int> {
    if (start >= inner.length) return "" to start
    val first = inner[start]
    if (first == '"' || first == '\'') {
        val close = inner.indexOf(first, startIndex = start + 1)
        return if (close < 0) {
            inner.substring(start + 1) to inner.length
        } else {
            inner.substring(start + 1, close) to (close + 1)
        }
    }
    var end = start
    while (end < inner.length && !inner[end].isWhitespace() && inner[end] != '/') end++
    return inner.substring(start, end) to end
}
