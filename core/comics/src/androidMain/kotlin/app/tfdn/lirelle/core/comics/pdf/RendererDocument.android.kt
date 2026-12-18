package app.tfdn.lirelle.core.comics.pdf

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import app.tfdn.lirelle.core.comics.deleteQuietly
import app.tfdn.lirelle.core.comics.fetch.ImageSize
import app.tfdn.lirelle.core.comics.store.Album
import kotlin.uuid.Uuid
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.buffer

private const val JpegQuality = 90
private const val PartSuffix = ".part"

internal actual typealias PdfPageImage = Bitmap

internal actual fun PdfPageImage.recycleImage() {
    recycle()
}

/**
 * Written beside its [place] under a name of its own and moved there in one step, so that a file in place is
 * always a whole picture. A JPEG: the page is opaque, and no other format the system writes is as quick to
 * make and to read by regions. Nothing is written once the [album]'s profile closed.
 */
internal actual fun PdfPageImage.writeJpegTo(place: Path, album: Album, fileSystem: FileSystem) {
    val parent = place.parent?.takeIf { album.makeFolder() } ?: throw IOException("The album's folder is not there")
    val part = parent / "${place.name}.${Uuid.random()}$PartSuffix"
    try {
        val written = fileSystem.sink(part).buffer().outputStream().use {
            compress(Bitmap.CompressFormat.JPEG, JpegQuality, it)
        }
        if (!written) throw IOException("The page's picture could not be written")
        fileSystem.atomicMove(part, place)
    } finally {
        fileSystem.deleteQuietly(part)
    }
}

internal actual fun isProtectedPdfError(error: Throwable): Boolean = error is SecurityException

internal actual fun openPlatformPdfDocument(file: Path): PdfDocument = RendererDocument(file)

/**
 * The PDF in [file], drawn by the system's renderer. Opening it fails as [PdfDocuments.open] says: the
 * renderer throws a [SecurityException] for a protected document and an [okio.IOException] for a file it
 * cannot read.
 */
internal class RendererDocument(file: Path) : PdfDocument {
    private val renderer: PdfRenderer = open(file)

    override val pageCount: Int get() = renderer.pageCount

    override fun pageSize(index: Int): ImageSize = renderer.openPage(index).use { ImageSize(it.width, it.height) }

    /** On white: a PDF's page has no background of its own, and the renderer leaves untouched what it does not draw. */
    override fun render(index: Int, size: ImageSize): Bitmap {
        val bitmap = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
        var drawn = false
        try {
            bitmap.eraseColor(Color.WHITE)
            // Without a clip nor a transform the page is fitted to the whole picture.
            renderer.openPage(index).use { it.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
            drawn = true
            return bitmap
        } finally {
            if (!drawn) bitmap.recycle()
        }
    }

    /** The renderer closes the file with itself. */
    override fun close() = renderer.close()
}

/** A renderer that could not be made leaves no file open. */
private fun open(file: Path): PdfRenderer {
    val descriptor = ParcelFileDescriptor.open(file.toFile(), ParcelFileDescriptor.MODE_READ_ONLY)
    var opened = false
    try {
        return PdfRenderer(descriptor).also { opened = true }
    } finally {
        if (!opened) descriptor.close()
    }
}
