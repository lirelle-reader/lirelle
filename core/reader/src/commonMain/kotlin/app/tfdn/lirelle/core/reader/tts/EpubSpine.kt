package app.tfdn.lirelle.core.reader.tts

import app.tfdn.lirelle.core.reader.archive.EpubArchive
import app.tfdn.lirelle.core.reader.settings.normalizeLanguageTag

private const val ContainerPath = "META-INF/container.xml"
private const val HexRadix = 16
private const val NibbleShift = 4
private const val MaxPercentStep = 3
private const val DoubleQuotedValueGroup = 2
private const val SingleQuotedValueGroup = 3
private val RootfileTagPattern = Regex("""<rootfile\b[^>]*>""", RegexOption.IGNORE_CASE)
private val ItemTagPattern = Regex("""<item\b[^>]*>""", RegexOption.IGNORE_CASE)
private val ItemRefTagPattern = Regex("""<itemref\b[^>]*>""", RegexOption.IGNORE_CASE)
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
    val containerXml = archive.readEntry(ContainerPath)?.decodeToString()?.takeUnless(::containsDoctype)
        ?: return null
    val opfPath = findOpfPath(containerXml) ?: return null
    val opfXml = archive.readEntry(opfPath)?.decodeToString()?.takeUnless(::containsDoctype)
        ?: return null
    return parseOpfSpine(opfPath, opfXml)
}

internal fun parseOpfSpine(opfPath: String, opfXml: String): EpubSpine? {
    val opfDir = opfPath.substringBeforeLast('/', missingDelimiterValue = "")
    val language = LanguageElementPattern.find(opfXml)
        ?.groupValues
        ?.getOrNull(1)
        ?.let { normalizeLanguageTag(decodeHtmlEntities(it)) }
    val manifest = parseManifest(opfDir, opfXml)
    val sections = parseSpineSections(manifest, opfXml)
    return if (sections.isEmpty()) null else EpubSpine(language = language, sections = sections)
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

private fun findOpfPath(containerXml: String): String? {
    val tag = RootfileTagPattern.find(containerXml)?.value ?: return null
    val rawPath = parseAttributes(tag)["full-path"] ?: return null
    return normalizeRelativeArchivePath(decodeHtmlEntities(rawPath))
}

private fun containsDoctype(xml: String): Boolean = xml.contains("<!DOCTYPE", ignoreCase = true)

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
    val bytes = ByteArray(value.length)
    var byteCount = 0
    var i = 0
    while (i < value.length) {
        val ch = value[i]
        if (ch == '%' && i + MaxPercentStep <= value.length) {
            val high = value[i + 1].digitToIntOrNull(HexRadix)
            val low = value[i + 2].digitToIntOrNull(HexRadix)
            if (high != null && low != null) {
                bytes[byteCount++] = ((high shl NibbleShift) or low).toByte()
                i += MaxPercentStep
                continue
            }
        }
        val encoded = ch.toString().encodeToByteArray()
        for (b in encoded) {
            if (byteCount < bytes.size) {
                bytes[byteCount++] = b
            }
        }
        i++
    }
    return bytes.decodeToString(startIndex = 0, endIndex = byteCount)
}
