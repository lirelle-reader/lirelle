package app.tfdn.lirelle.feature.comics.strip

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.IOException
import okio.Path

/** How many pictures are kept open at once: the pages on screen and their neighbours. */
private const val OpenAtOnce = 4

/**
 * Android implementation of [SliceDecoders] backed by [BitmapRegionDecoder].
 */
internal actual class SliceDecoders actual constructor(
    private val dispatcher: CoroutineDispatcher,
    private val fileSystem: FileSystem,
) {
    private data class Key(val path: String, val written: Long)

    private val open = LinkedHashMap<Key, BitmapRegionDecoder>(OpenAtOnce, 1f, true)

    /** Whether the strip is gone. Written without a lock, which [close] never waits for. */
    @Volatile
    private var closed = false

    actual val openCount: Int get() = synchronized(open) { open.size }

    actual suspend fun decodeSlice(file: Path, slice: StripSlice, sample: Int): ImageBitmap? =
        decode(file, slice, sample)?.asImageBitmap()

    /**
     * The rows [slice] of the picture in [file], one pixel in [sample] kept each way; null when the picture cannot
     * be read in parts (a format the device does not cut, a file that is gone or is no picture, rows the device
     * has no memory for) or has no such rows, and once the decoders are [close]d.
     */
    suspend fun decode(file: Path, slice: StripSlice, sample: Int): Bitmap? = withContext(dispatcher) {
        ensureActive()
        val options = BitmapFactory.Options().apply { inSampleSize = sample.coerceAtLeast(1) }
        // A slice nobody waits for any more is not kept until the memory is collected.
        region(file, slice, options).also { if (!isActive) it?.recycle() }
    }

    private fun region(file: Path, slice: StripSlice, options: BitmapFactory.Options): Bitmap? {
        while (true) {
            val decoder = decoder(file) ?: return null
            // One region at a time for a picture: its decoder is not made for more.
            synchronized(decoder) {
                // Closed since it was found, for another picture to open: it is opened again. With the strip: it
                // is not, and the slice is given up.
                if (!decoder.isRecycled) return decoder.region(slice, options)
            }
        }
    }

    actual fun close() {
        closed = true
        CoroutineScope(dispatcher).launch {
            // A picture opened while this was called is in the map by now: none is opened after.
            val left = synchronized(open) { open.values.toList().also { open.clear() } }
            left.forEach { it.close() }
        }
    }

    private fun decoder(file: Path): BitmapRegionDecoder? {
        val written = fileSystem.metadataOrNull(file)?.lastModifiedAtMillis ?: 0L
        val key = Key(file.toString(), written)
        val replaced = mutableListOf<BitmapRegionDecoder>()
        val found = synchronized(open) {
            if (closed) return null
            open[key] ?: open(file)?.also { opened ->
                // The picture the file held before it was written again will not be asked for.
                replaced += open.keys.filter { it.path == key.path }.mapNotNull(open::remove)
                open[key] = opened
                while (open.size > OpenAtOnce) replaced += checkNotNull(open.remove(open.keys.first()))
            }
        }
        // Outside the lock of the pictures open: a region being decoded from one ends first, and may be long.
        replaced.forEach { it.close() }
        return found
    }
}

private fun open(file: Path): BitmapRegionDecoder? = try {
    BitmapRegionDecoder.newInstance(file.toString())
} catch (_: IOException) {
    null
}

/** Closes the picture once the region being decoded from it, if any, is. */
private fun BitmapRegionDecoder.close() = synchronized(this) { recycle() }

/** The rows [slice] of the picture, cut at its end; null when it has none of them or they cannot be decoded. */
private fun BitmapRegionDecoder.region(slice: StripSlice, options: BitmapFactory.Options): Bitmap? {
    val rows = Rect(0, slice.top.coerceAtLeast(0), width, slice.bottom.coerceAtMost(height))
    if (rows.isEmpty) return null
    return try {
        decodeRegion(rows, options)
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: OutOfMemoryError) {
        // Too large for what memory is left: the page is drawn whole, smaller, instead of ending the reader.
        null
    }
}
