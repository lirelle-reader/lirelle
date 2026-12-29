import XCTest
@testable import LirelleWatch

final class WatchTimelineTests: XCTestCase {
    private let mapper = WatchTimelineMapper(
        tracks: [
            WatchTrack(index: 0, filename: "t0.m4b", mimeType: "audio/mp4", sizeBytes: 100, durationMs: 60_000),
            WatchTrack(index: 1, filename: "t1.m4b", mimeType: "audio/mp4", sizeBytes: 100, durationMs: 90_000),
        ],
        chapters: [
            WatchChapter(title: "Ch 1", startMs: 0, endMs: 45_000),
            WatchChapter(title: "Ch 2", startMs: 45_000, endMs: 100_000),
            WatchChapter(title: "Ch 3", startMs: 100_000, endMs: 150_000),
        ]
    )

    func testLocateAndRoundTripAcrossTracks() {
        XCTAssertEqual(mapper.totalDurationMs, 150_000)
        let first = mapper.locate(bookPositionMs: 30_000)
        XCTAssertEqual(first.trackIndex, 0)
        XCTAssertEqual(first.trackPositionMs, 30_000)

        let second = mapper.locate(bookPositionMs: 75_000)
        XCTAssertEqual(second.trackIndex, 1)
        XCTAssertEqual(second.trackPositionMs, 15_000)
        XCTAssertEqual(mapper.bookPositionMs(trackIndex: 1, trackPositionMs: 15_000), 75_000)
    }

    func testChapterLookupAndSkipClamping() {
        XCTAssertEqual(mapper.chapterIndex(at: 0), 0)
        XCTAssertEqual(mapper.chapterIndex(at: 45_000), 1)
        XCTAssertEqual(mapper.chapterIndex(at: 149_000), 2)
        XCTAssertEqual(mapper.skipped(from: 5_000, deltaMs: -15_000), 0)
        XCTAssertEqual(mapper.skipped(from: 140_000, deltaMs: 30_000), 150_000)
    }
}
