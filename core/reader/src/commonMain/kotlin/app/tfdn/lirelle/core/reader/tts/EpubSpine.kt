package app.tfdn.lirelle.core.reader.tts

import app.tfdn.lirelle.core.reader.archive.EpubArchive
import app.tfdn.lirelle.core.reader.settings.normalizeLanguageTag
import okio.Buffer

private const val ContainerPath = "META-INF/container.xml"
private const val HexRadix = 16
private const val NibbleShift = 4
private const val MaxPercentStep = 3
private const val DoubleQuotedValueGroup = 2
private const val SingleQuotedValueGroup = 3
private const val CommentOpen = "<!--"
private const val CommentClose = "-->"
private const val CdataOpen = "<![CDATA["
private const val CdataClose = "]]>"
private val RootfileTagPattern = Regex("""<(?:[a-zA-Z0-9_.\-]+:)?rootfile\b[^>]*>""", RegexOption.IGNORE_CASE)
private val ItemTagPattern = Regex("""<(?:[a-zA-Z0-9_.\-]+:)?item\b[^>]*>""", RegexOption.IGNORE_CASE)
private val ItemRefTagPattern = Regex("""<(?:[a-zA-Z0-9_.\-]+:)?itemref\b[^>]*>""", RegexOption.IGNORE_CASE)
private val LanguageElementPattern = Regex(
    """<(?:\w+:)?language\b[^>]*>([^<]+)</(?:\w+:)?language>""",
    RegexOption.IGNORE_CASE,
)
private val AttributePattern = Regex("""([a-zA-Z0-9_:\-]+)\s*=\s*(?:"([^"]*)"|'([^']*)')""")

/**
 * Parsed EPUB reading metadata used by on-device TTS to locate spine XHTML documents in exact
 * reading order (aligned 1:1 with Foliate's `book.sections` index).
 */
data class EpubSpine(
    val language: String?,
    val sections: List<String>,
)

/**
 * Reads `META-INF/container.xml` and the referenced OPF package from [archive].
 * Refuses documents containing `<!DOCTYPE` to mirror `EpubCheck`.
 * Returns null if the container or OPF is missing, malformed, or unsafe.
 */
fun parseEpubSpine(archive: EpubArchive): EpubSpine? {
    val containerXml = archive.readEntry(ContainerPath)
        ?.decodeToString()
        ?.takeUnless { it.contains("<!DOCTYPE", ignoreCase = true) }
    val opfPath = containerXml
        ?.let(::stripXmlCommentsAndCdata)
        ?.let { RootfileTagPattern.find(it)?.value }
        ?.let { parseAttributes(it)["full-path"] }
        ?.let { normalizeRelativeArchivePath(decodeHtmlEntities(it)) }
    val opfXml = opfPath
        ?.let(archive::readEntry)
        ?.decodeToString()
        ?.takeUnless { it.contains("<!DOCTYPE", ignoreCase = true) }
    return if (opfPath != null && opfXml != null) {
        parseOpfSpine(opfPath, stripXmlCommentsAndCdata(opfXml))
    } else {
        null
    }
}

internal fun parseOpfSpine(opfPath: String, opfXml: String): EpubSpine? {
    val cleaned = stripXmlCommentsAndCdata(opfXml)
    val opfDir = opfPath.substringBeforeLast('/', missingDelimiterValue = "")
    val language = LanguageElementPattern.find(cleaned)
        ?.groupValues
        ?.getOrNull(1)
        ?.let { normalizeLanguageTag(decodeHtmlEntities(it)) }
    val manifest = parseManifest(opfDir, cleaned)
    val sections = parseSpineSections(manifest, cleaned)
    return if (sections.isEmpty()) null else EpubSpine(language = language, sections = sections)
}

