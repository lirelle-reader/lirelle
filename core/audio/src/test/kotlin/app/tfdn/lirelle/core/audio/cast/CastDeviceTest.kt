package app.tfdn.lirelle.core.audio.cast

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CastDeviceTest {
    @Test
    fun parsesTvDeviceFromTxtRecord() {
        val device = parseCastTxtRecord(
            host = "192.168.1.42",
            port = 8009,
            attributes = mapOf(
                "id" to "abc123".encodeToByteArray(),
                "fn" to "Salon TV".encodeToByteArray(),
                "md" to "Chromecast".encodeToByteArray(),
                "ca" to "4101".encodeToByteArray(), // 0x1005 -> video + audio
            ),
        )
        assertThat(device).isEqualTo(
            CastDevice(
                id = "abc123",
                friendlyName = "Salon TV",
                modelName = "Chromecast",
                host = "192.168.1.42",
                port = 8009,
                hasVideo = true,
                isAudioGroup = false,
            ),
        )
    }

    @Test
    fun parsesAudioOnlySpeakerAndGroup() {
        val speaker = parseCastTxtRecord(
            host = "192.168.1.50",
            port = 8009,
            attributes = mapOf(
                "id" to "spk1".encodeToByteArray(),
                "fn" to "Cuisine".encodeToByteArray(),
                "md" to "Nest Audio".encodeToByteArray(),
                "ca" to "4".encodeToByteArray(),
            ),
        )
        assertThat(speaker?.hasVideo).isFalse()
        assertThat(speaker?.isAudioGroup).isFalse()

        val group = parseCastTxtRecord(
            host = "192.168.1.50",
            port = 32100,
            attributes = mapOf(
                "id" to "grp1".encodeToByteArray(),
                "fn" to "Maison".encodeToByteArray(),
                "md" to "Google Cast Group".encodeToByteArray(),
                "ca" to "36".encodeToByteArray(), // 0x24 -> audio + group
            ),
        )
        assertThat(group?.isAudioGroup).isTrue()
        assertThat(group?.port).isEqualTo(32100)
    }

    @Test
    fun rejectsNonAudioOrIncompleteRecords() {
        val noAudio = parseCastTxtRecord(
            host = "192.168.1.60",
            port = 8009,
            attributes = mapOf(
                "id" to "vid".encodeToByteArray(),
                "fn" to "Display".encodeToByteArray(),
                "ca" to "1".encodeToByteArray(), // video only, no audio bit 0x04
            ),
        )
        assertThat(noAudio).isNull()

        val missingName = parseCastTxtRecord(
            host = "192.168.1.60",
            port = 8009,
            attributes = mapOf("id" to "abc".encodeToByteArray()),
        )
        assertThat(missingName).isNull()
    }
}
