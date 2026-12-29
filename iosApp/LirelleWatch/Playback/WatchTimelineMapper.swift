import Foundation

/// Pure multi-track timeline math mapping global book milliseconds ↔ `(trackIndex, trackPositionMs)`
/// and resolving chapters & skip boundaries.
struct WatchTimelineMapper {
    let tracks: [WatchTrack]
    let chapters: [WatchChapter]

    var totalDurationMs: Int64 {
        let trackSum = tracks.reduce(Int64(0)) { $0 + max(0, $1.durationMs) }
        if trackSum > 0 { return trackSum }
        return chapters.map(\.endMs).max() ?? 0
    }

    func locate(bookPositionMs: Int64) -> (trackIndex: Int, trackPositionMs: Int64) {
        guard !tracks.isEmpty else { return (0, max(0, bookPositionMs)) }
        let clamped = clamp(bookPositionMs)
        var offset: Int64 = 0
        for track in tracks {
            let duration = max(0, track.durationMs)
            if duration == 0 || clamped < offset + duration || track.index == tracks.last?.index {
                return (track.index, max(0, clamped - offset))
            }
            offset += duration
        }
        let last = tracks[tracks.count - 1]
        return (last.index, max(0, clamped - offset))
    }

    func bookPositionMs(trackIndex: Int, trackPositionMs: Int64) -> Int64 {
        var offset: Int64 = 0
        for track in tracks {
            if track.index == trackIndex {
                return clamp(offset + max(0, trackPositionMs))
            }
            offset += max(0, track.durationMs)
        }
        return clamp(trackPositionMs)
    }

    func chapterIndex(at bookPositionMs: Int64) -> Int? {
        guard !chapters.isEmpty else { return nil }
        let pos = max(0, bookPositionMs)
        if let idx = chapters.lastIndex(where: { pos >= $0.startMs }) {
            return idx
        }
        return 0
    }

    func chapter(at bookPositionMs: Int64) -> WatchChapter? {
        guard let idx = chapterIndex(at: bookPositionMs) else { return nil }
        return chapters[idx]
    }

    func skipped(from bookPositionMs: Int64, deltaMs: Int64) -> Int64 {
        clamp(bookPositionMs + deltaMs)
    }

    private func clamp(_ ms: Int64) -> Int64 {
        let total = totalDurationMs
        if total > 0 {
            return min(max(0, ms), total)
        }
        return max(0, ms)
    }
}
