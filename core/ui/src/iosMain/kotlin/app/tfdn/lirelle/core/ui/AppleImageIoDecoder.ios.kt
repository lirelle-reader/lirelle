@file:OptIn(ExperimentalForeignApi::class)

package app.tfdn.lirelle.core.ui

import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.DecodeUtils
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import coil3.request.maxBitmapSize
import coil3.size.Dimension
import coil3.size.Precision
import coil3.size.Scale
import coil3.size.isOriginal
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryGetValue
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFNumberCreate
import platform.CoreFoundation.CFNumberGetValue
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.kCFBooleanFalse
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFNumberIntType
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGColorSpaceCreateWithName
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGBitmapByteOrder32Big
import platform.CoreGraphics.kCGColorSpaceSRGB
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSURL
import platform.Foundation.create
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCreateImageAtIndex
import platform.ImageIO.CGImageSourceCreateThumbnailAtIndex
import platform.ImageIO.CGImageSourceCreateWithData
import platform.ImageIO.CGImageSourceCreateWithURL
import platform.ImageIO.CGImageSourceRef
import platform.ImageIO.kCGImagePropertyOrientation
import platform.ImageIO.kCGImagePropertyPixelHeight
import platform.ImageIO.kCGImagePropertyPixelWidth
import platform.ImageIO.kCGImageSourceCreateThumbnailFromImageAlways
import platform.ImageIO.kCGImageSourceCreateThumbnailWithTransform
import platform.ImageIO.kCGImageSourceShouldCache
import platform.ImageIO.kCGImageSourceShouldCacheImmediately
import platform.ImageIO.kCGImageSourceThumbnailMaxPixelSize

private const val BitsPerComponent = 8uL
private const val BytesPerPixel = 4
private const val ExifRotatedMin = 5
private const val ExifRotatedMax = 8
private const val ThumbnailOptionsCapacity = 5L

private data class ImageDimensions(val width: Int, val height: Int)

/**
 * Coil 3 [Decoder] backed by Apple ImageIO (`CGImageSource`) on iOS.
 *
 * Supports native OS codecs missing from Skiko/Skia on iOS (such as AVIF and HEIC/HEIF), respects
 * EXIF orientation, and downsamples directly during decode via `CGImageSourceCreateThumbnailAtIndex`.
 * Returns `null` without consuming [source] when ImageIO cannot decode the input, allowing fallback
 * to subsequent decoders such as `SkiaImageDecoder`.
 */
internal class AppleImageIoDecoder(
    private val source: ImageSource,
    private val options: Options,
) : Decoder {

    override suspend fun decode(): DecodeResult? {
        currentCoroutineContext().ensureActive()
        val imageSource = openImageSource(source) ?: return null
        return try {
            decodeSource(imageSource)
        } finally {
            CFRelease(imageSource)
        }
    }

    private suspend fun decodeSource(imageSource: CGImageSourceRef): DecodeResult? {
        val src = readSourceDimensions(imageSource) ?: return null
        val target = computeOutputSize(src.width, src.height, options)
        currentCoroutineContext().ensureActive()
        val cgImage = createCgImage(imageSource, maxOf(target.width, target.height)) ?: return null
        val bitmap = try {
            currentCoroutineContext().ensureActive()
            renderToSkiaBitmap(cgImage, target.width, target.height)
        } finally {
            CGImageRelease(cgImage)
        } ?: return null
        val isSampled = target.width < src.width || target.height < src.height
        return DecodeResult(image = bitmap.asImage(), isSampled = isSampled)
    }

    class Factory : Decoder.Factory {
        override fun create(
            result: SourceFetchResult,
            options: Options,
            imageLoader: ImageLoader,
        ): Decoder = AppleImageIoDecoder(result.source, options)
    }
}

private fun openImageSource(source: ImageSource): CGImageSourceRef? {
    val file = source.fileOrNull()
    return if (file != null) {
        openImageSourceFromFile(file.toString())
    } else {
        openImageSourceFromBytes(source.source().peek().readByteArray())
    }
}

private fun openImageSourceFromFile(path: String): CGImageSourceRef? {
    val cfUrl = CFBridgingRetain(NSURL.fileURLWithPath(path)) ?: return null
    return try {
        CGImageSourceCreateWithURL(cfUrl.reinterpret(), null)
    } finally {
        CFRelease(cfUrl)
    }
}

private fun openImageSourceFromBytes(bytes: ByteArray): CGImageSourceRef? {
    if (bytes.isEmpty()) return null
    val data = bytes.usePinned { pinned ->
        NSData.create(bytes = pinned.addressOf(0), length = bytes.size.toULong())
    }
    val cfData = CFBridgingRetain(data) ?: return null
    return try {
        CGImageSourceCreateWithData(cfData.reinterpret(), null)
    } finally {
        CFRelease(cfData)
    }
}

