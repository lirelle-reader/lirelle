package app.tfdn.lirelle.core.ui

import androidx.compose.runtime.staticCompositionLocalOf
import coil3.ImageLoader

/** Disk space for covers. Least recently used images go first when it is full. */
const val CoverDiskCacheBytes: Long = 250L * 1024 * 1024

/** The loader to use for covers. Null (tests, previews) falls back to Coil's default. */
val LocalLirelleImageLoader = staticCompositionLocalOf<ImageLoader?> { null }
