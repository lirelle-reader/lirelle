@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package app.tfdn.lirelle.core.reader.archive

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import okio.openZip
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSXMLParser
import platform.Foundation.NSXMLParserDelegateProtocol
import platform.Foundation.create
import platform.darwin.NSObject

private const val ContainerPath = "META-INF/container.xml"
private const val EncryptionPath = "META-INF/encryption.xml"
private val LicencePaths = listOf("META-INF/rights.xml", "META-INF/license.lcpl")
private val Obfuscations = setOf("http://www.idpf.org/2008/embedding", "http://ns.adobe.com/pdf/enc#RC")
private const val MaxXmlBytes = 1024 * 1024

actual fun checkEpub(file: Path): EpubCheckResult {
    val zip = try {
        FileSystem.SYSTEM.openZip(file)
    } catch (_: IOException) {
        return EpubCheckResult.Refused(EpubProblem.NotAnArchive)
    }
    val problem = problemOf(zip)
    return problem?.let(EpubCheckResult::Refused) ?: EpubCheckResult.Ok
}

private fun problemOf(zip: FileSystem): EpubProblem? {
    val entryCount = countEntries(zip)
    return when {
        entryCount < 0 || entryCount > MaxArchiveEntries -> EpubProblem.NotAnEpub
        !hasPackage(zip) -> EpubProblem.NotAnEpub
        LicencePaths.any { zip.exists("/$it".toPath()) } -> EpubProblem.Protected
        isEncrypted(zip) -> EpubProblem.Protected
        else -> null
    }
}

private fun countEntries(zip: FileSystem): Int = try {
    zip.listRecursively("/".toPath()).count()
} catch (_: IOException) {
    -1
}

private fun hasPackage(zip: FileSystem): Boolean {
    val packages = attributes(zip, ContainerPath, element = "rootfile", attribute = "full-path").orEmpty()
    return packages.any {
        it.isNotEmpty() && zip.metadataOrNull("/$it".toPath())?.isRegularFile == true
    }
}

private fun isEncrypted(zip: FileSystem): Boolean {
    if (!zip.exists("/$EncryptionPath".toPath())) return false
    val algorithms = attributes(zip, EncryptionPath, element = "EncryptionMethod", attribute = "Algorithm")
    return algorithms == null || algorithms.any { it !in Obfuscations }
}

private fun attributes(zip: FileSystem, path: String, element: String, attribute: String): List<String>? = try {
    val entryPath = "/$path".toPath()
    if (!zip.exists(entryPath)) return null
    val bytes = zip.read(entryPath) {
        val out = ByteArray(MaxXmlBytes + 1)
        var total = 0
        while (total < out.size) {
            val read = read(out, total, out.size - total)
            if (read < 0) break
            total += read
        }
        if (total > MaxXmlBytes) null else out.copyOf(total)
    } ?: return null
    parseXmlAttributes(bytes, element, attribute)
} catch (_: IOException) {
    null
}

private fun parseXmlAttributes(xml: ByteArray, element: String, attribute: String): List<String>? {
    if (xml.isEmpty()) return null
    val text = xml.decodeToString()
    if (text.contains("<!DOCTYPE", ignoreCase = true)) return null
    val data = xml.usePinned { pinned ->
        NSData.create(bytes = pinned.addressOf(0), length = xml.size.convert())
    }
    val collector = XmlAttributeCollector(element, attribute)
    val parser = NSXMLParser(data = data).apply {
        shouldProcessNamespaces = true
        shouldResolveExternalEntities = false
        delegate = collector
    }
    return if (parser.parse() && !collector.failed) collector.found else null
}

private class XmlAttributeCollector(
    private val targetElement: String,
    private val targetAttribute: String,
) : NSObject(), NSXMLParserDelegateProtocol {
    val found = mutableListOf<String>()
    var failed = false

    override fun parser(
        parser: NSXMLParser,
        didStartElement: String,
        namespaceURI: String?,
        qualifiedName: String?,
        attributes: Map<Any?, *>,
    ) {
        if (didStartElement == targetElement) {
            val value = attributes[targetAttribute]?.toString().orEmpty()
            found += value
        }
    }

    override fun parser(parser: NSXMLParser, parseErrorOccurred: NSError) {
        failed = true
    }
}
