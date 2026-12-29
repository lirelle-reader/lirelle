import XCTest
@testable import LirelleWatch

final class WatchSleepTimerTests: XCTestCase {
    func testDurationCountdown() {
        var timer = WatchSleepTimerState()
        timer.startMinutes(10, nowEpochMs: 1_000)
        XCTAssertTrue(timer.isActive)
        XCTAssertEqual(timer.remainingSeconds(nowEpochMs: 61_000), 540)
        XCTAssertFalse(timer.shouldPause(nowEpochMs: 599_999, bookPositionMs: 0))
        XCTAssertTrue(timer.shouldPause(nowEpochMs: 601_000, bookPositionMs: 0))
    }

    func testEndOfChapterTrigger() {
        var timer = WatchSleepTimerState()
        timer.startEndOfChapter(currentChapterEndMs: 120_000)
        XCTAssertTrue(timer.isActive)
        XCTAssertFalse(timer.shouldPause(nowEpochMs: 9_999_999, bookPositionMs: 119_999))
        XCTAssertTrue(timer.shouldPause(nowEpochMs: 9_999_999, bookPositionMs: 120_000))
        timer.turnOff()
        XCTAssertFalse(timer.isActive)
    }
}
