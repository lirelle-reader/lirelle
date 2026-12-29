import Foundation

enum WatchSleepTimerMode: Equatable {
    case off
    case duration(minutes: Int)
    case endOfChapter
}

/// Pure sleep timer state machine supporting minute countdowns and end-of-chapter stopping.
struct WatchSleepTimerState: Equatable {
    private(set) var mode: WatchSleepTimerMode = .off
    private(set) var endsAtEpochMs: Int64?
    private(set) var targetChapterEndMs: Int64?

    var isActive: Bool { mode != .off }

    mutating func turnOff() {
        mode = .off
        endsAtEpochMs = nil
        targetChapterEndMs = nil
    }

    mutating func startMinutes(_ minutes: Int, nowEpochMs: Int64) {
        let safeMinutes = max(1, minutes)
        mode = .duration(minutes: safeMinutes)
        endsAtEpochMs = nowEpochMs + Int64(safeMinutes) * 60_000
        targetChapterEndMs = nil
    }

    mutating func startEndOfChapter(currentChapterEndMs: Int64?) {
        guard let end = currentChapterEndMs, end > 0 else {
            turnOff()
            return
        }
        mode = .endOfChapter
        endsAtEpochMs = nil
        targetChapterEndMs = end
    }

    func shouldPause(nowEpochMs: Int64, bookPositionMs: Int64) -> Bool {
        switch mode {
        case .off:
            return false
        case .duration:
            guard let endsAtEpochMs else { return false }
            return nowEpochMs >= endsAtEpochMs
        case .endOfChapter:
            guard let targetChapterEndMs else { return false }
            return bookPositionMs >= targetChapterEndMs
        }
    }

    func remainingSeconds(nowEpochMs: Int64) -> Int? {
        guard let endsAtEpochMs else { return nil }
        return max(0, Int((endsAtEpochMs - nowEpochMs) / 1000))
    }
}
