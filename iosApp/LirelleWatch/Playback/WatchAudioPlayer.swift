import AVFoundation
import Foundation
import MediaPlayer
import UIKit

/// Standalone watchOS audiobook/read-along player backed by `AVPlayer`, `.longFormAudio` audio session,
/// `MPNowPlayingInfoCenter`, and `MPRemoteCommandCenter`.
final class WatchAudioPlayer: ObservableObject {
    static let speedOptions: [Float] = [0.5, 0.75, 1.0, 1.25, 1.5, 1.75, 2.0, 2.5, 3.0]
    static let sleepMinuteOptions: [Int] = [5, 10, 15, 30, 45, 60]

    @Published private(set) var currentManifest: WatchBookManifest?
    @Published private(set) var isPlaying = false
    @Published private(set) var positionMs: Int64 = 0
    @Published private(set) var durationMs: Int64 = 0
    @Published private(set) var currentTrackIndex = 0
    @Published private(set) var currentChapterIndex: Int?
    @Published private(set) var playbackRate: Float = 1.0
    @Published private(set) var sleepTimer = WatchSleepTimerState()
    @Published private(set) var loadError: String?
    @Published var volumeLevel: Double = 0.7 {
        didSet {
            let clamped = min(max(volumeLevel, 0.0), 1.0)
            if abs(clamped - volumeLevel) > 0.0001 {
                volumeLevel = clamped
            }
            player.volume = Float(clamped)
        }
    }

    private let store: WatchLibraryStore
    private let outbox: WatchProgressOutbox
    private let connectivity: WatchConnectivityClient
    private let player = AVPlayer()
    private var mapper = WatchTimelineMapper(tracks: [], chapters: [])
    private var timeObserver: Any?
    private var endObserver: NSObjectProtocol?
    private var timeControlObserver: NSKeyValueObservation?
    private var itemStatusObserver: NSKeyValueObservation?
    private var interruptionObserver: NSObjectProtocol?
    private var routeChangeObserver: NSObjectProtocol?
    private var activationRequestId: UInt64 = 0
    private var lastSnapshotEpochMs: Int64 = 0
    private var sessionStartEpochMs: Int64?
    private var sessionStartPositionMs: Int64 = 0

    init(
        store: WatchLibraryStore,
        outbox: WatchProgressOutbox,
        connectivity: WatchConnectivityClient
    ) {
        self.store = store
        self.outbox = outbox
        self.connectivity = connectivity
        player.volume = Float(volumeLevel)
        installTimeObserver()
        installStateObservers()
        installRemoteCommands()
    }

    deinit {
        if let timeObserver { player.removeTimeObserver(timeObserver) }
        if let endObserver { NotificationCenter.default.removeObserver(endObserver) }
        timeControlObserver?.invalidate()
        itemStatusObserver?.invalidate()
        if let interruptionObserver { NotificationCenter.default.removeObserver(interruptionObserver) }
        if let routeChangeObserver { NotificationCenter.default.removeObserver(routeChangeObserver) }
    }

    func open(record: WatchStoredRecord, autoPlay: Bool = true) {
        loadError = nil
        let isSameBook = currentManifest?.id == record.manifest.id
        if isSameBook {
            if autoPlay && !isPlaying { resume() }
            return
        }
        if currentManifest != nil {
            pause()
            if sleepTimer.mode == .endOfChapter {
                sleepTimer.turnOff()
            }
        }
        currentManifest = record.manifest
        mapper = WatchTimelineMapper(tracks: record.manifest.tracks, chapters: record.manifest.chapters)
        durationMs = mapper.totalDurationMs
        playbackRate = record.manifest.playbackSpeed > 0 ? record.manifest.playbackSpeed : 1.0
        let target = mapper.locate(bookPositionMs: record.positionMs)
        positionMs = record.positionMs
        currentChapterIndex = mapper.chapterIndex(at: record.positionMs)
        loadTrack(index: target.trackIndex, offsetMs: target.trackPositionMs, autoPlay: autoPlay)
    }

    func unload() {
        if currentManifest != nil {
            pause()
        }
        activationRequestId &+= 1
        itemStatusObserver?.invalidate()
        itemStatusObserver = nil
        if let endObserver {
            NotificationCenter.default.removeObserver(endObserver)
            self.endObserver = nil
        }
        player.replaceCurrentItem(with: nil)
        currentManifest = nil
        mapper = WatchTimelineMapper(tracks: [], chapters: [])
        isPlaying = false
        positionMs = 0
        durationMs = 0
        currentTrackIndex = 0
        currentChapterIndex = nil
        loadError = nil
        sleepTimer.turnOff()
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
    }

