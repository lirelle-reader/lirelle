package app.tfdn.lirelle.source.komga.comics

import app.tfdn.lirelle.core.comics.PageOutputStream
import okio.IOException

@Throws(IOException::class)
internal expect fun PageOutputStream.writeBytes(bytes: ByteArray, offset: Int, length: Int)

@Throws(IOException::class)
internal expect fun PageOutputStream.flushBytes()
