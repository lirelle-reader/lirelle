package app.tfdn.lirelle.feature.player.service

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CastSessionExtrasTest {
    @Test
    fun roundTripsCastExtrasAndCommands() {
        val extras = PlayerSessionExtras(
            cast = CastSessionExtras(
                status = CastConnectionStatus.Connected,
                deviceId = "dev-1",
                deviceName = "Salon TV",
                volume = 0.7f,
                muted = false,
                discovering = true,
                devices = listOf(
                    CastDeviceSummary("dev-1", "Salon TV", "Chromecast", hasVideo = true),
                    CastDeviceSummary("dev-2", "Cuisine", "Nest Audio", hasVideo = false),
                ),
            ),
        )

        val decoded = PlayerSessionExtras.from(extras.toBundle())
        assertThat(decoded.cast).isEqualTo(extras.cast)

        val connectCmd = PlayerCommand.CastConnect("dev-1")
        assertThat(PlayerCommand.of(connectCmd.action, connectCmd.args())).isEqualTo(connectCmd)

        val volCmd = PlayerCommand.CastSetVolume(volume = 0.45f, muted = true)
        assertThat(PlayerCommand.of(volCmd.action, volCmd.args())).isEqualTo(volCmd)

        assertThat(
            PlayerCommand.of(
                PlayerSessionContract.ACTION_CAST_START_DISCOVERY,
                PlayerCommand.CastStartDiscovery.args(),
            ),
        ).isEqualTo(PlayerCommand.CastStartDiscovery)
        assertThat(
            PlayerCommand.of(PlayerSessionContract.ACTION_CAST_DISCONNECT, PlayerCommand.CastDisconnect.args()),
        ).isEqualTo(PlayerCommand.CastDisconnect)
    }
}
