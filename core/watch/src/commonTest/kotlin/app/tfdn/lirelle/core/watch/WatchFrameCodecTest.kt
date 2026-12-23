package app.tfdn.lirelle.core.watch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import okio.Buffer

class WatchFrameCodecTest {

    private fun sampleManifest(source: WatchDownloadSourceSpec): WatchBookManifest = WatchBookManifest(
        profileId = "profile-1",
        bookId = "book-42",
        title = "Dune",
        authors = listOf("Frank Herbert"),
        coverFilename = "cover.jpg",
        kind = WatchAudioKind.Audiobook,
        tracks = listOf(
            WatchTrack(
                index = 0,
                filename = "track-000.m4b",
                mimeType = "audio/mp4",
                sizeBytes = 123_456_789L,
                durationMs = 3_600_000L,
            ),
        ),
        chapters = listOf(
            WatchChapter(title = "Chapter 1", startMs = 0L, endMs = 1_800_000L),
            WatchChapter(title = "Chapter 2", startMs = 1_800_000L, endMs = 3_600_000L),
        ),
        initialPositionMs = 42_000L,
        playbackSpeed = 1.25f,
        skipBackSeconds = 15,
        skipForwardSeconds = 30,
        source = source,
    )

    private fun assertRoundTrip(messages: List<WatchWireMessage>) {
        val buffer = Buffer()
        for (message in messages) {
            WatchFrameCodec.writeFrame(buffer, message)
        }
        val decoded = mutableListOf<WatchWireMessage>()
        while (true) {
            val next = WatchFrameCodec.readFrame(buffer) ?: break
            decoded += next
        }
        assertEquals(messages, decoded)
        assertNull(WatchFrameCodec.readFrame(buffer))
    }

    @Test
    fun roundTripControlAndTransferMessages() {
        assertRoundTrip(
            listOf(
                WatchWireMessage.Hello(
                    protocolVersion = WatchProtocolVersion,
                    deviceName = "Pixel Watch 3",
                    appVersion = "1.3.0",
                    freeStorageBytes = 14_000_000_000L,
                    usedStorageBytes = 1_200_000_000L,
                ),
                WatchWireMessage.SendBookRequest(
                    transferId = "tx-1",
                    manifest = sampleManifest(
                        WatchDownloadSourceSpec.DirectTicket(
                            baseUrl = "https://books.example.test",
                            bearerToken = "ticket-placeholder",
                            expiresAtEpochMs = 1_800_000_000_000L,
                            trackPaths = listOf("/api/v1/watch-downloads/files/10"),
                            coverPath = "/api/v1/watch-downloads/books/42/cover",
                        ),
                    ),
                ),
                WatchWireMessage.SendBookRequest(
                    transferId = "tx-2",
                    manifest = sampleManifest(
                        WatchDownloadSourceSpec.PhoneRelay(
                            host = "192.168.1.42",
                            port = 43210,
                            sessionToken = "relay-placeholder",
                            fallbackRfcomm = true,
                        ),
                    ),
                ),
                WatchWireMessage.CancelTransfer(transferId = "tx-1", bookId = "book-42"),
                WatchWireMessage.RemoveBook(profileId = "profile-1", bookId = "book-42"),
                WatchWireMessage.RequestInventory,
                WatchWireMessage.Ping(timestampMs = 12345L),
                WatchWireMessage.Pong(timestampMs = 12345L),
            ),
        )
    }

    @Test
    fun roundTripInventoryAndTransferProgressMessages() {
        assertRoundTrip(
            listOf(
                WatchWireMessage.InventoryReport(
                    books = listOf(
                        WatchStoredBook(
                            profileId = "profile-1",
                            bookId = "book-42",
                            title = "Dune",
                            authors = listOf("Frank Herbert"),
                            kind = WatchAudioKind.Audiobook,
                            totalBytes = 123_456_789L,
                            durationMs = 3_600_000L,
                            positionMs = 42_000L,
                            updatedAtEpochMs = 1_799_000_000_000L,
                        ),
                    ),
                    activeTransfers = listOf(
                        WatchTransferState(
                            transferId = "tx-2",
                            profileId = "profile-1",
                            bookId = "book-43",
                            title = "Dune Messiah",
                            bytesReceived = 10_000L,
                            totalBytes = 50_000L,
                            status = WatchTransferStatus.Downloading,
                        ),
                    ),
                    freeStorageBytes = 12_000_000_000L,
                    usedStorageBytes = 2_000_000_000L,
                ),
                WatchWireMessage.TransferProgress(
                    transferId = "tx-2",
                    bookId = "book-43",
                    bytesReceived = 25_000L,
                    totalBytes = 50_000L,
                    status = WatchTransferStatus.Downloading,
                ),
            ),
        )
    }

