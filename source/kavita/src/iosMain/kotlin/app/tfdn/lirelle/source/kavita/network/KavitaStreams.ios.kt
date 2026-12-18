package app.tfdn.lirelle.source.kavita.network

import app.tfdn.lirelle.core.comics.PageOutputStream

internal actual fun PageOutputStream.writeBlock(bytes: ByteArray, offset: Int, length: Int) {
    sink.write(bytes, offset, length)
}

internal actual fun PageOutputStream.flushOutput() {
    sink.flush()
}
