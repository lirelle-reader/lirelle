package app.tfdn.lirelle.source.komga.comics

import app.tfdn.lirelle.core.comics.PageOutputStream

internal actual fun PageOutputStream.writeBytes(bytes: ByteArray, offset: Int, length: Int) {
    sink.write(bytes, offset, length)
}

internal actual fun PageOutputStream.flushBytes() {
    sink.flush()
}