private fun readSourceDimensions(imageSource: CGImageSourceRef): ImageDimensions? {
    val props = CGImageSourceCopyPropertiesAtIndex(imageSource, 0u, null) ?: return null
    return try {
        val rawWidth = cfDictInt(props, kCGImagePropertyPixelWidth)
        val rawHeight = cfDictInt(props, kCGImagePropertyPixelHeight)
        if (rawWidth <= 0 || rawHeight <= 0) {
            null
        } else {
            val orientation = cfDictInt(props, kCGImagePropertyOrientation)
            if (orientation in ExifRotatedMin..ExifRotatedMax) {
                ImageDimensions(rawHeight, rawWidth)
            } else {
                ImageDimensions(rawWidth, rawHeight)
            }
        }
    } finally {
        CFRelease(props)
    }
}

private fun computeOutputSize(srcWidth: Int, srcHeight: Int, options: Options): ImageDimensions {
    val rawDstWidth = if (options.size.isOriginal) srcWidth else options.size.width.toPx(options.scale)
    val rawDstHeight = if (options.size.isOriginal) srcHeight else options.size.height.toPx(options.scale)
    val dstWidth = clampToMax(rawDstWidth, options.maxBitmapSize.width)
    val dstHeight = clampToMax(rawDstHeight, options.maxBitmapSize.height)
    val rawMultiplier = DecodeUtils.computeSizeMultiplier(
        srcWidth = srcWidth,
        srcHeight = srcHeight,
        dstWidth = dstWidth,
        dstHeight = dstHeight,
        scale = options.scale,
        maxSize = options.maxBitmapSize,
    )
    val multiplier = if (options.precision == Precision.INEXACT) {
        rawMultiplier.coerceAtMost(1.0)
    } else {
        rawMultiplier
    }
    val outWidth = (multiplier * srcWidth).toInt().coerceAtLeast(1)
    val outHeight = (multiplier * srcHeight).toInt().coerceAtLeast(1)
    return ImageDimensions(outWidth, outHeight)
}

private fun Dimension.toPx(scale: Scale): Int = when (this) {
    is Dimension.Pixels -> px
    Dimension.Undefined -> if (scale == Scale.FILL) Int.MIN_VALUE else Int.MAX_VALUE
}

private fun clampToMax(value: Int, max: Dimension): Int {
    val isSentinel = value == Int.MIN_VALUE || value == Int.MAX_VALUE
    return if (max is Dimension.Pixels && !isSentinel) value.coerceAtMost(max.px) else value
}

private fun createCgImage(imageSource: CGImageSourceRef, maxPixelSize: Int): CGImageRef? {
    val options = CFDictionaryCreateMutable(null, ThumbnailOptionsCapacity, null, null)
        ?: return CGImageSourceCreateImageAtIndex(imageSource, 0u, null)
    val maxPixelNum = memScoped {
        val value = alloc<IntVar>()
        value.value = maxPixelSize.coerceAtLeast(1)
        CFNumberCreate(null, kCFNumberIntType, value.ptr)
    }
    val thumbnail = try {
        CFDictionarySetValue(options, kCGImageSourceCreateThumbnailFromImageAlways, kCFBooleanTrue)
        CFDictionarySetValue(options, kCGImageSourceCreateThumbnailWithTransform, kCFBooleanTrue)
        if (maxPixelNum != null) {
            CFDictionarySetValue(options, kCGImageSourceThumbnailMaxPixelSize, maxPixelNum)
        }
        CFDictionarySetValue(options, kCGImageSourceShouldCache, kCFBooleanFalse)
        CFDictionarySetValue(options, kCGImageSourceShouldCacheImmediately, kCFBooleanTrue)
        CGImageSourceCreateThumbnailAtIndex(imageSource, 0u, options)
    } finally {
        if (maxPixelNum != null) CFRelease(maxPixelNum)
        CFRelease(options)
    }
    return thumbnail ?: CGImageSourceCreateImageAtIndex(imageSource, 0u, null)
}

private fun renderToSkiaBitmap(cgImage: CGImageRef, outWidth: Int, outHeight: Int): Bitmap? {
    val rowBytes = outWidth * BytesPerPixel
    val pixels = ByteArray(rowBytes * outHeight)
    val colorSpace = CGColorSpaceCreateWithName(kCGColorSpaceSRGB) ?: CGColorSpaceCreateDeviceRGB() ?: return null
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
                CGContextDrawImage(ctx, CGRectMake(0.0, 0.0, outWidth.toDouble(), outHeight.toDouble()), cgImage)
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
    val bitmap = Bitmap()
    if (!bitmap.installPixels(info, pixels, rowBytes)) {
        bitmap.close()
        return null
    }
    bitmap.setImmutable()
    return bitmap
}

private fun cfDictInt(dict: CFDictionaryRef, key: CFStringRef?): Int {
    val raw = CFDictionaryGetValue(dict, key) ?: return 0
    return memScoped {
        val out = alloc<IntVar>()
        if (CFNumberGetValue(raw.reinterpret(), kCFNumberIntType, out.ptr)) out.value else 0
    }
}
