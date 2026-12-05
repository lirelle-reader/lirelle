package app.tfdn.lirelle.core.audio.cast

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

private const val WireTypeVarint = 0
private const val WireTypeLengthDelimited = 2
private const val FieldProtocolVersion = 1
private const val FieldSourceId = 2
private const val FieldDestinationId = 3
private const val FieldNamespace = 4
private const val FieldPayloadType = 5
private const val FieldPayloadUtf8 = 6
private const val FieldPayloadBinary = 7

private const val FieldTagShift = 3
private const val WireTypeMask = 0x07
private const val FirstHeaderByteCount = 1
private const val VarintMask = 0x7F
private const val VarintContinueBit = 0x80
private const val VarintShiftStep = 7
private const val MaxVarintBits = 35
private const val ByteMask = 0xFF
private const val Shift24 = 24
private const val Shift16 = 16
private const val Shift8 = 8
private const val FrameHeaderBytes = 4
private const val MaxFrameBytes = 1024 * 1024

/** Payload encoding inside a CastV2 [CastMessage]. */
enum class CastPayloadType(val wireValue: Int) {
    String(0),
    Binary(1),
    ;

    companion object {
        fun fromWire(value: Int): CastPayloadType =
            entries.firstOrNull { it.wireValue == value }
                ?: throw IOException("Unknown CastMessage payload_type: $value")
    }
}

/**
 * Proto2 `extensions.api.cast_channel.CastMessage` exchanged over a CastV2 TLS channel.
 */
data class CastMessage(
    val sourceId: String,
    val destinationId: String,
    val namespace: String,
    val payloadUtf8: String? = null,
    val payloadBinary: ByteArray? = null,
    val payloadType: CastPayloadType = if (payloadBinary != null) CastPayloadType.Binary else CastPayloadType.String,
    val protocolVersion: Int = 0,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CastMessage) return false
        return protocolVersion == other.protocolVersion &&
            sourceId == other.sourceId &&
            destinationId == other.destinationId &&
            namespace == other.namespace &&
            payloadType == other.payloadType &&
            payloadUtf8 == other.payloadUtf8 &&
            payloadBinary.contentEquals(other.payloadBinary)
    }

    override fun hashCode(): Int {
        var result = protocolVersion
        result = 31 * result + sourceId.hashCode()
        result = 31 * result + destinationId.hashCode()
        result = 31 * result + namespace.hashCode()
        result = 31 * result + payloadType.hashCode()
        result = 31 * result + (payloadUtf8?.hashCode() ?: 0)
        result = 31 * result + (payloadBinary?.contentHashCode() ?: 0)
        return result
    }
}

/**
 * Pure-Kotlin protobuf wire encoder/decoder and 4-byte length-prefixed framing for [CastMessage].
 */
object CastMessageCodec {
    fun encode(message: CastMessage): ByteArray {
        val out = ByteArrayOutputStream()
        writeVarintField(out, FieldProtocolVersion, message.protocolVersion)
        writeBytesField(out, FieldSourceId, message.sourceId.encodeToByteArray())
        writeBytesField(out, FieldDestinationId, message.destinationId.encodeToByteArray())
        writeBytesField(out, FieldNamespace, message.namespace.encodeToByteArray())
        writeVarintField(out, FieldPayloadType, message.payloadType.wireValue)
        message.payloadUtf8?.let { writeBytesField(out, FieldPayloadUtf8, it.encodeToByteArray()) }
        message.payloadBinary?.let { writeBytesField(out, FieldPayloadBinary, it) }
        return out.toByteArray()
    }

    fun decode(bytes: ByteArray): CastMessage {
        val reader = WireReader(bytes)
        var protocolVersion = 0
        var sourceId: String? = null
        var destinationId: String? = null
        var namespace: String? = null
        var payloadType: CastPayloadType? = null
        var payloadUtf8: String? = null
        var payloadBinary: ByteArray? = null

        while (reader.hasRemaining()) {
            val tag = reader.readVarint()
            val fieldNumber = tag ushr FieldTagShift
            val wireType = tag and WireTypeMask
            when (fieldNumber) {
                FieldProtocolVersion -> protocolVersion = reader.readVarint()
                FieldSourceId -> sourceId = reader.readBytes().decodeToString()
                FieldDestinationId -> destinationId = reader.readBytes().decodeToString()
                FieldNamespace -> namespace = reader.readBytes().decodeToString()
                FieldPayloadType -> payloadType = CastPayloadType.fromWire(reader.readVarint())
                FieldPayloadUtf8 -> payloadUtf8 = reader.readBytes().decodeToString()
                FieldPayloadBinary -> payloadBinary = reader.readBytes()
                else -> reader.skip(wireType)
            }
        }

        return CastMessage(
            sourceId = requireField(sourceId, "source_id"),
            destinationId = requireField(destinationId, "destination_id"),
            namespace = requireField(namespace, "namespace"),
            payloadUtf8 = payloadUtf8,
            payloadBinary = payloadBinary,
            payloadType = requireField(payloadType, "payload_type"),
            protocolVersion = protocolVersion,
        )
    }

