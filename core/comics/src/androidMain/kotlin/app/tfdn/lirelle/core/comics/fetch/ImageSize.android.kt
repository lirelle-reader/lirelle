package app.tfdn.lirelle.core.comics.fetch

import android.graphics.BitmapFactory
import okio.Path

internal actual fun imageSize(file: Path): ImageSize? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.toString(), options)
    return ImageSize(options.outWidth, options.outHeight).takeIf { it.width > 0 && it.height > 0 }
}
