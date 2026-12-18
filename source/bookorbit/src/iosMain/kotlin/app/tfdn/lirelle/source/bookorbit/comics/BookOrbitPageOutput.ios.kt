package app.tfdn.lirelle.source.bookorbit.comics

import app.tfdn.lirelle.core.comics.PageOutputStream
import okio.IOException

@Throws(IOException::class)
internal actual fun PageOutputStream.writeBytes(bytes: ByteArray, offset: Int, length: Int) {
    sink.write(bytes, offset, length)
}

@Throws(IOException::class)
internal actual fun PageOutputStream.flushBytes() {
    sink.flush()
}
