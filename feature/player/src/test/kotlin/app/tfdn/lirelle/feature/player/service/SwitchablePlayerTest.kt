@file:OptIn(UnstableApi::class)

package app.tfdn.lirelle.feature.player.service

import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SwitchablePlayerTest {
    private class StubPlayer(looper: Looper, private val speed: Float) : SimpleBasePlayer(looper) {
        override fun getState(): State = State.Builder()
            .setPlaybackParameters(androidx.media3.common.PlaybackParameters(speed))
            .build()
    }

    @Test
    fun switchesBetweenLocalAndRemoteDelegates() {
        val looper = Looper.getMainLooper()
        val local = StubPlayer(looper, speed = 1f)
        val remote = StubPlayer(looper, speed = 1.5f)
        val switchable = SwitchablePlayer(local)

        assertThat(switchable.isRemote).isFalse()
        assertThat(switchable.playbackParameters.speed).isEqualTo(1f)

        switchable.switchTo(remote)
        assertThat(switchable.isRemote).isTrue()
        assertThat(switchable.playbackParameters.speed).isEqualTo(1.5f)

        switchable.switchToLocal()
        assertThat(switchable.isRemote).isFalse()
        assertThat(switchable.playbackParameters.speed).isEqualTo(1f)
    }
}