    /// Seeds read-only display state for automated App Store screenshots.
    func seedDemoDisplay(record: WatchStoredRecord) {
        currentManifest = record.manifest
        mapper = WatchTimelineMapper(tracks: record.manifest.tracks, chapters: record.manifest.chapters)
        durationMs = mapper.totalDurationMs
        positionMs = record.positionMs
        currentChapterIndex = mapper.chapterIndex(at: record.positionMs)
        playbackRate = record.manifest.playbackSpeed
        isPlaying = true
    }

    func togglePlayPause() {
        if isPlaying {
            pause()
        } else {
            resume()
        }
    }

    func resume() {
        guard currentManifest != nil else { return }
        loadError = nil
        activationRequestId &+= 1
        let requestId = activationRequestId
        let session = AVAudioSession.sharedInstance()
        do {
            try session.setCategory(.playback, mode: .default, policy: .longFormAudio, options: [])
        } catch {
            isPlaying = false
            loadError = NSLocalizedString("player_error_audio_output", comment: "")
            updateNowPlaying()
            return
        }
        session.activate(options: []) { [weak self] activated, error in
            DispatchQueue.main.async {
                guard let self, self.activationRequestId == requestId, self.currentManifest != nil else { return }
                guard activated, error == nil else {
                    self.isPlaying = false
                    self.loadError = NSLocalizedString("player_error_audio_output", comment: "")
                    self.updateNowPlaying()
                    return
                }
                self.player.playImmediately(atRate: self.playbackRate)
                self.isPlaying = true
                if self.sessionStartEpochMs == nil {
                    self.sessionStartEpochMs = self.nowEpochMs()
                    self.sessionStartPositionMs = self.positionMs
                }
                self.updateNowPlaying()
            }
        }
    }

    func pause() {
        activationRequestId &+= 1
        player.pause()
        isPlaying = false
        recordProgressSnapshot(finished: false, flush: true)
        finishListeningSession()
        updateNowPlaying()
    }

    func skipBack() {
        let seconds = currentManifest?.skipBackSeconds ?? 15
        seek(toBookMs: mapper.skipped(from: positionMs, deltaMs: -Int64(seconds) * 1000))
    }

    func skipForward() {
        let seconds = currentManifest?.skipForwardSeconds ?? 30
        seek(toBookMs: mapper.skipped(from: positionMs, deltaMs: Int64(seconds) * 1000))
    }

    func seek(toBookMs targetMs: Int64) {
        guard currentManifest != nil else { return }
        let target = mapper.locate(bookPositionMs: targetMs)
        positionMs = targetMs
        currentChapterIndex = mapper.chapterIndex(at: targetMs)
        if target.trackIndex != currentTrackIndex {
            loadTrack(
                index: target.trackIndex,
                offsetMs: target.trackPositionMs,
                autoPlay: isPlaying,
                persistAfterLoad: true
            )
        } else {
            let cmTime = CMTime(seconds: Double(target.trackPositionMs) / 1000.0, preferredTimescale: 600)
            player.seek(to: cmTime)
            recordProgressSnapshot(finished: false, flush: true)
            updateNowPlaying()
        }
    }

    func jumpToChapter(_ chapter: WatchChapter) {
        seek(toBookMs: chapter.startMs)
    }

    func setSpeed(_ speed: Float) {
        playbackRate = min(max(speed, 0.5), 3.0)
        if isPlaying {
            player.rate = playbackRate
        }
        updateNowPlaying()
    }

    func setSleepTimer(_ mode: WatchSleepTimerMode) {
        switch mode {
        case .off:
            sleepTimer.turnOff()
        case let .duration(minutes):
            sleepTimer.startMinutes(minutes, nowEpochMs: nowEpochMs())
        case .endOfChapter:
            let chapterEnd = currentChapterIndex.flatMap { idx in
                currentManifest?.chapters.indices.contains(idx) == true
                    ? currentManifest?.chapters[idx].endMs
                    : nil
            }
            sleepTimer.startEndOfChapter(currentChapterEndMs: chapterEnd)
        }
    }

    func flushOutbox() {
        let snapshot = outbox.snapshot()
        guard !snapshot.updates.isEmpty || !snapshot.sessions.isEmpty else { return }
        connectivity.send(
            .progressBatch(updates: snapshot.updates, sessions: snapshot.sessions),
            highPriority: true
        )
    }