internal fun stripXmlCommentsAndCdata(xml: String): String {
    if (CommentOpen !in xml && CdataOpen !in xml) return xml
    val out = StringBuilder(xml.length)
    var i = 0
    while (i < xml.length) {
        when {
            xml.startsWith(CommentOpen, i) -> {
                val end = xml.indexOf(CommentClose, startIndex = i + CommentOpen.length)
                i = if (end < 0) xml.length else end + CommentClose.length
            }
            xml.startsWith(CdataOpen, i) -> {
                val end = xml.indexOf(CdataClose, startIndex = i + CdataOpen.length)
                i = if (end < 0) xml.length else end + CdataClose.length
            }
            else -> {
                out.append(xml[i])
                i++
            }
        }
    }
    return out.toString()
}

private fun parseManifest(opfDir: String, opfXml: String): Map<String, String> = buildMap {
    for (match in ItemTagPattern.findAll(opfXml)) {
        val attrs = parseAttributes(match.value)
        val id = attrs["id"]
        val rawHref = attrs["href"]
        if (id != null && rawHref != null) {
            resolveArchiveHref(opfDir, decodeHtmlEntities(rawHref))?.let { put(id, it) }
        }
    }
}

private fun parseSpineSections(manifest: Map<String, String>, opfXml: String): List<String> = buildList {
    for (match in ItemRefTagPattern.findAll(opfXml)) {
        val idref = parseAttributes(match.value)["idref"]
        val sectionPath = idref?.let(manifest::get)
        if (sectionPath != null) add(sectionPath)
    }
}

private fun parseAttributes(tag: String): Map<String, String> = buildMap {
    for (match in AttributePattern.findAll(tag)) {
        val name = match.groupValues[1].lowercase()
        val value = match.groupValues[DoubleQuotedValueGroup].ifEmpty { match.groupValues[SingleQuotedValueGroup] }
        put(name, value)
    }
}

/**
 * Resolves [rawHref] relative to [baseDir], strips `#fragment` and `?query`, percent-decodes UTF-8
 * bytes without JVM-only APIs, and rejects any path escaping the archive root or using backslashes.
 */
internal fun resolveArchiveHref(baseDir: String, rawHref: String): String? {
    val withoutFragment = rawHref.substringBefore('#').substringBefore('?')
    if (withoutFragment.isBlank()) return null
    val decoded = percentDecodeUtf8(withoutFragment)
    val combined = when {
        decoded.startsWith('/') -> decoded.trimStart('/')
        baseDir.isEmpty() -> decoded
        else -> "$baseDir/$decoded"
    }
    return normalizeRelativeArchivePath(combined)
}

private fun normalizeRelativeArchivePath(path: String): String? {
    if ('\\' in path || path.isBlank()) return null
    val segments = mutableListOf<String>()
    for (part in path.split('/')) {
        when (part) {
            "", "." -> Unit
            ".." -> if (segments.isEmpty()) return null else segments.removeAt(segments.lastIndex)
            else -> segments += part
        }
    }
    return if (segments.isEmpty()) null else segments.joinToString("/")
}

internal fun percentDecodeUtf8(value: String): String {
    if ('%' !in value) return value
    val buffer = Buffer()
    var runStart = 0
    var i = 0
    while (i < value.length) {
        val decodedByte = decodePercentByte(value, i)
        if (decodedByte != null) {
            if (i > runStart) buffer.writeUtf8(value, runStart, i)
            buffer.writeByte(decodedByte)
            i += MaxPercentStep
            runStart = i
        } else {
            i++
        }
    }
    if (runStart < value.length) buffer.writeUtf8(value, runStart, value.length)
    return buffer.readUtf8()
}

private fun decodePercentByte(value: String, index: Int): Int? {
    if (value[index] != '%' || index + MaxPercentStep > value.length) return null
    val high = value[index + 1].digitToIntOrNull(HexRadix) ?: return null
    val low = value[index + 2].digitToIntOrNull(HexRadix) ?: return null
    return (high shl NibbleShift) or low
}
