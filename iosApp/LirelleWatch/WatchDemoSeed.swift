import Foundation

/// Public-domain demo records used solely by `-LIRELLE_WATCH_SCREENSHOT_DEMO` for App Store screenshots.
enum WatchDemoSeed {
    static let records: [WatchStoredRecord] = [
        WatchStoredRecord(
            manifest: WatchBookManifest(
                profileId: "demo",
                bookId: "jekyll-hyde",
                title: "The Strange Case of Dr. Jekyll and Mr. Hyde",
                authors: ["Robert Louis Stevenson"],
                kind: .mediaOverlay,
                tracks: [
                    WatchTrack(index: 0, filename: "ch1.mp3", mimeType: "audio/mpeg", sizeBytes: 18_500_000, durationMs: 8_420_000)
                ],
                chapters: [
                    WatchChapter(title: "Story of the Door", startMs: 0, endMs: 920_000),
                    WatchChapter(title: "Search for Mr. Hyde", startMs: 920_000, endMs: 2_140_000),
                    WatchChapter(title: "Dr. Jekyll Was Quite at Ease", startMs: 2_140_000, endMs: 2_980_000),
                    WatchChapter(title: "The Carew Murder Case", startMs: 2_980_000, endMs: 4_010_000),
                    WatchChapter(title: "Incident of the Letter", startMs: 4_010_000, endMs: 5_100_000)
                ],
                initialPositionMs: 1_410_000,
                playbackSpeed: 1.25,
                skipBackSeconds: 15,
                skipForwardSeconds: 30,
                source: .watchConnectivity(transferId: "demo-1", trackCount: 1, hasCover: false)
            ),
            positionMs: 1_410_000,
            updatedAtEpochMs: 1_798_500_000_000,
            totalBytes: 18_500_000
        ),
        WatchStoredRecord(
            manifest: WatchBookManifest(
                profileId: "demo",
                bookId: "alice-wonderland",
                title: "Alice's Adventures in Wonderland",
                authors: ["Lewis Carroll"],
                kind: .audiobook,
                tracks: [
                    WatchTrack(index: 0, filename: "alice.m4b", mimeType: "audio/mp4", sizeBytes: 42_000_000, durationMs: 10_800_000)
                ],
                chapters: [
                    WatchChapter(title: "Down the Rabbit-Hole", startMs: 0, endMs: 900_000),
                    WatchChapter(title: "The Pool of Tears", startMs: 900_000, endMs: 1_820_000)
                ],
                initialPositionMs: 3_240_000,
                playbackSpeed: 1.0,
                skipBackSeconds: 15,
                skipForwardSeconds: 30,
                source: .watchConnectivity(transferId: "demo-2", trackCount: 1, hasCover: false)
            ),
            positionMs: 3_240_000,
            updatedAtEpochMs: 1_798_400_000_000,
            totalBytes: 42_000_000
        )
    ]
}