    @Test
    fun roundTripProgressAndRelayMessages() {
        assertRoundTrip(
            listOf(
                WatchWireMessage.ProgressBatch(
                    updates = listOf(
                        WatchProgressUpdate(
                            operationId = "op-1",
                            profileId = "profile-1",
                            bookId = "book-42",
                            trackIndex = 0,
                            trackPositionMs = 90_000L,
                            bookPositionMs = 90_000L,
                            recordedAtEpochMs = 1_799_000_010_000L,
                            finished = false,
                        ),
                    ),
                    sessions = listOf(
                        WatchListeningSession(
                            sessionId = "sess-1",
                            profileId = "profile-1",
                            bookId = "book-42",
                            startedAtEpochMs = 1_799_000_000_000L,
                            endedAtEpochMs = 1_799_000_048_000L,
                            durationMs = 48_000L,
                            startPositionMs = 42_000L,
                            endPositionMs = 90_000L,
                        ),
                    ),
                ),
                WatchWireMessage.ProgressAck(operationIds = listOf("op-1"), sessionIds = listOf("sess-1")),
                WatchWireMessage.RelayFileRequest(
                    transferId = "tx-2",
                    fileIndex = 0,
                    isCover = false,
                    offsetBytes = 65_536L,
                ),
                WatchWireMessage.RelayFileChunk(
                    transferId = "tx-2",
                    fileIndex = 0,
                    isCover = false,
                    offsetBytes = 65_536L,
                    dataBase64 = "SGVsbG8=",
                    eof = true,
                ),
            ),
        )
    }

    @Test
    fun rejectsZeroNegativeAndOversizedFrames() {
        val zero = Buffer().writeInt(0)
        assertFailsWith<WatchFrameException> { WatchFrameCodec.readFrame(zero) }

        val negative = Buffer().writeInt(-10)
        assertFailsWith<WatchFrameException> { WatchFrameCodec.readFrame(negative) }

        val oversized = Buffer().writeInt(WatchFrameCodec.MaxFrameBytes + 1)
        assertFailsWith<WatchFrameException> { WatchFrameCodec.readFrame(oversized) }
    }

    @Test
    fun rejectsTruncatedPayloadAndInvalidJson() {
        val truncatedHeader = Buffer().writeByte(0x00).writeByte(0x01)
        assertFailsWith<WatchFrameException> { WatchFrameCodec.readFrame(truncatedHeader) }

        val truncatedPayload = Buffer().writeInt(20).writeUtf8("short")
        assertFailsWith<WatchFrameException> { WatchFrameCodec.readFrame(truncatedPayload) }

        val invalidJsonBytes = "{not-valid-json".encodeToByteArray()
        val invalidJson = Buffer().writeInt(invalidJsonBytes.size).write(invalidJsonBytes)
        assertFailsWith<WatchFrameException> { WatchFrameCodec.readFrame(invalidJson) }
    }

    @Test
    fun rejectsMalformedUtf8Payload() {
        val prefix = """{"type":"remove_book","profileId":"p1","bookId":"b""".encodeToByteArray()
        val suffix = """"}""".encodeToByteArray()
        val payload = prefix + byteArrayOf(0x80.toByte()) + suffix
        val malformed = Buffer().writeInt(payload.size).write(payload)
        assertFailsWith<WatchFrameException> { WatchFrameCodec.readFrame(malformed) }
    }

    @Test
    fun redactsTokensInToString() {
        val direct = WatchDownloadSourceSpec.DirectTicket(
            baseUrl = "https://books.example.test",
            bearerToken = "secret-bearer-placeholder",
            expiresAtEpochMs = 1_800_000_000_000L,
            trackPaths = listOf("/track"),
        )
        val relay = WatchDownloadSourceSpec.PhoneRelay(
            host = "192.168.1.42",
            port = 43210,
            sessionToken = "secret-relay-placeholder",
        )
        assertEquals(false, direct.toString().contains("secret-bearer-placeholder"))
        assertEquals(true, direct.toString().contains("<redacted>"))
        assertEquals(false, relay.toString().contains("secret-relay-placeholder"))
        assertEquals(true, relay.toString().contains("<redacted>"))
    }
}