    private func loadTrack(
        index: Int,
        offsetMs: Int64,
        autoPlay: Bool,
        persistAfterLoad: Bool = false
    ) {
        guard let manifest = currentManifest else { return }
        guard let fileURL = store.trackURL(for: manifest, trackIndex: index) else {
            loadError = NSLocalizedString("player_error_load", comment: "")
            return
        }
        activationRequestId &+= 1
        let requestId = activationRequestId
        currentTrackIndex = index
        if let endObserver {
            NotificationCenter.default.removeObserver(endObserver)
        }
        itemStatusObserver?.invalidate()
        let item = AVPlayerItem(url: fileURL)
        itemStatusObserver = item.observe(\.status, options: [.new]) { [weak self] observedItem, _ in
            guard observedItem.status == .failed else { return }
            DispatchQueue.main.async {
                guard let self else { return }
                self.isPlaying = false
                self.loadError = observedItem.error?.localizedDescription
                    ?? NSLocalizedString("player_error_load", comment: "")
                self.updateNowPlaying()
            }
        }
        player.replaceCurrentItem(with: item)
        endObserver = NotificationCenter.default.addObserver(
            forName: .AVPlayerItemDidPlayToEndTime,
            object: item,
            queue: .main
        ) { [weak self] _ in
            self?.handleTrackEnded()
        }
        if offsetMs > 0 {
            let cmTime = CMTime(seconds: Double(offsetMs) / 1000.0, preferredTimescale: 600)
            player.seek(to: cmTime) { [weak self] finished in
                DispatchQueue.main.async {
                    guard let self else { return }
                    if finished && persistAfterLoad {
                        self.recordProgressSnapshot(finished: false, flush: true)
                    }
                    if autoPlay && self.activationRequestId == requestId {
                        self.resume()
                    } else {
                        self.updateNowPlaying()
                    }
                }
            }
        } else {
            if persistAfterLoad {
                recordProgressSnapshot(finished: false, flush: true)
            }
            if autoPlay {
                resume()
            } else {
                updateNowPlaying()
            }
        }
    }

    private func handleTrackEnded() {
        guard let manifest = currentManifest else { return }
        if let nextTrack = manifest.tracks.first(where: { $0.index == currentTrackIndex + 1 }) {
            loadTrack(index: nextTrack.index, offsetMs: 0, autoPlay: true)
            recordProgressSnapshot(finished: false, flush: true)
        } else {
            isPlaying = false
            positionMs = durationMs
            recordProgressSnapshot(finished: true, flush: true)
            finishListeningSession()
            updateNowPlaying()
        }
    }

    private func installTimeObserver() {
        let interval = CMTime(seconds: 1.0, preferredTimescale: 600)
        timeObserver = player.addPeriodicTimeObserver(forInterval: interval, queue: .main) { [weak self] time in
            guard let self, self.currentManifest != nil else { return }
            let trackMs = max(0, Int64(time.seconds.isFinite ? time.seconds * 1000.0 : 0))
            let globalMs = self.mapper.bookPositionMs(trackIndex: self.currentTrackIndex, trackPositionMs: trackMs)
            self.positionMs = globalMs
            self.currentChapterIndex = self.mapper.chapterIndex(at: globalMs)

            let now = self.nowEpochMs()
            if self.isPlaying && self.sleepTimer.shouldPause(nowEpochMs: now, bookPositionMs: globalMs) {
                self.sleepTimer.turnOff()
                self.pause()
                return
            }
            if self.isPlaying && now - self.lastSnapshotEpochMs >= 30_000 {
                self.recordProgressSnapshot(finished: false, flush: true)
            }
            self.updateNowPlaying()
        }
    }

    private func recordProgressSnapshot(finished: Bool, flush: Bool) {
        guard let manifest = currentManifest else { return }
        let now = nowEpochMs()
        lastSnapshotEpochMs = now
        let trackPos = mapper.locate(bookPositionMs: positionMs)
        store.updatePosition(profileId: manifest.profileId, bookId: manifest.bookId, positionMs: positionMs)
        let update = WatchProgressUpdate(
            operationId: UUID().uuidString,
            profileId: manifest.profileId,
            bookId: manifest.bookId,
            trackIndex: trackPos.trackIndex,
            trackPositionMs: trackPos.trackPositionMs,
            bookPositionMs: positionMs,
            recordedAtEpochMs: now,
            finished: finished
        )
        outbox.enqueue(update: update)
        if flush { flushOutbox() }
    }

