package app.tfdn.lirelle.core.audio.cast

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CastMediaControllerTest {
    private class FakeCastChannel : CastChannel {
        val sent = mutableListOf<CastMessage>()
        val incoming = Channel<CastMessage>(Channel.UNLIMITED)
        var connected = false
        var closed = false

        override suspend fun connect() {
            connected = true
        }

        override suspend fun send(message: CastMessage) {
            sent += message
            if (message.namespace == NamespaceReceiver && message.payloadUtf8?.contains("LAUNCH") == true) {
                incoming.trySend(
                    CastMessage(
                        sourceId = ReceiverDestinationId,
                        destinationId = message.sourceId,
                        namespace = NamespaceReceiver,
                        payloadUtf8 = """
                            {
                              "type":"RECEIVER_STATUS",
                              "status":{
                                "applications":[{"appId":"CC1AD845","sessionId":"sess-1","transportId":"web-42"}],
                                "volume":{"level":0.65,"muted":false}
                              }
                            }
                        """.trimIndent(),
                    ),
                )
            }
        }

        override suspend fun receive(): CastMessage? = incoming.receiveCatching().getOrNull()

        override fun close() {
            closed = true
            incoming.close()
        }
    }

    @Test
    fun connectsAndLaunchesDefaultMediaReceiver() = runTest {
        val channel = FakeCastChannel()
        val bgScope = TestScope(StandardTestDispatcher(testScheduler))
        val controller = CastMediaController(channel, bgScope, monotonicMs = { 1_000L })

        controller.connect()
        assertThat(controller.state.value.connected).isTrue()
        assertThat(controller.state.value.volume).isWithin(0.01f).of(0.65f)
        assertThat(channel.sent.map { it.destinationId to it.namespace }).containsExactly(
            ReceiverDestinationId to NamespaceConnection,
            ReceiverDestinationId to NamespaceReceiver,
            "web-42" to NamespaceConnection,
        ).inOrder()

        controller.close()
        assertThat(channel.closed).isTrue()
    }

    @Test
    fun loadsMediaInterpolatesPositionAndSendsCommands() = runTest {
        val channel = FakeCastChannel()
        var now = 1_000L
        val bgScope = TestScope(StandardTestDispatcher(testScheduler))
        val controller = CastMediaController(channel, bgScope, monotonicMs = { now })

        controller.connect()
        val track = CastTrack(
            mediaUrl = "http://192.168.1.10:9000/cast/tok/asset/0",
            contentType = "audio/mp4",
            title = "Project Hail Mary",
            subtitle = "Chapter 1",
            durationMs = 600_000L,
        )
        controller.load(CastLoadSpec(listOf(track), 0, 30_000L, 1.5f, autoplay = true))
        assertThat(channel.sent.last().payloadUtf8).contains("\"type\":\"LOAD\"")

        now = 2_000L
        channel.incoming.trySend(
            CastMessage(
                sourceId = "web-42",
                destinationId = "*",
                namespace = NamespaceMedia,
                payloadUtf8 = """{"type":"MEDIA_STATUS","status":[""" +
                    """{"mediaSessionId":99,"playerState":"PLAYING","currentTime":32.0,"playbackRate":1.5}]}""",
            ),
        )
        bgScope.runCurrent()

        assertThat(controller.state.value.mediaState).isEqualTo(CastMediaState.Playing)
        assertThat(controller.state.value.interpolatedPositionMs(6_000L)).isEqualTo(38_000L)

        controller.pause()
        controller.seek(45_000L)
        controller.setPlaybackRate(1.25f)
        controller.setVolume(level = 0.4f)
        assertThat(channel.sent.any { it.payloadUtf8?.contains("\"type\":\"PAUSE\"") == true }).isTrue()
        assertThat(channel.sent.any { it.payloadUtf8?.contains("\"type\":\"SEEK\"") == true }).isTrue()
        assertThat(channel.sent.any { it.payloadUtf8?.contains("\"type\":\"SET_PLAYBACK_RATE\"") == true }).isTrue()
        assertThat(channel.sent.any { it.payloadUtf8?.contains("\"type\":\"SET_VOLUME\"") == true }).isTrue()
        controller.close()
    }

    @Test
    fun heartbeatTimeoutTriggersDisconnectCallback() = runTest {
        val channel = FakeCastChannel()
        var now = 0L
        var disconnected = false
        val bgScope = TestScope(StandardTestDispatcher(testScheduler))
        val controller = CastMediaController(
            channel = channel,
            scope = bgScope,
            monotonicMs = { now },
            onDisconnected = { disconnected = true },
            timings = CastTimings(heartbeatIntervalMs = 1_000L, heartbeatTimeoutMs = 2_500L),
        )

        controller.connect()
        now = 3_000L
        bgScope.advanceTimeBy(1_500L)
        bgScope.runCurrent()

        assertThat(disconnected).isTrue()
        assertThat(controller.state.value.connected).isFalse()
    }

    @Test
    fun bufferingZeroTimeDoesNotOverwriteLoadedPosition() = runTest {
        val channel = FakeCastChannel()
        val bgScope = TestScope(StandardTestDispatcher(testScheduler))
        val controller = CastMediaController(channel, bgScope, monotonicMs = { 1_000L })

        controller.connect()
        val track = CastTrack("http://192.168.1.10:9000/cast/tok/asset/0", "audio/mp4", "Dune")
        controller.load(CastLoadSpec(listOf(track), 0, 421_000L, 1f, autoplay = true))

        channel.incoming.trySend(
            CastMessage(
                sourceId = "web-42",
                destinationId = "*",
                namespace = NamespaceMedia,
                payloadUtf8 = """{"type":"MEDIA_STATUS","status":[""" +
                    """{"mediaSessionId":1,"playerState":"BUFFERING","currentTime":0.0}]}""",
            ),
        )
        bgScope.runCurrent()

        assertThat(controller.state.value.positionMs).isEqualTo(421_000L)
        controller.close()
    }

    @Test
    fun queueLoadSendsResumeOffsetOnceAndAppliesRateWhenSessionExists() = runTest {
        val channel = FakeCastChannel()
        val bgScope = TestScope(StandardTestDispatcher(testScheduler))
        val controller = CastMediaController(channel, bgScope, monotonicMs = { 1_000L })
        controller.connect()

        controller.load(CastLoadSpec(tracks(3), startIndex = 1, 30_000L, 1.5f, autoplay = false))
        val queueLoad = channel.sent.last().payloadUtf8.orEmpty()
        assertThat(queueLoad).contains("\"type\":\"QUEUE_LOAD\"")
        assertThat(queueLoad).contains("\"currentTime\":30.0")
        assertThat(queueLoad).doesNotContain("\"startTime\":30.0")
        // Only the start item honours the paused handoff.
        assertThat(Regex("\"autoplay\":false").findAll(queueLoad).count()).isEqualTo(1)
        assertThat(channel.countType("SET_PLAYBACK_RATE")).isEqualTo(0)

        controller.pause()
        assertThat(channel.countType("PAUSE")).isEqualTo(0)

        channel.mediaStatus(sessionId = 7, state = "PLAYING", time = 30.0)
        bgScope.runCurrent()

        assertThat(channel.countType("SET_PLAYBACK_RATE")).isEqualTo(1)
        assertThat(channel.countType("PAUSE")).isEqualTo(1)
        controller.close()
    }

    @Test
    fun duplicateFinishedStatusDoesNotSkipNextFile() = runTest {
        val channel = FakeCastChannel()
        val bgScope = TestScope(StandardTestDispatcher(testScheduler))
        val controller = CastMediaController(channel, bgScope, monotonicMs = { 1_000L })
        controller.connect()
        // More files than a queue holds: single-file LOADs advanced by the controller.
        controller.load(CastLoadSpec(tracks(60), 0, 0L, 1f, autoplay = true))
        channel.mediaStatus(sessionId = 1, state = "PLAYING", time = 10.0)
        bgScope.runCurrent()

        channel.mediaStatus(sessionId = 1, state = "IDLE", time = 0.0, idleReason = "FINISHED")
        channel.mediaStatus(sessionId = 1, state = "IDLE", time = 0.0, idleReason = "FINISHED")
        bgScope.runCurrent()

        assertThat(channel.countType("LOAD")).isEqualTo(2)
        assertThat(controller.state.value.currentItemIndex).isEqualTo(1)
        controller.close()
    }

    private fun tracks(count: Int): List<CastTrack> =
        List(count) { CastTrack("http://192.168.1.10:9000/cast/tok/asset/$it?v=1", "audio/mpeg", "Part $it") }

    private fun FakeCastChannel.countType(type: String): Int =
        sent.count { it.payloadUtf8?.contains("\"type\":\"$type\"") == true }

    private fun FakeCastChannel.mediaStatus(sessionId: Long, state: String, time: Double, idleReason: String? = null) {
        val reason = idleReason?.let { ",\"idleReason\":\"$it\"" }.orEmpty()
        incoming.trySend(
            CastMessage(
                sourceId = "web-42",
                destinationId = "*",
                namespace = NamespaceMedia,
                payloadUtf8 = """{"type":"MEDIA_STATUS","status":[""" +
                    """{"mediaSessionId":$sessionId,"playerState":"$state","currentTime":$time$reason}]}""",
            ),
        )
    }
}
