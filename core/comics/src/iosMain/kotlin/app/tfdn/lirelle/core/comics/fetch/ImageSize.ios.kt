@file:OptIn(ExperimentalForeignApi::class)

package app.tfdn.lirelle.core.comics.fetch

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.value
import okio.Path
import platform.CoreFoundation.CFDictionaryGetValue
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFNumberGetValue
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.kCFNumberIntType
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSURL
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCreateWithURL
import platform.ImageIO.kCGImagePropertyOrientation
import platform.ImageIO.kCGImagePropertyPixelHeight
import platform.ImageIO.kCGImagePropertyPixelWidth

private const val ExifRotatedMin = 5
private const val ExifRotatedMax = 8

internal actual fun imageSize(file: Path): ImageSize? {
    val nsUrl = NSURL.fileURLWithPath(file.toString())
    val cfUrl = CFBridgingRetain(nsUrl) ?: return null
    val source = try {
        CGImageSourceCreateWithURL(cfUrl.reinterpret(), null)
    } finally {
        CFRelease(cfUrl)
    } ?: return null
    val props = try {
        CGImageSourceCopyPropertiesAtIndex(source, 0u, null)
    } finally {
        CFRelease(source)
    } ?: return null
    return try {
        val rawWidth = cfDictInt(props, kCGImagePropertyPixelWidth)
        val rawHeight = cfDictInt(props, kCGImagePropertyPixelHeight)
        val orientation = cfDictInt(props, kCGImagePropertyOrientation)
        val size = if (orientation in ExifRotatedMin..ExifRotatedMax) {
            ImageSize(rawHeight, rawWidth)
        } else {
            ImageSize(rawWidth, rawHeight)
        }
        size.takeIf { it.width > 0 && it.height > 0 }
    } finally {
        CFRelease(props)
    }
}

private fun cfDictInt(dict: CFDictionaryRef, key: CFStringRef?): Int {
    val raw = CFDictionaryGetValue(dict, key) ?: return 0
    return memScoped {
        val out = alloc<IntVar>()
        if (CFNumberGetValue(raw.reinterpret(), kCFNumberIntType, out.ptr)) out.value else 0
    }
}
