@file:OptIn(ExperimentalForeignApi::class)

package app.tfdn.lirelle.core.comics.panels

import app.tfdn.lirelle.core.comics.isRegularFile
import kotlin.math.round
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import okio.FileSystem
import okio.Path
import platform.CoreFoundation.CFDictionaryGetValue
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFNumberGetValue
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.kCFNumberIntType
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextFillRect
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGContextSetRGBFillColor
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGBitmapByteOrder32Little
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSURL
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCreateImageAtIndex
import platform.ImageIO.CGImageSourceCreateWithURL
import platform.ImageIO.CGImageSourceRef
import platform.ImageIO.kCGImagePropertyOrientation
import platform.ImageIO.kCGImagePropertyPixelHeight
import platform.ImageIO.kCGImagePropertyPixelWidth

private const val ExifOrientationNormal = 1
private const val BitsPerComponent = 8uL
private const val BytesPerPixel = 4

internal actual fun decodeForCut(file: Path, fileSystem: FileSystem): PageDecoding {
    if (!fileSystem.isRegularFile(file)) return PageDecoding.NotNow
    val source = openImageSource(file) ?: return unreadable(file, fileSystem)
    return try {
        decodeFromSource(source, file, fileSystem)
    } finally {
        CFRelease(source)
    }
}

private fun decodeFromSource(source: CGImageSourceRef, file: Path, fileSystem: FileSystem): PageDecoding {
    val props = CGImageSourceCopyPropertiesAtIndex(source, 0u, null) ?: return unreadable(file, fileSystem)
    val origWidth: Int
    val origHeight: Int
    val orientation: Int
    try {
        origWidth = cfDictInt(props, kCGImagePropertyPixelWidth)
        origHeight = cfDictInt(props, kCGImagePropertyPixelHeight)
        orientation = cfDictInt(props, kCGImagePropertyOrientation)
    } finally {
        CFRelease(props)
    }
    return when {
        origWidth <= 0 || origHeight <= 0 -> unreadable(file, fileSystem)
        orientation != 0 && orientation != ExifOrientationNormal -> PageDecoding.NoPicture
        else -> decodeCgImage(source, origWidth, origHeight)
    }
}

private fun decodeCgImage(source: CGImageSourceRef, origWidth: Int, origHeight: Int): PageDecoding {
    val cgImage = CGImageSourceCreateImageAtIndex(source, 0u, null) ?: return PageDecoding.NotNow
    return try {
        val pixels = renderPixels(cgImage, origWidth, origHeight)
        if (pixels == null) PageDecoding.NotNow else PageDecoding.Picture(pixels)
    } finally {
        CGImageRelease(cgImage)
    }
}

private fun openImageSource(file: Path): CGImageSourceRef? {
    val nsUrl = NSURL.fileURLWithPath(file.toString())
    val cfUrl = CFBridgingRetain(nsUrl) ?: return null
    return try {
        CGImageSourceCreateWithURL(cfUrl.reinterpret(), null)
    } finally {
        CFRelease(cfUrl)
    }
}

private fun renderPixels(image: CGImageRef, origWidth: Int, origHeight: Int): PagePixels? {
    val longSide = maxOf(origWidth, origHeight)
    val width = if (longSide <= WorkingSide) {
        origWidth
    } else {
        round(origWidth.toDouble() * WorkingSide / longSide).toInt().coerceAtLeast(1)
    }
    val height = if (longSide <= WorkingSide) {
        origHeight
    } else {
        round(origHeight.toDouble() * WorkingSide / longSide).toInt().coerceAtLeast(1)
    }
    val argb = IntArray(width * height)
    val colorSpace = CGColorSpaceCreateDeviceRGB() ?: return null
    return try {
        val bitmapInfo = CGImageAlphaInfo.kCGImageAlphaPremultipliedFirst.value or kCGBitmapByteOrder32Little
        val drawn = argb.usePinned { pinned ->
            val ctx = CGBitmapContextCreate(
                data = pinned.addressOf(0),
                width = width.toULong(),
                height = height.toULong(),
                bitsPerComponent = BitsPerComponent,
                bytesPerRow = (width * BytesPerPixel).toULong(),
                space = colorSpace,
                bitmapInfo = bitmapInfo,
            ) ?: return@usePinned false
            try {
                val rect = CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble())
                CGContextSetRGBFillColor(ctx, 1.0, 1.0, 1.0, 1.0)
                CGContextFillRect(ctx, rect)
                CGContextDrawImage(ctx, rect, image)
                true
            } finally {
                CGContextRelease(ctx)
            }
        }
        if (drawn) PagePixels(width, height, argb) else null
    } finally {
        CGColorSpaceRelease(colorSpace)
    }
}

private fun unreadable(file: Path, fileSystem: FileSystem): PageDecoding =
    if (fileSystem.isRegularFile(file)) PageDecoding.NoPicture else PageDecoding.NotNow

private fun cfDictInt(dict: CFDictionaryRef, key: CFStringRef?): Int {
    val raw = CFDictionaryGetValue(dict, key) ?: return 0
    return memScoped {
        val out = alloc<IntVar>()
        if (CFNumberGetValue(raw.reinterpret(), kCFNumberIntType, out.ptr)) out.value else 0
    }
}
