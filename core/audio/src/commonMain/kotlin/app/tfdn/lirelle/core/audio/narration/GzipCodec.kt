package app.tfdn.lirelle.core.audio.narration

/** Compresses [data] into standard RFC 1952 gzip bytes. */
internal expect fun gzipCompress(data: ByteArray): ByteArray

/** Decompresses standard RFC 1952 gzip [data], throwing [okio.IOException] on corrupt or truncated input. */
internal expect fun gzipDecompress(data: ByteArray): ByteArray
