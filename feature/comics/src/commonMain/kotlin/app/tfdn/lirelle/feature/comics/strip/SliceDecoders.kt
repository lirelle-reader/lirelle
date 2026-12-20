package app.tfdn.lirelle.feature.comics.strip

import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import okio.FileSystem
import okio.Path

/**
 * Decodes slices of the pictures of pages too tall to be decoded whole. A picture stays open while its slices
 * are asked for, a few at once, the one asked longest ago closed first.
 *
 * Once [close]d it decodes nothing more: a slice still on its way then gives null and opens no picture, so that
 * none is left open behind the strip.
 */
internal expect class SliceDecoders(
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    fileSystem: FileSystem = FileSystem.SYSTEM,
) {
    /** How many pictures are open. */
    val openCount: Int

    /**
     * The rows [slice] of the picture in [file], one pixel in [sample] kept each way; null when the picture cannot
     * be read in parts or has no such rows, and once the decoders are [close]d.
     */
    suspend fun decodeSlice(file: Path, slice: StripSlice, sample: Int): ImageBitmap?

    /** Closes every picture, for good: the strip is gone. */
    fun close()
}
