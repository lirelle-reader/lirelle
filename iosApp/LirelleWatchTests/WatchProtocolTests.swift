import XCTest
@testable import LirelleWatch

final class WatchProtocolTests: XCTestCase {
    func testSendBookWatchConnectivityRoundTripsExactKotlinShape() throws {
        let kotlinJson = """
        {"type":"send_book","transferId":"tx-1","manifest":{"profileId":"profile-1","bookId":"book-42","title":"The Strange Case of Dr. Jekyll and Mr. Hyde","authors":["Robert Louis Stevenson"],"coverFilename":"cover.jpg","kind":"audiobook","tracks":[{"index":0,"filename":"track-000.m4b","mimeType":"audio/mp4","sizeBytes":2048,"durationMs":120000}],"chapters":[{"title":"Story of the Door","startMs":0,"endMs":120000}],"initialPositionMs":15000,"playbackSpeed":1.25,"skipBackSeconds":15,"skipForwardSeconds":30,"source":{"type":"watch_connectivity","transferId":"tx-1","trackCount":1,"hasCover":true}}}
        """
        let decoded = try WatchProtocolJson.decode(kotlinJson)
        guard case let .sendBook(transferId, manifest) = decoded else {
            return XCTFail("Expected sendBook message, got \(decoded)")
        }
        XCTAssertEqual(transferId, "tx-1")
        XCTAssertEqual(manifest.profileId, "profile-1")
        XCTAssertEqual(manifest.bookId, "book-42")
        XCTAssertEqual(manifest.kind, .audiobook)
        XCTAssertEqual(manifest.source, .watchConnectivity(transferId: "tx-1", trackCount: 1, hasCover: true))
        XCTAssertEqual(manifest.playbackSpeed, 1.25)

        let reencoded = try WatchProtocolJson.encode(decoded)
        let roundTrip = try WatchProtocolJson.decode(reencoded)
        XCTAssertEqual(roundTrip, decoded)
    }

    func testDirectTicketRoundTrip() throws {
        let kotlinJson = """
        {"type":"send_book","transferId":"tx-2","manifest":{"profileId":"p","bookId":"b","title":"Dune","authors":["Frank Herbert"],"coverFilename":null,"kind":"media_overlay","tracks":[{"index":0,"filename":"overlay-000.mp3","mimeType":"audio/mpeg","sizeBytes":1000,"durationMs":60000}],"chapters":[],"initialPositionMs":0,"playbackSpeed":1.0,"skipBackSeconds":15,"skipForwardSeconds":30,"source":{"type":"direct_ticket","baseUrl":"https://books.example.test","bearerToken":"ticket-placeholder","expiresAtEpochMs":1800000000000,"trackPaths":["/api/v1/watch-downloads/files/1"],"coverPath":null}}}
        """
        let decoded = try WatchProtocolJson.decode(kotlinJson)
        guard case let .sendBook(_, manifest) = decoded else {
            return XCTFail("Expected sendBook")
        }
        XCTAssertEqual(manifest.kind, .mediaOverlay)
        guard case let .directTicket(baseUrl, _, _, paths, coverPath) = manifest.source else {
            return XCTFail("Expected directTicket")
        }
        XCTAssertEqual(baseUrl, "https://books.example.test")
        XCTAssertEqual(paths, ["/api/v1/watch-downloads/files/1"])
        XCTAssertNil(coverPath)
    }

    func testProgressAckAndBatchRoundTrip() throws {
        let ackJson = """
        {"type":"progress_ack","operationIds":["op-1","op-2"],"sessionIds":["s-1"]}
        """
        let decoded = try WatchProtocolJson.decode(ackJson)
        XCTAssertEqual(decoded, .progressAck(operationIds: ["op-1", "op-2"], sessionIds: ["s-1"]))
    }
}
