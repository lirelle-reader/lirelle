package app.tfdn.lirelle.core.comics.pdf

import app.tfdn.lirelle.core.comics.fetch.ImageSize
import app.tfdn.lirelle.core.comics.store.Album
import okio.Closeable
import okio.FileSystem
import okio.IOException
import okio.Path

/** Platform image produced by [PdfDocument.render] (`Bitmap` on Android, `CGImageRef` wrapper on iOS). */
internal expect class PdfPageImage

/** Releases native memory held by this rendered page image. */
internal expect fun PdfPageImage.recycleImage()

/** Writes this rendered page image as a JPEG atomically into [place] inside [album]. */
internal expect fun PdfPageImage.writeJpegTo(place: Path, album: Album, fileSystem: FileSystem)

/** Whether [error] indicates a password-protected PDF on the current platform. */
internal expect fun isProtectedPdfError(error: Throwable): Boolean

/** Opens [file] with the platform's PDF renderer. */
internal expect fun openPlatformPdfDocument(file: Path): PdfDocument

/**
 * A PDF open on the device, as the pages need it. It is asked one thing at a time, by whoever draws: the
 * system's renderer serves one thread and has one page open at a time.
 */
internal interface PdfDocument : Closeable {
    val pageCount: Int

    /** The size of the page [index] in points, a point being 1/72 inch. */
    fun pageSize(index: Int): ImageSize

    /**
     * The page [index] drawn whole on a white picture of [size] pixels, which is the caller's to recycle.
     *
     * @throws IOException when the page cannot be read.
     * @throws IllegalStateException when the renderer refuses the page.
     */
    fun render(index: Int, size: ImageSize): PdfPageImage
}

/** Opens the PDF documents. */
internal fun interface PdfDocuments {
    /**
     * @throws Exception when the document asks for a password (matched by [isProtectedPdfError]) or is unreadable.
     * @throws IOException when the file is not a PDF, or not a whole one.
     */
    fun open(file: Path): PdfDocument
}
