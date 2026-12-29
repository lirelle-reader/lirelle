import XCTest
@testable import LirelleWatch

final class WatchStorageAndOutboxTests: XCTestCase {
    func testLibraryPromoteUpdateAndRemove() throws {
        let tempRoot = FileManager.default.temporaryDirectory
            .appendingPathComponent("lirelle-watch-test-\(UUID().uuidString)", isDirectory: true)
        defer { try? FileManager.default.removeItem(at: tempRoot) }

        let store = WatchLibraryStore(rootURL: tempRoot)
        let staging = store.stagingDirectory(transferId: "tx-1")
        try FileManager.default.createDirectory(at: staging, withIntermediateDirectories: true)
        try Data("audio-bytes".utf8).write(to: staging.appendingPathComponent("track-000.m4b"))

        let manifest = WatchBookManifest(
            profileId: "p1",
            bookId: "b1",
            title: "Book 1",
            authors: ["Author"],
            kind: .audiobook,
            tracks: [WatchTrack(index: 0, filename: "track-000.m4b", mimeType: "audio/mp4", sizeBytes: 11, durationMs: 60_000)],
            source: .watchConnectivity(transferId: "tx-1", trackCount: 1, hasCover: false)
        )
        try store.promoteStagedBook(transferId: "tx-1", manifest: manifest)
        XCTAssertEqual(store.records.count, 1)
        XCTAssertNotNil(store.trackURL(for: manifest, trackIndex: 0))

        store.updatePosition(profileId: "p1", bookId: "b1", positionMs: 12_345)
        let reloaded = WatchLibraryStore(rootURL: tempRoot)
        XCTAssertEqual(reloaded.record(profileId: "p1", bookId: "b1")?.positionMs, 12_345)

        reloaded.removeBook(profileId: "p1", bookId: "b1")
        XCTAssertTrue(reloaded.records.isEmpty)
    }

    func testOutboxDeduplicatesAndPrunesOnAck() {
        let tempFile = FileManager.default.temporaryDirectory
            .appendingPathComponent("lirelle-outbox-\(UUID().uuidString).json")
        defer { try? FileManager.default.removeItem(at: tempFile) }

        let outbox = WatchProgressOutbox(fileURL: tempFile)
        outbox.enqueue(update: WatchProgressUpdate(
            operationId: "op-1", profileId: "p1", bookId: "b1",
            trackIndex: 0, trackPositionMs: 1000, bookPositionMs: 1000, recordedAtEpochMs: 10
        ))
        outbox.enqueue(update: WatchProgressUpdate(
            operationId: "op-2", profileId: "p1", bookId: "b1",
            trackIndex: 0, trackPositionMs: 5000, bookPositionMs: 5000, recordedAtEpochMs: 20
        ))
        outbox.enqueue(session: WatchListeningSession(
            sessionId: "sess-1", profileId: "p1", bookId: "b1",
            startedAtEpochMs: 1000, endedAtEpochMs: 11_000, durationMs: 10_000,
            startPositionMs: 0, endPositionMs: 10_000
        ))
        XCTAssertEqual(outbox.snapshot().updates.map(\.operationId), ["op-2"])
        XCTAssertEqual(outbox.snapshot().sessions.map(\.sessionId), ["sess-1"])

        outbox.acknowledge(operationIds: ["op-2"], sessionIds: ["sess-1"])
        XCTAssertTrue(outbox.isEmpty)
    }
}
