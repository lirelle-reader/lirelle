@file:OptIn(ExperimentalForeignApi::class)

package app.tfdn.lirelle.feature.comics.strip

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import app.tfdn.lirelle.core.ids.platform.PlatformLock
import app.tfdn.lirelle.core.ids.platform.withLock
import kotlin.concurrent.Volatile
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import platform.CoreFoundation.CFRelease
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageCreateWithImageInRect
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGBitmapByteOrder32Big
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSURL
import platform.ImageIO.CGImageSourceCreateImageAtIndex
import platform.ImageIO.CGImageSourceCreateWithURL

/** How many pictures are kept open at once: the pages on screen and their neighbours. */
private const val OpenAtOnce = 4
private const val BitsPerComponent = 8uL
private const val BytesPerPixel = 4

/**
 * iOS implementation of [SliceDecoders] backed by CoreGraphics (`CGImageSource` + `CGImageCreateWithImageInRect`)
 * and Skia raster conversion to Compose [ImageBitmap].
 */
internal actual class SliceDecoders actual constructor(
    private val dispatcher: CoroutineDispatcher,
    private val fileSystem: FileSystem,
) {
    private data class Key(val path: String, val written: Long)

    private class OpenImage(val image: CGImageRef) {
        val lock = PlatformLock()
        var released = false

        fun release() = lock.withLock {
            if (!released) {
                released = true
                CGImageRelease(image)
            }
        }
    }

    private val openLock = PlatformLock()
    private val open = LinkedHashMap<Key, OpenImage>()

    @Volatile
    private var closed = false

    actual val openCount: Int get() = openLock.withLock { open.size }

    actual suspend fun decodeSlice(file: Path, slice: StripSlice, sample: Int): ImageBitmap? =
        withContext(dispatcher) {
            ensureActive()
            val step = sample.coerceAtLeast(1)
            val bitmap = region(file, slice, step)
            if (isActive) bitmap else null
        }

    private fun region(file: Path, slice: StripSlice, sample: Int): ImageBitmap? {
        while (true) {
            val entry = openImage(file) ?: return null
            val result = entry.lock.withLock {
                if (entry.released) null else decodeRegion(entry.image, slice, sample)
            }
            if (result != null || !entry.lock.withLock { entry.released }) return result
        }
    }

    actual fun close() {
        closed = true
        CoroutineScope(dispatcher).launch {
            val left = openLock.withLock { open.values.toList().also { open.clear() } }
            left.forEach { it.release() }
        }
    }

    private fun openImage(file: Path): OpenImage? {
        val written = fileSystem.metadataOrNull(file)?.lastModifiedAtMillis ?: 0L
        val key = Key(file.toString(), written)
        val replaced = mutableListOf<OpenImage>()
        val found = openLock.withLock {
            if (closed) return null
            val existing = open.remove(key)
            if (existing != null) {
                open[key] = existing
                existing
            } else {
                openCgImage(file)?.let { cgImage ->
                    val opened = OpenImage(cgImage)
                    replaced += open.keys.filter { it.path == key.path }.mapNotNull(open::remove)
                    open[key] = opened
                    while (open.size > OpenAtOnce) {
                        replaced += checkNotNull(open.remove(open.keys.first()))
                    }
                    opened
                }
            }
        }
        replaced.forEach { it.release() }
        return found
    }
}

private fun openCgImage(file: Path): CGImageRef? {
    val nsUrl = NSURL.fileURLWithPath(file.toString())
    val cfUrl = CFBridgingRetain(nsUrl) ?: return null
    val source = try {
        CGImageSourceCreateWithURL(cfUrl.reinterpret(), null)
    } finally {
        CFRelease(cfUrl)
    } ?: return null
    return try {
        CGImageSourceCreateImageAtIndex(source, 0u, null)
    } finally {
        CFRelease(source)
    }
}

private fun decodeRegion(image: CGImageRef, slice: StripSlice, sample: Int): ImageBitmap? {
    val width = CGImageGetWidth(image).toInt()
    val height = CGImageGetHeight(image).toInt()
    val top = slice.top.coerceAtLeast(0)
    val bottom = slice.bottom.coerceAtMost(height)
    val cropHeight = bottom - top
    if (width <= 0 || cropHeight <= 0) return null

    val cropRect = CGRectMake(0.0, top.toDouble(), width.toDouble(), cropHeight.toDouble())
    val cropped = CGImageCreateWithImageInRect(image, cropRect) ?: return null
    return try {
        renderToComposeBitmap(cropped, width, cropHeight, sample)
    } finally {
        CGImageRelease(cropped)
    }
}

private fun renderToComposeBitmap(cropped: CGImageRef, width: Int, height: Int, sample: Int): ImageBitmap? {
    val outWidth = (width / sample).coerceAtLeast(1)
    val outHeight = (height / sample).coerceAtLeast(1)
    val rowBytes = outWidth * BytesPerPixel
    val pixels = ByteArray(rowBytes * outHeight)
    val colorSpace = CGColorSpaceCreateDeviceRGB() ?: return null
    val drawn = try {
        val bitmapInfo = CGImageAlphaInfo.kCGImageAlphaPremultipliedLast.value or kCGBitmapByteOrder32Big
        pixels.usePinned { pinned ->
            val ctx = CGBitmapContextCreate(
                data = pinned.addressOf(0),
                width = outWidth.toULong(),
                height = outHeight.toULong(),
                bitsPerComponent = BitsPerComponent,
                bytesPerRow = rowBytes.toULong(),
                space = colorSpace,
                bitmapInfo = bitmapInfo,
            ) ?: return@usePinned false
            try {
                CGContextDrawImage(ctx, CGRectMake(0.0, 0.0, outWidth.toDouble(), outHeight.toDouble()), cropped)
                true
            } finally {
                CGContextRelease(ctx)
            }
        }
    } finally {
        CGColorSpaceRelease(colorSpace)
    }
    if (!drawn) return null
    val info = ImageInfo(
        width = outWidth,
        height = outHeight,
        colorType = ColorType.RGBA_8888,
        alphaType = ColorAlphaType.PREMUL,
    )
    return Image.makeRaster(info, pixels, rowBytes).toComposeImageBitmap()
}
