package app.tfdn.lirelle.core.watch

import app.tfdn.lirelle.core.ids.BookId
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import okio.IOException

@OptIn(ExperimentalEncodingApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class DefaultWatchBridgeTest {

    private class FakeSession(override val deviceName: String = "Pixel Watch 3") : WatchTransportSession {
        val incoming = Channel<WatchWireMessage>(Channel.UNLIMITED)
        val outgoing = mutableListOf<WatchWireMessage>()
        var closed = false

        override suspend fun readMessage(): WatchWireMessage? = incoming.receiveCatching().getOrNull()

        override suspend fun writeMessage(message: WatchWireMessage) {
            outgoing += message
        }

        override fun close() {
            closed = true
            incoming.close()
        }
    }

    private class FakeTransport(
        var permission: Boolean = true,
        var devices: List<WatchPeerDevice> = listOf(
            WatchPeerDevice(address = "AA:BB:CC:DD:EE:FF", name = "Pixel Watch 3", isWatchClass = true),
        ),
    ) : WatchTransport {
        var nextSession: FakeSession = FakeSession()

        override fun hasPermission(): Boolean = permission
        override fun bondedWatches(): List<WatchPeerDevice> = devices
        override suspend fun connect(address: String): WatchTransportSession = nextSession
        override suspend fun acceptIncoming(): WatchTransportSession = nextSession
    }

    private class FakeRelayHost : WatchRelayHost {
        val registered = mutableMapOf<String, WatchRelayBundle>()
        val chunks = mutableMapOf<String, ByteArray>()

        override fun register(transferId: String, bundle: WatchRelayBundle): WatchRelayEndpoint {
            registered[transferId] = bundle
            return WatchRelayEndpoint(host = "192.168.1.42", port = 45678, sessionToken = "relay-tok-$transferId")
        }

        override fun unregister(transferId: String) {
            registered.remove(transferId)
        }

        override suspend fun readChunk(
            transferId: String,
            fileIndex: Int,
            isCover: Boolean,
            offsetBytes: Long,
            maxBytes: Int,
        ): RelayChunkResult? {
            val data = chunks[transferId] ?: return null
            val start = offsetBytes.toInt().coerceAtMost(data.size)
            val end = (start + maxBytes).coerceAtMost(data.size)
            return RelayChunkResult(
                bytes = data.copyOfRange(start, end),
                eof = end >= data.size,
            )
        }

        override fun shutdown() {
            registered.clear()
        }
    }

    private fun sampleManifest(source: WatchDownloadSourceSpec) = WatchBookManifest(
        profileId = "profile-1",
        bookId = "book-42",
        title = "Dune",
        authors = listOf("Frank Herbert"),
        kind = WatchAudioKind.Audiobook,
        tracks = listOf(
            WatchTrack(
                index = 0,
                filename = "track-0.m4b",
                mimeType = "audio/mp4",
                sizeBytes = 1000L,
                durationMs = 60_000L,
            ),
        ),
        source = source,
    )

    @Test
    fun sendToWatchUsesDirectTicketAndTracksProgressToCompletion() = runTest {
        val transport = FakeTransport()
        val relay = FakeRelayHost()
        val bridge = DefaultWatchBridge(
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
            transport = transport,
            relay = relay,
            preparer = { _, _, _ ->
                WatchPreparedBook.Ready(
                    manifest = sampleManifest(
                        WatchDownloadSourceSpec.DirectTicket(
                            baseUrl = "https://books.example.test",
                            bearerToken = "ticket-placeholder",
                            expiresAtEpochMs = 1_800_000_000_000L,
                            trackPaths = listOf("/api/v1/watch-downloads/files/1"),
                        ),
                    ),
                )
            },
            playbackSink = { _, _ -> WatchProgressAckResult(emptyList(), emptyList()) },
            activeProfileId = { "profile-1" },
        )

        val started = assertIs<WatchSendResult.Started>(bridge.sendToWatch(BookId("book-42"), WatchAudioKind.Audiobook))
        assertEquals(1, bridge.activeTransfers.value.size)
        assertTrue(transport.nextSession.outgoing.any { it is WatchWireMessage.SendBookRequest })

        transport.nextSession.incoming.send(
            WatchWireMessage.TransferProgress(
                transferId = started.transferId,
                bookId = "book-42",
                bytesReceived = 500L,
                totalBytes = 1000L,
                status = WatchTransferStatus.Downloading,
            ),
        )
        assertEquals(500L, bridge.activeTransfers.value[BookId("book-42")]?.bytesReceived)

        transport.nextSession.incoming.send(
            WatchWireMessage.TransferProgress(
                transferId = started.transferId,
                bookId = "book-42",
                bytesReceived = 1000L,
                totalBytes = 1000L,
                status = WatchTransferStatus.Completed,
            ),
        )
        assertTrue(bridge.activeTransfers.value.isEmpty())
        bridge.close()
    }

    @Test
    fun relayFallbackServesRfcommChunksAndCleansUpOnCancel() = runTest {
        val transport = FakeTransport()
        val relay = FakeRelayHost()
        val bridge = DefaultWatchBridge(
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
            transport = transport,
            relay = relay,
            preparer = { _, _, registerRelay ->
                val endpoint = registerRelay(WatchRelayBundle(tracks = emptyList()))
                WatchPreparedBook.Ready(
                    manifest = sampleManifest(
                        WatchDownloadSourceSpec.PhoneRelay(
                            host = endpoint.host,
                            port = endpoint.port,
                            sessionToken = endpoint.sessionToken,
                            fallbackRfcomm = true,
                        ),
                    ),
                )
            },
            playbackSink = { _, _ -> WatchProgressAckResult(emptyList(), emptyList()) },
            activeProfileId = { "profile-1" },
        )

        val started = assertIs<WatchSendResult.Started>(
            bridge.sendToWatch(BookId("book-42"), WatchAudioKind.Audiobook),
        )
        assertTrue(relay.registered.containsKey(started.transferId))
        relay.chunks[started.transferId] = "hello-watch-audio".encodeToByteArray()

        transport.nextSession.incoming.send(
            WatchWireMessage.RelayFileRequest(
                transferId = started.transferId,
                fileIndex = 0,
                isCover = false,
                offsetBytes = 0L,
            ),
        )

        val chunkMsg = transport.nextSession.outgoing.filterIsInstance<WatchWireMessage.RelayFileChunk>().single()
        assertEquals("hello-watch-audio", Base64.decode(chunkMsg.dataBase64).decodeToString())
        assertTrue(chunkMsg.eof)

        bridge.cancelTransfer(BookId("book-42"))
        assertTrue(relay.registered.isEmpty())
        assertTrue(bridge.activeTransfers.value.isEmpty())
        bridge.close()
    }

    @Test
    fun progressBatchFiltersByActiveProfileAndAcksAcceptedIds() = runTest {
        val transport = FakeTransport()
        val ingestedOps = mutableListOf<String>()
        val bridge = DefaultWatchBridge(
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
            transport = transport,
            relay = FakeRelayHost(),
            preparer = { _, _, _ -> WatchPreparedBook.NoAudio },
            playbackSink = { updates, sessions ->
                ingestedOps += updates.map { it.operationId }
                WatchProgressAckResult(updates.map { it.operationId }, sessions.map { it.sessionId })
            },
            activeProfileId = { "profile-1" },
        )

        bridge.syncNow()
        val matchingUpdate = WatchProgressUpdate(
            "op-match", "profile-1", "book-42", 0, 12_000L, 12_000L, 1_799_000_000L,
        )
        val otherUpdate = WatchProgressUpdate(
            "op-other", "profile-2", "book-99", 0, 5_000L, 5_000L, 1_799_000_000L,
        )
        val matchingSession = WatchListeningSession(
            "sess-match", "profile-1", "book-42", 1_000L, 61_000L, 60_000L, 0L, 60_000L,
        )
        transport.nextSession.incoming.send(
            WatchWireMessage.ProgressBatch(listOf(matchingUpdate, otherUpdate), listOf(matchingSession)),
        )

        assertEquals(listOf("op-match"), ingestedOps)
        val ack = transport.nextSession.outgoing.filterIsInstance<WatchWireMessage.ProgressAck>().single()
        assertEquals(listOf("op-match"), ack.operationIds)
        assertEquals(listOf("sess-match"), ack.sessionIds)
        bridge.close()
    }

    @Test
    fun permissionMissingReturnsPermissionRequired() = runTest {
        val bridge = DefaultWatchBridge(
            scope = backgroundScope,
            transport = FakeTransport(permission = false),
            relay = FakeRelayHost(),
            preparer = { _, _, _ -> WatchPreparedBook.NoAudio },
            playbackSink = { _, _ -> WatchProgressAckResult(emptyList(), emptyList()) },
            activeProfileId = { "profile-1" },
        )

        val result = bridge.sendToWatch(BookId("book-42"), WatchAudioKind.Audiobook)
        assertEquals(WatchSendResult.PermissionRequired, result)
    }

    @Test
    fun lateTransferProgressAndChunkReadFailureDoNotCorruptActiveSession() = runTest {
        val transport = FakeTransport()
        val failingRelay = object : WatchRelayHost {
            override fun register(transferId: String, bundle: WatchRelayBundle) =
                WatchRelayEndpoint("127.0.0.1", 1234, "tok")
            override fun unregister(transferId: String) = Unit
            override suspend fun readChunk(
                transferId: String,
                fileIndex: Int,
                isCover: Boolean,
                offsetBytes: Long,
                maxBytes: Int,
            ): RelayChunkResult? = throw IOException("asset missing")
            override fun shutdown() = Unit
        }
        val bridge = DefaultWatchBridge(
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
            transport = transport,
            relay = failingRelay,
            preparer = { _, _, _ ->
                WatchPreparedBook.Ready(
                    sampleManifest(WatchDownloadSourceSpec.PhoneRelay("127.0.0.1", 1234, "tok")),
                )
            },
            playbackSink = { _, _ -> WatchProgressAckResult(emptyList(), emptyList()) },
            activeProfileId = { "profile-1" },
        )

        val started = assertIs<WatchSendResult.Started>(
            bridge.sendToWatch(BookId("book-42"), WatchAudioKind.Audiobook),
        )
        // Late terminal message for an older transfer ID must not remove the current transfer.
        transport.nextSession.incoming.send(
            WatchWireMessage.TransferProgress("stale-tx", "book-42", 0L, 1000L, WatchTransferStatus.Cancelled),
        )
        assertEquals(started.transferId, bridge.activeTransfers.value[BookId("book-42")]?.transferId)

        // Asset read IOException during RelayFileRequest must not disconnect the session.
        transport.nextSession.incoming.send(WatchWireMessage.RelayFileRequest(started.transferId, 0))
        assertIs<WatchConnectionState.Connected>(bridge.connectionState.value)

        bridge.close()
        assertIs<WatchConnectionState.Disconnected>(bridge.connectionState.value)
    }
}
