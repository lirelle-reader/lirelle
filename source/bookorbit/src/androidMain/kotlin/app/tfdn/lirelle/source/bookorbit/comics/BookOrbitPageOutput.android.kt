package app.tfdn.lirelle.source.bookorbit.comics

import app.tfdn.lirelle.core.comics.PageOutputStream

internal actual fun PageOutputStream.writeBytes(bytes: ByteArray, offset: Int, length: Int) {
    write(bytes, offset, length)
}

internal actual fun PageOutputStream.flushBytes() {
    flush()
}
