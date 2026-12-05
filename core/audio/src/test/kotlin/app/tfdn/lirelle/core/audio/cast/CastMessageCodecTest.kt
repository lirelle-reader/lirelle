package app.tfdn.lirelle.core.audio.cast

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException

class CastMessageCodecTest {
    @Test
    fun roundTripsUtf8MessageAndFraming() {
        val original = CastMessage(
            sourceId = "sender-lirelle",
            destinationId = "receiver-0",
            namespace = NamespaceReceiver,
            payloadUtf8 = """{"type":"LAUNCH","requestId":1,"appId":"CC1AD845"}""",
        )

        val out = ByteArrayOutputStream()
        CastMessageCodec.writeFrame(out, original)
        val input = ByteArrayInputStream(out.toByteArray())

        val decoded = CastMessageCodec.readFrame(input)
        assertThat(decoded).isEqualTo(original)
        assertThat(CastMessageCodec.readFrame(input)).isNull()
    }

    @Test
    fun roundTripsBinaryPayload() {
        val original = CastMessage(
            sourceId = "sender-0",
            destinationId = "receiver-0",
            namespace = "urn:x-cast:com.google.cast.tp.deviceauth",
            payloadBinary = byteArrayOf(0x01, 0x02, 0x7F, 0x10),
        )
        val encoded = CastMessageCodec.encode(original)
        val decoded = CastMessageCodec.decode(encoded)
        assertThat(decoded).isEqualTo(original)
    }

    @Test
    fun rejectsTruncatedOrOversizedFrame() {
        val truncated = ByteArrayInputStream(byteArrayOf(0x00, 0x00, 0x00, 0x20, 0x01, 0x02))
        assertThrows(EOFException::class.java) {
            CastMessageCodec.readFrame(truncated)
        }

        val oversized = ByteArrayInputStream(byteArrayOf(0x10, 0x00, 0x00, 0x00))
        assertThrows(IOException::class.java) {
            CastMessageCodec.readFrame(oversized)
        }
    }
}
