@file:OptIn(ExperimentalForeignApi::class)

package app.tfdn.lirelle.core.audio.narration

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import okio.Buffer
import okio.IOException
import platform.zlib.MAX_WBITS
import platform.zlib.ZLIB_VERSION
import platform.zlib.Z_BUF_ERROR
import platform.zlib.Z_DEFAULT_COMPRESSION
import platform.zlib.Z_DEFAULT_STRATEGY
import platform.zlib.Z_DEFLATED
import platform.zlib.Z_FINISH
import platform.zlib.Z_NO_FLUSH
import platform.zlib.Z_OK
import platform.zlib.Z_STREAM_END
import platform.zlib.deflate
import platform.zlib.deflateEnd
import platform.zlib.deflateInit2_
import platform.zlib.inflate
import platform.zlib.inflateEnd
import platform.zlib.inflateInit2_
import platform.zlib.z_stream

private const val GzipWindowBits = MAX_WBITS + 16
private const val DefaultMemLevel = 8
private const val ChunkSize = 8192

internal actual fun gzipCompress(data: ByteArray): ByteArray = memScoped {
    val stream = alloc<z_stream>()
    val initStatus = deflateInit2_(
        stream.ptr,
        Z_DEFAULT_COMPRESSION,
        Z_DEFLATED,
        GzipWindowBits,
        DefaultMemLevel,
        Z_DEFAULT_STRATEGY,
        ZLIB_VERSION,
        sizeOf<z_stream>().toInt(),
    )
    if (initStatus != Z_OK) throw IOException("gzip deflateInit2 failed: $initStatus")

    val output = Buffer()
    val chunk = ByteArray(ChunkSize)
    try {
        data.usePinned { inputPinned ->
            if (data.isNotEmpty()) {
                stream.next_in = inputPinned.addressOf(0).reinterpret()
                stream.avail_in = data.size.toUInt()
            }
            chunk.usePinned { outputPinned ->
                while (true) {
                    stream.next_out = outputPinned.addressOf(0).reinterpret()
                    stream.avail_out = chunk.size.toUInt()
                    val status = deflate(stream.ptr, Z_FINISH)
                    val produced = chunk.size - stream.avail_out.toInt()
                    if (produced > 0) output.write(chunk, 0, produced)
                    if (status == Z_STREAM_END) break
                    if (status != Z_OK && !(status == Z_BUF_ERROR && produced > 0)) {
                        throw IOException("gzip deflate failed: $status")
                    }
                }
            }
        }
    } finally {
        deflateEnd(stream.ptr)
    }
    output.readByteArray()
}

internal actual fun gzipDecompress(data: ByteArray): ByteArray {
    if (data.isEmpty()) failGzip("Empty gzip stream")
    return memScoped {
        val stream = alloc<z_stream>()
        val initStatus = inflateInit2_(
            stream.ptr,
            GzipWindowBits,
            ZLIB_VERSION,
            sizeOf<z_stream>().toInt(),
        )
        if (initStatus != Z_OK) failGzip("gzip inflateInit2 failed: $initStatus")

        val output = Buffer()
        val chunk = ByteArray(ChunkSize)
        try {
            data.usePinned { inputPinned ->
                stream.next_in = inputPinned.addressOf(0).reinterpret()
                stream.avail_in = data.size.toUInt()
                chunk.usePinned { outputPinned ->
                    while (true) {
                        stream.next_out = outputPinned.addressOf(0).reinterpret()
                        stream.avail_out = chunk.size.toUInt()
                        val status = inflate(stream.ptr, Z_NO_FLUSH)
                        val produced = chunk.size - stream.avail_out.toInt()
                        if (produced > 0) output.write(chunk, 0, produced)
                        if (status == Z_STREAM_END) break
                        if (status != Z_OK || (produced == 0 && stream.avail_in == 0u)) {
                            failGzip("gzip inflate failed: $status")
                        }
                    }
                }
            }
        } finally {
            inflateEnd(stream.ptr)
        }
        output.readByteArray()
    }
}

private fun failGzip(message: String): Nothing = throw IOException(message)
