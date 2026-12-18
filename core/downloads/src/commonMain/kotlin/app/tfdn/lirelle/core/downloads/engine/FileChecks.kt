package app.tfdn.lirelle.core.downloads.engine

import app.tfdn.lirelle.core.downloads.model.FileKind
import app.tfdn.lirelle.core.reader.archive.EpubCheckResult
import app.tfdn.lirelle.core.reader.archive.EpubProblem
import app.tfdn.lirelle.core.reader.archive.checkEpub
import app.tfdn.lirelle.core.session.PlatformFileSystem
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.buffer
import okio.use

/** What every PDF starts with. */
private val PdfMark = "%PDF".encodeToByteArray()

/** What a JPEG, a PNG, a GIF and a BMP start with. */
private val PictureMarks = listOf(
    byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()),
    byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A),
    "GIF8".encodeToByteArray(),
    "BM".encodeToByteArray(),
)

/** A WebP is a RIFF file, which says after its length that it is a WebP. */
private val RiffMark = "RIFF".encodeToByteArray()
private val WebpMark = "WEBP".encodeToByteArray()
private const val WebpMarkAt = 8
private const val PictureStart = 12

/**
 * An AVIF and a HEIF are files of the ISO family: after the length of their first box comes its mark, then the
 * brand, which says a picture, one or a sequence, or anything else of the family: a film, a sound.
 */
private val IsoMark = "ftyp".encodeToByteArray()
private const val IsoMarkAt = 4
private const val IsoBrandAt = 8
private val PictureBrands = listOf("avif", "avis", "heic", "heix", "hevc", "mif1", "msf1")
    .map { it.encodeToByteArray() }

/**
 * Whether [file], received whole, is what this kind says: an EPUB by the reader's check, a PDF and a page by
 * their first bytes. The other kinds are taken as they come: an audio file is the player's to judge, and a
 * Kindle book or a FictionBook the reader's.
 */
internal fun FileKind.isKindOf(file: Path, fileSystem: FileSystem = PlatformFileSystem): Boolean = when (this) {
    FileKind.Epub -> isEpub(file)
    FileKind.Pdf -> isPdf(fileSystem, file)
    FileKind.Page -> isPicture(fileSystem, file)
    FileKind.Audio, FileKind.Book -> true
}

/** A protected EPUB is one: it is kept, and the reader says what it is when it opens it. */
private fun isEpub(file: Path): Boolean = when (val check = checkEpub(file)) {
    EpubCheckResult.Ok -> true
    is EpubCheckResult.Refused -> check.problem == EpubProblem.Protected
}

/**
 * A page is a picture, as the server serves it or draws it, in any format the page reader draws: a JPEG, a
 * PNG, a GIF, a BMP, a WebP, an AVIF or a HEIF by its first bytes, and not empty. It is not decoded: the page
 * reader says what it makes of it. What the server answers in the place of a picture, an error in text, is no
 * page.
 */
private fun isPicture(fileSystem: FileSystem, file: Path): Boolean = try {
    val start = readUpTo(fileSystem, file, PictureStart)
    val webp = start.startsWith(RiffMark) && start.startsWith(WebpMark, at = WebpMarkAt)
    webp || isIsoPicture(start) || PictureMarks.any { start.startsWith(it) }
} catch (_: IOException) {
    false
}

private fun isIsoPicture(start: ByteArray): Boolean =
    start.startsWith(IsoMark, at = IsoMarkAt) && PictureBrands.any { start.startsWith(it, at = IsoBrandAt) }

private fun ByteArray.startsWith(mark: ByteArray, at: Int = 0): Boolean =
    size >= at + mark.size && mark.indices.all { this[at + it] == mark[it] }

/** A protected PDF starts as any other: it is kept, and the page reader says what it is. */
private fun isPdf(fileSystem: FileSystem, file: Path): Boolean = try {
    readUpTo(fileSystem, file, PdfMark.size).contentEquals(PdfMark)
} catch (_: IOException) {
    false
}

private fun readUpTo(fileSystem: FileSystem, file: Path, maxBytes: Int): ByteArray =
    fileSystem.source(file).buffer().use { source ->
        val buffer = ByteArray(maxBytes)
        var offset = 0
        while (offset < maxBytes) {
            val read = source.read(buffer, offset, maxBytes - offset)
            if (read < 0) break
            offset += read
        }
        if (offset == maxBytes) buffer else buffer.copyOf(offset)
    }