    private func finishListeningSession() {
        guard let manifest = currentManifest, let startedAt = sessionStartEpochMs else { return }
        sessionStartEpochMs = nil
        let endedAt = nowEpochMs()
        let elapsed = endedAt - startedAt
        guard elapsed >= 5_000 else { return }
        let session = WatchListeningSession(
            sessionId: UUID().uuidString,
            profileId: manifest.profileId,
            bookId: manifest.bookId,
            startedAtEpochMs: startedAt,
            endedAtEpochMs: endedAt,
            durationMs: elapsed,
            startPositionMs: sessionStartPositionMs,
            endPositionMs: positionMs
        )
        outbox.enqueue(session: session)
        flushOutbox()
    }

    private func installStateObservers() {
        timeControlObserver = player.observe(\.timeControlStatus, options: [.new]) { [weak self] observedPlayer, _ in
            DispatchQueue.main.async {
                guard let self else { return }
                switch observedPlayer.timeControlStatus {
                case .playing:
                    self.isPlaying = true
                    self.loadError = nil
                case .paused:
                    if self.isPlaying {
                        self.isPlaying = false
                        self.recordProgressSnapshot(finished: false, flush: true)
                        self.finishListeningSession()
                        self.updateNowPlaying()
                    }
                case .waitingToPlayAtSpecifiedRate:
                    break
                @unknown default:
                    break
                }
            }
        }
        let center = NotificationCenter.default
        interruptionObserver = center.addObserver(
            forName: AVAudioSession.interruptionNotification,
            object: AVAudioSession.sharedInstance(),
            queue: .main
        ) { [weak self] notification in
            guard let self,
                  let userInfo = notification.userInfo,
                  let rawType = userInfo[AVAudioSessionInterruptionTypeKey] as? UInt,
                  let type = AVAudioSession.InterruptionType(rawValue: rawType) else { return }
            switch type {
            case .began:
                self.pause()
            case .ended:
                let rawOptions = userInfo[AVAudioSessionInterruptionOptionKey] as? UInt ?? 0
                if AVAudioSession.InterruptionOptions(rawValue: rawOptions).contains(.shouldResume) {
                    self.resume()
                }
            @unknown default:
                break
            }
        }
        routeChangeObserver = center.addObserver(
            forName: AVAudioSession.routeChangeNotification,
            object: AVAudioSession.sharedInstance(),
            queue: .main
        ) { [weak self] notification in
            guard let self,
                  let userInfo = notification.userInfo,
                  let rawReason = userInfo[AVAudioSessionRouteChangeReasonKey] as? UInt,
                  let reason = AVAudioSession.RouteChangeReason(rawValue: rawReason) else { return }
            if reason == .oldDeviceUnavailable {
                self.pause()
            }
        }
    }

    private func installRemoteCommands() {
        let center = MPRemoteCommandCenter.shared()
        center.playCommand.addTarget { [weak self] _ in
            self?.resume()
            return .success
        }
        center.pauseCommand.addTarget { [weak self] _ in
            self?.pause()
            return .success
        }
        center.togglePlayPauseCommand.addTarget { [weak self] _ in
            self?.togglePlayPause()
            return .success
        }
        center.skipBackwardCommand.addTarget { [weak self] _ in
            self?.skipBack()
            return .success
        }
        center.skipForwardCommand.addTarget { [weak self] _ in
            self?.skipForward()
            return .success
        }
        center.changePlaybackPositionCommand.addTarget { [weak self] event in
            guard let self, let posEvent = event as? MPChangePlaybackPositionCommandEvent else {
                return .commandFailed
            }
            self.seek(toBookMs: Int64(posEvent.positionTime * 1000.0))
            return .success
        }
    }

    private func updateNowPlaying() {
        guard let manifest = currentManifest else { return }
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: manifest.title,
            MPMediaItemPropertyArtist: manifest.authors.joined(separator: ", "),
            MPMediaItemPropertyPlaybackDuration: Double(durationMs) / 1000.0,
            MPNowPlayingInfoPropertyElapsedPlaybackTime: Double(positionMs) / 1000.0,
            MPNowPlayingInfoPropertyPlaybackRate: isPlaying ? Double(playbackRate) : 0.0,
        ]
        if let idx = currentChapterIndex, manifest.chapters.indices.contains(idx) {
            info[MPMediaItemPropertyAlbumTitle] = manifest.chapters[idx].title
        }
        if let coverURL = store.coverURL(for: manifest), let image = UIImage(contentsOfFile: coverURL.path) {
            info[MPMediaItemPropertyArtwork] = MPMediaItemArtwork(boundsSize: image.size) { _ in image }
        }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
    }

    private func nowEpochMs() -> Int64 {
        Int64(Date().timeIntervalSince1970 * 1000)
    }
}
