@file:OptIn(ExperimentalForeignApi::class)

package app.tfdn.lirelle.core.comics.pdf

import app.tfdn.lirelle.core.comics.deleteQuietly
import app.tfdn.lirelle.core.comics.fetch.ImageSize
import app.tfdn.lirelle.core.comics.store.Album
import kotlin.uuid.Uuid
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import okio.FileSystem
import okio.IOException
import okio.Path
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextCreateImage
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextFillRect
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGContextScaleCTM
import platform.CoreGraphics.CGContextSetRGBFillColor
import platform.CoreGraphics.CGContextTranslateCTM
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGBitmapByteOrder32Little
import platform.Foundation.NSURL
import platform.PDFKit.PDFDocument
import platform.PDFKit.PDFPage
import platform.PDFKit.kPDFDisplayBoxMediaBox
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.posix.memcpy

private const val JpegQuality = 0.9
private const val PartSuffix = ".part"
private const val BitsPerComponent = 8uL
private const val BytesPerPixel = 4

internal actual class PdfPageImage(val cgImage: CGImageRef)

internal actual fun PdfPageImage.recycleImage() {
    CGImageRelease(cgImage)
}

internal actual fun PdfPageImage.writeJpegTo(place: Path, album: Album, fileSystem: FileSystem) {
    val parent = place.parent?.takeIf { album.makeFolder() } ?: throw IOException("The album's folder is not there")
    val part = parent / "${place.name}.${Uuid.random()}$PartSuffix"
    val data = UIImageJPEGRepresentation(UIImage.imageWithCGImage(cgImage), JpegQuality)
        ?: throw IOException("The page's picture could not be encoded")
    val length = data.length.toInt()
    val bytes = ByteArray(length)
    if (length > 0) {
        bytes.usePinned { pinned ->
            memcpy(pinned.addressOf(0), data.bytes, data.length)
        }
    }
    try {
        fileSystem.write(part) { write(bytes) }
        fileSystem.atomicMove(part, place)
    } finally {
        fileSystem.deleteQuietly(part)
    }
}

internal class ProtectedPdfException(message: String) : Exception(message)

internal actual fun isProtectedPdfError(error: Throwable): Boolean = error is ProtectedPdfException

internal actual fun openPlatformPdfDocument(file: Path): PdfDocument = PdfKitDocument(file)

/** The PDF in [file], drawn by Apple's PDFKit. */
internal class PdfKitDocument(file: Path) : PdfDocument {
    private val document: PDFDocument = openPdfKit(file)

    override val pageCount: Int get() = document.pageCount.toInt()

    override fun pageSize(index: Int): ImageSize {
        val page = requirePage(index)
        val bounds = page.boundsForBox(kPDFDisplayBoxMediaBox)
        return bounds.useContents {
            ImageSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1))
        }
    }

    override fun render(index: Int, size: ImageSize): PdfPageImage {
        val page = requirePage(index)
        val colorSpace = CGColorSpaceCreateDeviceRGB()
            ?: throw IOException("Could not allocate RGB color space")
        val bitmapInfo = CGImageAlphaInfo.kCGImageAlphaPremultipliedFirst.value or kCGBitmapByteOrder32Little
        val ctx = CGBitmapContextCreate(
            data = null,
            width = size.width.toULong(),
            height = size.height.toULong(),
            bitsPerComponent = BitsPerComponent,
            bytesPerRow = (size.width * BytesPerPixel).toULong(),
            space = colorSpace,
            bitmapInfo = bitmapInfo,
        )
        CGColorSpaceRelease(colorSpace)
        if (ctx == null) throw IOException("Could not allocate PDF bitmap context")
        return try {
            CGContextSetRGBFillColor(ctx, 1.0, 1.0, 1.0, 1.0)
            CGContextFillRect(ctx, CGRectMake(0.0, 0.0, size.width.toDouble(), size.height.toDouble()))
            val bounds = page.boundsForBox(kPDFDisplayBoxMediaBox)
            bounds.useContents {
                val scaleX = if (this.size.width > 0.0) size.width.toDouble() / this.size.width else 1.0
                val scaleY = if (this.size.height > 0.0) size.height.toDouble() / this.size.height else 1.0
                CGContextScaleCTM(ctx, scaleX, scaleY)
                CGContextTranslateCTM(ctx, -origin.x, -origin.y)
            }
            page.drawWithBox(kPDFDisplayBoxMediaBox, toContext = ctx)
            val cgImage = CGBitmapContextCreateImage(ctx)
                ?: throw IOException("Could not create CGImage from PDF context")
            PdfPageImage(cgImage)
        } finally {
            CGContextRelease(ctx)
        }
    }

    override fun close() = Unit

    private fun requirePage(index: Int): PDFPage =
        document.pageAtIndex(index.toULong()) ?: throw IOException("PDF page $index could not be opened")
}

@Suppress("TooGenericExceptionCaught")
private fun openPdfKit(file: Path): PDFDocument {
    val doc = try {
        PDFDocument(uRL = NSURL.fileURLWithPath(file.toString()))
    } catch (_: RuntimeException) {
        throw IOException("file not in PDF format or corrupted")
    }
    if (doc.isLocked) throw ProtectedPdfException("password required")
    return doc
}
