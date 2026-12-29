package app.tfdn.lirelle.core.watch

import app.tfdn.lirelle.core.ids.BookId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class IosWatchBridgeTest {

    private class FakeHost : IosWatchConnectivityHost {
        var activated = false
        var refreshed = 0
        val sentMessages = mutableListOf<Pair<String, Boolean>>()
        val transferredFiles = mutableListOf<WatchConnectivityFileSpec>()
        val cancelledTransfers = mutableListOf<String>()

        override fun activate() {
            activated = true
        }

        override fun refreshState() {
            refreshed++
        }

        override fun sendWireMessage(json: String, highPriority: Boolean) {
            sentMessages += json to highPriority
        }

        override fun transferFile(spec: WatchConnectivityFileSpec) {
            transferredFiles += spec
        }

        override fun cancelFileTransfers(transferId: String) {
            cancelledTransfers += transferId
        }
    }

    private class FakeStager : WatchConnectivityFileStager {
        val stagedIds = mutableListOf<String>()
        val cleanedIds = mutableListOf<String>()
        var shutdownCalled = false

        override suspend fun stage(
            transferId: String,
            manifest: WatchBookManifest,
            bundle: WatchRelayBundle,
        ): List<WatchConnectivityFileSpec> {
            stagedIds += transferId
            return manifest.tracks.mapIndexed { idx, track ->
                WatchConnectivityFileSpec(
                    localPath = "/tmp/staging/$transferId/${track.filename}",
                    transferId = transferId,
                    fileIndex = idx,
                    isCover = false,
                    filename = track.filename,
                )
            }
        }

        override fun cleanup(transferId: String) {
            cleanedIds += transferId
        }

        override fun shutdown() {
            shutdownCalled = true
        }
    }

    private fun sampleManifest(source: WatchDownloadSourceSpec) = WatchBookManifest(
        profileId = "profile-1",
        bookId = "book-42",
        title = "The Strange Case of Dr. Jekyll and Mr. Hyde",
        authors = listOf("Robert Louis Stevenson"),
        coverFilename = "cover.jpg",
        kind = WatchAudioKind.Audiobook,
        tracks = listOf(
            WatchTrack(
                index = 0,
                filename = "track-000.m4b",
                mimeType = "audio/mp4",
                sizeBytes = 2048L,
                durationMs = 120_000L,
            ),
        ),
        chapters = listOf(
            WatchChapter(title = "Story of the Door", startMs = 0L, endMs = 120_000L),
        ),
        initialPositionMs = 15_000L,
        playbackSpeed = 1.25f,
        skipBackSeconds = 15,
        skipForwardSeconds = 30,
        source = source,
    )

    @Test
    fun watchConnectivityFilesRoundTripsAndMatchesWireSchema() {
        val msg: WatchWireMessage = WatchWireMessage.SendBookRequest(
            transferId = "tx-1",
            manifest = sampleManifest(
                WatchDownloadSourceSpec.WatchConnectivityFiles(
                    transferId = "tx-1",
                    trackCount = 1,
                    hasCover = true,
                ),
            ),
        )
        val encoded = WatchProtocolJson.encodeToString(WatchWireMessage.serializer(), msg)
        assertTrue(encoded.contains("\"type\":\"send_book\""))
        assertTrue(encoded.contains("\"type\":\"watch_connectivity\""))
        val decoded = WatchProtocolJson.decodeFromString(WatchWireMessage.serializer(), encoded)
        assertEquals(msg, decoded)
    }

    @Test
    fun sessionStateTransitionsAndWatchConnectivitySendFlow() = runTest {
        val host = FakeHost()
        val stager = FakeStager()
        val bridge = IosWatchBridge(
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
            hostProvider = { host },
            stager = stager,
            preparer = { _, _, registerRelay ->
                val ep = registerRelay(WatchRelayBundle(tracks = emptyList()))
                WatchPreparedBook.Ready(
                    manifest = sampleManifest(
                        WatchDownloadSourceSpec.WatchConnectivityFiles(
                            transferId = ep.sessionToken,
                            trackCount = 1,
                            hasCover = false,
                        ),
                    ),
                )
            },
            playbackSink = { _, _ -> WatchProgressAckResult(emptyList(), emptyList()) },
            activeProfileId = { "profile-1" },
        )

        bridge.onSessionStateChanged(
            isSupported = true,
            isPaired = true,
            isWatchAppInstalled = true,
            isReachable = true,
        )
        assertIs<WatchConnectionState.Connected>(bridge.connectionState.value)

        val started = assertIs<WatchSendResult.Started>(
            bridge.sendToWatch(BookId("book-42"), WatchAudioKind.Audiobook),
        )
        assertEquals(listOf(started.transferId), stager.stagedIds)
        assertEquals(1, host.transferredFiles.size)
        assertTrue(
            host.sentMessages.any { (json, _) -> json.contains("\"type\":\"send_book\"") },
        )

        bridge.onFileTransferProgress(started.transferId, bytesSent = 1024L, totalBytes = 2048L)
        assertEquals(1024L, bridge.activeTransfers.value[BookId("book-42")]?.bytesReceived)

        bridge.cancelTransfer(BookId("book-42"))
        assertEquals(listOf(started.transferId), host.cancelledTransfers)
        assertEquals(listOf(started.transferId), stager.cleanedIds)
        assertTrue(bridge.activeTransfers.value.isEmpty())
        bridge.close()
        assertTrue(stager.shutdownCalled)
    }

    @Test
    fun progressBatchFiltersByProfileAndSendsAck() = runTest {
        val host = FakeHost()
        val receivedOps = mutableListOf<String>()
        val bridge = IosWatchBridge(
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
            hostProvider = { host },
            stager = FakeStager(),
            preparer = { _, _, _ -> WatchPreparedBook.NoAudio },
            playbackSink = { updates, sessions ->
                receivedOps += updates.map { it.operationId }
                WatchProgressAckResult(updates.map { it.operationId }, sessions.map { it.sessionId })
            },
            activeProfileId = { "profile-1" },
        )
        val batch = WatchWireMessage.ProgressBatch(
            updates = listOf(
                WatchProgressUpdate("op-1", "profile-1", "book-42", 0, 5000L, 5000L, 1_799_000_000L),
                WatchProgressUpdate("op-2", "profile-2", "book-99", 0, 1000L, 1000L, 1_799_000_000L),
            ),
            sessions = listOf(
                WatchListeningSession("sess-1", "profile-1", "book-42", 1000L, 31000L, 30000L, 0L, 30000L),
            ),
        )
        bridge.onWireMessageReceived(WatchProtocolJson.encodeToString(WatchWireMessage.serializer(), batch))

        assertEquals(listOf("op-1"), receivedOps)
        val ackJson = host.sentMessages.last().first
        val ack = WatchProtocolJson.decodeFromString(WatchWireMessage.serializer(), ackJson)
        assertIs<WatchWireMessage.ProgressAck>(ack)
        assertEquals(listOf("op-1"), ack.operationIds)
        assertEquals(listOf("sess-1"), ack.sessionIds)
        bridge.close()
    }

    @Test
    fun unsupportedSessionReturnsNoPairedWatchAndUnavailable() = runTest {
        val bridge = IosWatchBridge(
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
            hostProvider = { FakeHost() },
            stager = FakeStager(),
            preparer = { _, _, _ -> WatchPreparedBook.NoAudio },
            playbackSink = { _, _ -> WatchProgressAckResult(emptyList(), emptyList()) },
            activeProfileId = { "profile-1" },
        )
        bridge.onSessionStateChanged(
            isSupported = false,
            isPaired = false,
            isWatchAppInstalled = false,
            isReachable = false,
        )
        assertEquals(WatchConnectionState.NoPairedWatch, bridge.connectionState.value)
        assertEquals(
            WatchSendResult.WatchUnavailable,
            bridge.sendToWatch(BookId("book-42"), WatchAudioKind.Audiobook),
        )
        bridge.close()
    }

    @Test
    fun registryBuffersEarlyMessagesAndReplaysOnAttach() {
        val received = mutableListOf<String>()
        val receiver = object : IosWatchConnectivityReceiver {
            override fun onSessionStateChanged(
                isSupported: Boolean,
                isPaired: Boolean,
                isWatchAppInstalled: Boolean,
                isReachable: Boolean,
            ) = Unit

            override fun onWireMessageReceived(json: String) {
                received += json
            }

            override fun onFileTransferProgress(transferId: String, bytesSent: Long, totalBytes: Long) = Unit

            override fun onFileTransferFailed(transferId: String, error: String) = Unit
        }

        IosWatchConnectivityRegistry.onWireMessageReceived("""{"type":"ping","timestampMs":1}""")
        IosWatchConnectivityRegistry.onWireMessageReceived("""{"type":"ping","timestampMs":2}""")
        assertTrue(received.isEmpty())

        IosWatchConnectivityRegistry.attachReceiver(receiver)
        try {
            assertEquals(
                listOf(
                    """{"type":"ping","timestampMs":1}""",
                    """{"type":"ping","timestampMs":2}""",
                ),
                received,
            )
            IosWatchConnectivityRegistry.onWireMessageReceived("""{"type":"ping","timestampMs":3}""")
            assertEquals(3, received.size)
        } finally {
            IosWatchConnectivityRegistry.detachReceiver(receiver)
        }
    }

    @Test
    fun prepareCancellationAndFailureCleanUpStagedFiles() = runTest {
        val stager = FakeStager()
        val failingBridge = IosWatchBridge(
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
            hostProvider = { FakeHost() },
            stager = stager,
            preparer = { _, _, _ -> throw IllegalStateException("disk full") },
            playbackSink = { _, _ -> WatchProgressAckResult(emptyList(), emptyList()) },
            activeProfileId = { "profile-1" },
        )
        failingBridge.onSessionStateChanged(true, true, true, true)
        assertIs<WatchSendResult.Failed>(failingBridge.sendToWatch(BookId("book-42"), WatchAudioKind.Audiobook))
        assertEquals(1, stager.cleanedIds.size)
        failingBridge.close()

        val cancellingStager = FakeStager()
        val cancellingBridge = IosWatchBridge(
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
            hostProvider = { FakeHost() },
            stager = cancellingStager,
            preparer = { _, _, _ -> throw CancellationException("cancelled") },
            playbackSink = { _, _ -> WatchProgressAckResult(emptyList(), emptyList()) },
            activeProfileId = { "profile-1" },
        )
        cancellingBridge.onSessionStateChanged(true, true, true, true)
        var cancelled = false
        try {
            cancellingBridge.sendToWatch(BookId("book-42"), WatchAudioKind.Audiobook)
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
        assertEquals(1, cancellingStager.cleanedIds.size)
        cancellingBridge.close()
    }

    @Test
    fun cancelDuringStagingPreventsDispatch() = runTest {
        val host = FakeHost()
        val gate = CompletableDeferred<Unit>()
        val cleaned = mutableListOf<String>()
        val stager = object : WatchConnectivityFileStager {
            override suspend fun stage(
                transferId: String,
                manifest: WatchBookManifest,
                bundle: WatchRelayBundle,
            ): List<WatchConnectivityFileSpec> {
                gate.await()
                return listOf(
                    WatchConnectivityFileSpec("/tmp/$transferId/t0.m4b", transferId, 0, false, "t0.m4b"),
                )
            }

            override fun cleanup(transferId: String) {
                cleaned += transferId
            }

            override fun shutdown() = Unit
        }
        val bridge = IosWatchBridge(
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
            hostProvider = { host },
            stager = stager,
            preparer = { _, _, registerRelay ->
                val ep = registerRelay(WatchRelayBundle(tracks = emptyList()))
                WatchPreparedBook.Ready(
                    manifest = sampleManifest(
                        WatchDownloadSourceSpec.WatchConnectivityFiles(ep.sessionToken, 1, false),
                    ),
                )
            },
            playbackSink = { _, _ -> WatchProgressAckResult(emptyList(), emptyList()) },
            activeProfileId = { "profile-1" },
        )
        bridge.onSessionStateChanged(true, true, true, true)
        val sendJob = async { bridge.sendToWatch(BookId("book-42"), WatchAudioKind.Audiobook) }
        testScheduler.runCurrent()
        bridge.cancelTransfer(BookId("book-42"))
        gate.complete(Unit)
        val result = sendJob.await()
        assertIs<WatchSendResult.Failed>(result)
        assertTrue(host.transferredFiles.isEmpty())
        assertTrue(host.sentMessages.none { (json, _) -> json.contains("\"type\":\"send_book\"") })
        assertTrue(cleaned.isNotEmpty())
        bridge.close()
    }

    private fun encodeWire(message: WatchWireMessage): String =
        WatchProtocolJson.encodeToString(WatchWireMessage.serializer(), message)

    @Test
    fun directTicketSurvivesEarlyInventoryAndIgnoresDelayedProgressAfterCancel() = runTest {
        val ticket = WatchDownloadSourceSpec.DirectTicket("https://example.invalid", "tok", 9_999_999L, listOf("/t0"))
        val bridge = IosWatchBridge(
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
            hostProvider = { FakeHost() },
            stager = FakeStager(),
            preparer = { _, _, _ -> WatchPreparedBook.Ready(manifest = sampleManifest(ticket)) },
            playbackSink = { _, _ -> WatchProgressAckResult(emptyList(), emptyList()) },
            activeProfileId = { "profile-1" },
        )
        bridge.onSessionStateChanged(true, true, true, true)
        val started = assertIs<WatchSendResult.Started>(bridge.sendToWatch(BookId("book-42"), WatchAudioKind.Audiobook))

        bridge.onWireMessageReceived(encodeWire(WatchWireMessage.InventoryReport(emptyList(), emptyList(), 1000L, 0L)))
        assertEquals(started.transferId, bridge.activeTransfers.value[BookId("book-42")]?.transferId)

        bridge.cancelTransfer(BookId("book-42"))
        assertTrue(bridge.activeTransfers.value.isEmpty())

        val lateProgress = WatchWireMessage.TransferProgress(
            started.transferId,
            "book-42",
            512L,
            2048L,
            WatchTransferStatus.Downloading,
        )
        bridge.onWireMessageReceived(encodeWire(lateProgress))
        assertTrue(bridge.activeTransfers.value.isEmpty())

        val lateTransfer = WatchTransferState(
            started.transferId,
            "profile-1",
            "book-42",
            "Book",
            512L,
            2048L,
            WatchTransferStatus.Downloading,
        )
        val lateInventory = WatchWireMessage.InventoryReport(emptyList(), listOf(lateTransfer), 1000L, 0L)
        bridge.onWireMessageReceived(encodeWire(lateInventory))
        assertTrue(bridge.activeTransfers.value.isEmpty())
        bridge.close()
    }

    @Test
    fun unknownProgressRequestsInventoryInsteadOfFabricatingActiveTransfer() = runTest {
        val host = FakeHost()
        val bridge = IosWatchBridge(
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
            hostProvider = { host },
            stager = FakeStager(),
            preparer = { _, _, _ -> WatchPreparedBook.NoAudio },
            playbackSink = { _, _ -> WatchProgressAckResult(emptyList(), emptyList()) },
            activeProfileId = { "profile-2" },
        )
        bridge.onSessionStateChanged(true, true, true, true)
        val sentBefore = host.sentMessages.size
        val unknownProgress = WatchWireMessage.TransferProgress(
            transferId = "tx-other-profile",
            bookId = "book-99",
            bytesReceived = 100L,
            totalBytes = 1000L,
            status = WatchTransferStatus.Downloading,
        )
        bridge.onWireMessageReceived(WatchProtocolJson.encodeToString(WatchWireMessage.serializer(), unknownProgress))
        assertTrue(bridge.activeTransfers.value.isEmpty())
        assertTrue(
            host.sentMessages.drop(sentBefore).any { (json, _) ->
                json.contains("\"type\":\"request_inventory\"")
            },
        )
        bridge.close()
    }
}
