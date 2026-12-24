package app.tfdn.lirelle.core.watch

import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import okio.BufferedSink
import okio.BufferedSource
import okio.EOFException
import okio.IOException

/** Raised when a framed phone ↔ watch wire message is malformed or exceeds the size limit. */
class WatchFrameException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * 4-byte big-endian length-prefixed UTF-8 JSON framing over any Okio stream (Bluetooth RFCOMM socket,
 * unit-test pipe, etc.).
 */
object WatchFrameCodec {
    /** Maximum permitted payload size per frame (1 MiB). */
    const val MaxFrameBytes: Int = 1024 * 1024

    /** Encodes [message] and writes a length-prefixed frame to [sink], then flushes. */
    fun writeFrame(sink: BufferedSink, message: WatchWireMessage) {
        val bytes = WatchProtocolJson.encodeToString<WatchWireMessage>(message).encodeToByteArray()
        if (bytes.size > MaxFrameBytes) {
            throw WatchFrameException("Outgoing watch frame exceeds limit: ${bytes.size} > $MaxFrameBytes")
        }
        sink.writeInt(bytes.size)
        sink.write(bytes)
        sink.flush()
    }

    /**
     * Reads the next length-prefixed [WatchWireMessage] from [source], or returns `null` on clean EOF
     * between frames.
     */
    fun readFrame(source: BufferedSource): WatchWireMessage? {
        if (source.exhausted()) return null
        val length = readLength(source)
        val payload = readPayload(source, length)
        return decodePayload(payload)
    }

    private fun readLength(source: BufferedSource): Int {
        val length = try {
            source.readInt()
        } catch (eof: EOFException) {
            throw WatchFrameException("Truncated watch frame header", eof)
        }
        if (length <= 0 || length > MaxFrameBytes) {
            throw WatchFrameException("Invalid watch frame length: $length")
        }
        return length
    }

    private fun readPayload(source: BufferedSource, length: Int): ByteArray = try {
        source.readByteArray(length.toLong())
    } catch (eof: EOFException) {
        throw WatchFrameException("Truncated watch frame payload (expected $length bytes)", eof)
    }

    private fun decodePayload(bytes: ByteArray): WatchWireMessage = try {
        val text = bytes.decodeToString(throwOnInvalidSequence = true)
        WatchProtocolJson.decodeFromString<WatchWireMessage>(text)
    } catch (error: CharacterCodingException) {
        throw WatchFrameException("Invalid watch frame UTF-8", error)
    } catch (error: SerializationException) {
        throw WatchFrameException("Invalid watch frame JSON", error)
    }
}
