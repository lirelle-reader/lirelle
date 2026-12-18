package app.tfdn.lirelle.core.comics.fetch

import okio.Path

internal data class ImageSize(val width: Int, val height: Int)

/** The size of the picture in [file], read from its header: the picture is not decoded. Null when it is none. */
internal expect fun imageSize(file: Path): ImageSize?