    private fun <T> requireField(value: T?, name: String): T =
        value ?: throw IOException("CastMessage missing $name")

    fun writeFrame(output: OutputStream, message: CastMessage) {
        val payload = encode(message)
        val size = payload.size
        val header = byteArrayOf(
            ((size ushr Shift24) and ByteMask).toByte(),
            ((size ushr Shift16) and ByteMask).toByte(),
            ((size ushr Shift8) and ByteMask).toByte(),
            (size and ByteMask).toByte(),
        )
        output.write(header)
        output.write(payload)
        output.flush()
    }

    /** Reads one length-prefixed [CastMessage], or returns `null` on a clean EOF before the header. */
    fun readFrame(input: InputStream): CastMessage? {
        val header = ByteArray(FrameHeaderBytes)
        val first = input.read()
        if (first < 0) return null
        header[0] = first.toByte()
        readFully(input, header, FirstHeaderByteCount, FrameHeaderBytes - FirstHeaderByteCount)
        var length = 0
        for (b in header) {
            length = (length shl Shift8) or (b.toInt() and ByteMask)
        }
        if (length <= 0 || length > MaxFrameBytes) {
            throw IOException("Invalid CastV2 frame length: $length")
        }
        val body = ByteArray(length)
        readFully(input, body, 0, length)
        return decode(body)
    }

    private fun readFully(input: InputStream, buffer: ByteArray, offset: Int, length: Int) {
        var read = 0
        while (read < length) {
            val n = input.read(buffer, offset + read, length - read)
            if (n < 0) throw EOFException("Unexpected EOF while reading CastV2 frame")
            read += n
        }
    }

    private fun writeVarintField(out: ByteArrayOutputStream, fieldNumber: Int, value: Int) {
        writeVarint(out, (fieldNumber shl FieldTagShift) or WireTypeVarint)
        writeVarint(out, value)
    }

    private fun writeBytesField(out: ByteArrayOutputStream, fieldNumber: Int, data: ByteArray) {
        writeVarint(out, (fieldNumber shl FieldTagShift) or WireTypeLengthDelimited)
        writeVarint(out, data.size)
        out.write(data)
    }

    private fun writeVarint(out: ByteArrayOutputStream, value: Int) {
        var remaining = value
        while ((remaining and VarintMask.inv()) != 0) {
            out.write((remaining and VarintMask) or VarintContinueBit)
            remaining = remaining ushr VarintShiftStep
        }
        out.write(remaining and VarintMask)
    }

    private class WireReader(private val data: ByteArray) {
        private var pos = 0

        fun hasRemaining(): Boolean = pos < data.size

        fun readVarint(): Int {
            var result = 0
            var shift = 0
            while (shift < MaxVarintBits) {
                if (pos >= data.size) throw IOException("Truncated varint in CastMessage")
                val b = data[pos++].toInt() and ByteMask
                result = result or ((b and VarintMask) shl shift)
                if ((b and VarintContinueBit) == 0) return result
                shift += VarintShiftStep
            }
            throw IOException("Malformed varint in CastMessage")
        }

        fun readBytes(): ByteArray {
            val len = readVarint()
            if (len < 0 || pos + len > data.size) throw IOException("Invalid field length in CastMessage: $len")
            val slice = data.copyOfRange(pos, pos + len)
            pos += len
            return slice
        }

        fun skip(wireType: Int) {
            when (wireType) {
                WireTypeVarint -> readVarint()
                WireTypeLengthDelimited -> {
                    val len = readVarint()
                    if (len < 0 || pos + len > data.size) throw IOException("Invalid skip length: $len")
                    pos += len
                }
                else -> throw IOException("Unsupported wire type in CastMessage: $wireType")
            }
        }
    }
}
