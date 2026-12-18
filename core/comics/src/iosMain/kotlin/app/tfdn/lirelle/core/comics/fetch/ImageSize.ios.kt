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
import platform.ImageIO.kCGImagePropertyPixelHeight
import platform.ImageIO.kCGImagePropertyPixelWidth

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
        val width = cfDictInt(props, kCGImagePropertyPixelWidth)
        val height = cfDictInt(props, kCGImagePropertyPixelHeight)
        ImageSize(width, height).takeIf { it.width > 0 && it.height > 0 }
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
