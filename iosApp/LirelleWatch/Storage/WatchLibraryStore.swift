import AVFoundation
import Foundation

struct WatchStoredRecord: Codable, Equatable, Identifiable {
    let manifest: WatchBookManifest
    var positionMs: Int64
    var updatedAtEpochMs: Int64
    var totalBytes: Int64

    var id: String { manifest.id }

    var durationMs: Int64 {
        let trackSum = manifest.tracks.reduce(Int64(0)) { $0 + max(0, $1.durationMs) }
        if trackSum > 0 { return trackSum }
        return manifest.chapters.map(\.endMs).max() ?? 0
    }

    func toSummary() -> WatchStoredBook {
        WatchStoredBook(
            profileId: manifest.profileId,
            bookId: manifest.bookId,
            title: manifest.title,
            authors: manifest.authors,
            kind: manifest.kind,
            totalBytes: totalBytes,
            durationMs: durationMs,
            positionMs: positionMs,
            updatedAtEpochMs: updatedAtEpochMs
        )
    }
}

/// Persists downloaded watch books, covers, and playback positions atomically under Application Support.
final class WatchLibraryStore: ObservableObject {
    @Published private(set) var records: [WatchStoredRecord] = []

    let rootURL: URL
    private let fileManager: FileManager
    private let indexURL: URL
    private let ioQueue = DispatchQueue(label: "app.tfdn.lirelle.watch.store")
    private var hasUnsavedIndex = false

    init(rootURL: URL? = nil, fileManager: FileManager = .default) {
        self.fileManager = fileManager
        if let rootURL {
            self.rootURL = rootURL
        } else {
            let base = fileManager.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
                ?? fileManager.temporaryDirectory
            self.rootURL = base.appendingPathComponent("LirelleWatch", isDirectory: true)
        }
        self.indexURL = self.rootURL.appendingPathComponent("library.json")
        try? fileManager.createDirectory(at: booksRootURL, withIntermediateDirectories: true)
        try? fileManager.createDirectory(at: stagingRootURL, withIntermediateDirectories: true)
        recoverInterruptedReplacements()
        self.records = loadIndexFromDisk()
    }

    var booksRootURL: URL {
        rootURL.appendingPathComponent("books", isDirectory: true)
    }

    var stagingRootURL: URL {
        rootURL.appendingPathComponent("staging", isDirectory: true)
    }

    var summaries: [WatchStoredBook] {
        if hasUnsavedIndex {
            persistIndexBestEffort()
        }
        return records
            .sorted { $0.updatedAtEpochMs > $1.updatedAtEpochMs }
            .map { $0.toSummary() }
    }

    func bookDirectory(profileId: String, bookId: String) -> URL {
        booksRootURL
            .appendingPathComponent(sanitizePathComponent(profileId), isDirectory: true)
            .appendingPathComponent(sanitizePathComponent(bookId), isDirectory: true)
    }

    func stagingDirectory(transferId: String) -> URL {
        stagingRootURL.appendingPathComponent(sanitizePathComponent(transferId), isDirectory: true)
    }

    func trackURL(for manifest: WatchBookManifest, trackIndex: Int) -> URL? {
        guard let track = manifest.tracks.first(where: { $0.index == trackIndex }) else { return nil }
        let url = bookDirectory(profileId: manifest.profileId, bookId: manifest.bookId)
            .appendingPathComponent(track.filename)
        return fileManager.fileExists(atPath: url.path) ? url : nil
    }

    func coverURL(for manifest: WatchBookManifest) -> URL? {
        guard let name = manifest.coverFilename else { return nil }
        let url = bookDirectory(profileId: manifest.profileId, bookId: manifest.bookId)
            .appendingPathComponent(name)
        return fileManager.fileExists(atPath: url.path) ? url : nil
    }

    func record(profileId: String, bookId: String) -> WatchStoredRecord? {
        records.first { $0.manifest.profileId == profileId && $0.manifest.bookId == bookId }
    }

    func promoteStagedBook(transferId: String, manifest: WatchBookManifest) throws {
        let stagingDir = stagingDirectory(transferId: transferId)
        let targetDir = bookDirectory(profileId: manifest.profileId, bookId: manifest.bookId)
        try fileManager.createDirectory(at: targetDir.deletingLastPathComponent(), withIntermediateDirectories: true)

        let enrichedManifest = resolveMissingTrackDurations(in: manifest, directory: stagingDir)
        let manifestData = try WatchProtocolJson.encoder.encode(enrichedManifest)

        let backupDir: URL?
        if fileManager.fileExists(atPath: targetDir.path) {
            let candidate = targetDir.deletingLastPathComponent()
                .appendingPathComponent(".backup-\(UUID().uuidString)", isDirectory: true)
            try fileManager.moveItem(at: targetDir, to: candidate)
            backupDir = candidate
        } else {
            backupDir = nil
        }

        let previousRecords = records
        do {
            try fileManager.moveItem(at: stagingDir, to: targetDir)
            try manifestData.write(to: targetDir.appendingPathComponent("manifest.json"), options: .atomic)
            let bytes = directorySize(targetDir)
            let record = WatchStoredRecord(
                manifest: enrichedManifest,
                positionMs: enrichedManifest.initialPositionMs,
                updatedAtEpochMs: Int64(Date().timeIntervalSince1970 * 1000),
                totalBytes: bytes
            )
            try upsertRecord(record)
            if let backupDir {
                try? fileManager.removeItem(at: backupDir)
            }
        } catch {
            records = previousRecords
            if fileManager.fileExists(atPath: targetDir.path) {
                if !fileManager.fileExists(atPath: stagingDir.path) {
                    try? fileManager.moveItem(at: targetDir, to: stagingDir)
                } else {
                    try? fileManager.removeItem(at: targetDir)
                }
            }
            if let backupDir, fileManager.fileExists(atPath: backupDir.path) {
                try? fileManager.moveItem(at: backupDir, to: targetDir)
            }
            throw error
        }
    }

    private func resolveMissingTrackDurations(in manifest: WatchBookManifest, directory: URL) -> WatchBookManifest {
        guard manifest.tracks.contains(where: { $0.durationMs <= 0 }) else { return manifest }
        let updatedTracks = manifest.tracks.map { track -> WatchTrack in
            guard track.durationMs <= 0 else { return track }
            let url = directory.appendingPathComponent(track.filename)
            guard fileManager.fileExists(atPath: url.path) else { return track }
            let asset = AVURLAsset(url: url)
            let seconds = CMTimeGetSeconds(asset.duration)
            guard seconds.isFinite && seconds > 0 else { return track }
            return WatchTrack(
                index: track.index,
                filename: track.filename,
                mimeType: track.mimeType,
                sizeBytes: track.sizeBytes,
                durationMs: Int64(seconds * 1000.0)
            )
        }
        return WatchBookManifest(
            profileId: manifest.profileId,
            bookId: manifest.bookId,
            title: manifest.title,
            authors: manifest.authors,
            coverFilename: manifest.coverFilename,
            kind: manifest.kind,
            tracks: updatedTracks,
            chapters: manifest.chapters,
            initialPositionMs: manifest.initialPositionMs,
            playbackSpeed: manifest.playbackSpeed,
            skipBackSeconds: manifest.skipBackSeconds,
            skipForwardSeconds: manifest.skipForwardSeconds,
            source: manifest.source
        )
    }

    func seedDemoRecords(_ demoRecords: [WatchStoredRecord]) {
        records = demoRecords
    }

    func updatePosition(profileId: String, bookId: String, positionMs: Int64) {
        guard let idx = records.firstIndex(where: {
            $0.manifest.profileId == profileId && $0.manifest.bookId == bookId
        }) else { return }
        records[idx].positionMs = max(0, positionMs)
        records[idx].updatedAtEpochMs = Int64(Date().timeIntervalSince1970 * 1000)
        persistIndexBestEffort()
    }

    func removeBook(profileId: String, bookId: String) {
        let dir = bookDirectory(profileId: profileId, bookId: bookId)
        try? fileManager.removeItem(at: dir)
        records.removeAll { $0.manifest.profileId == profileId && $0.manifest.bookId == bookId }
        persistIndexBestEffort()
    }

    func removeAll() {
        try? fileManager.removeItem(at: booksRootURL)
        try? fileManager.createDirectory(at: booksRootURL, withIntermediateDirectories: true)
        records.removeAll()
        persistIndexBestEffort()
    }

    func cleanupStaging(transferId: String) {
        let dir = stagingDirectory(transferId: transferId)
        try? fileManager.removeItem(at: dir)
    }

    func usedStorageBytes() -> Int64 {
        directorySize(booksRootURL)
    }

    func freeStorageBytes() -> Int64 {
        if let attrs = try? fileManager.attributesOfFileSystem(forPath: rootURL.path),
           let free = attrs[.systemFreeSize] as? NSNumber {
            return max(0, free.int64Value)
        }
        let values = try? rootURL.resourceValues(forKeys: [.volumeAvailableCapacityKey])
        return Int64(max(0, values?.volumeAvailableCapacity ?? 0))
    }

    private func upsertRecord(_ record: WatchStoredRecord) throws {
        records.removeAll { $0.id == record.id }
        records.append(record)
        try persistIndex()
    }

    private func loadIndexFromDisk() -> [WatchStoredRecord] {
        guard let data = try? Data(contentsOf: indexURL),
              let decoded = try? WatchProtocolJson.decoder.decode([WatchStoredRecord].self, from: data) else {
            return []
        }
        return decoded
    }

    private func recoverInterruptedReplacements() {
        guard let profileDirs = try? fileManager.contentsOfDirectory(
            at: booksRootURL,
            includingPropertiesForKeys: [.isDirectoryKey],
            options: []
        ) else { return }
        for profileDir in profileDirs {
            guard let entries = try? fileManager.contentsOfDirectory(
                at: profileDir,
                includingPropertiesForKeys: [.isDirectoryKey],
                options: []
            ) else { continue }
            for entry in entries where entry.lastPathComponent.hasPrefix(".backup-") {
                let manifestURL = entry.appendingPathComponent("manifest.json")
                if let data = try? Data(contentsOf: manifestURL),
                   let manifest = try? WatchProtocolJson.decoder.decode(WatchBookManifest.self, from: data) {
                    let target = bookDirectory(profileId: manifest.profileId, bookId: manifest.bookId)
                    if !fileManager.fileExists(atPath: target.path) {
                        try? fileManager.moveItem(at: entry, to: target)
                        continue
                    }
                }
                try? fileManager.removeItem(at: entry)
            }
        }
    }

    private func persistIndexBestEffort() {
        do {
            try persistIndex()
            hasUnsavedIndex = false
        } catch {
            hasUnsavedIndex = true
        }
    }

    private func persistIndex() throws {
        let snapshot = records
        let target = indexURL
        try ioQueue.sync {
            let data = try WatchProtocolJson.encoder.encode(snapshot)
            try data.write(to: target, options: .atomic)
        }
        hasUnsavedIndex = false
    }

    private func directorySize(_ url: URL) -> Int64 {
        guard let enumerator = fileManager.enumerator(
            at: url,
            includingPropertiesForKeys: [.fileSizeKey, .isRegularFileKey]
        ) else { return 0 }
        var total: Int64 = 0
        for case let fileURL as URL in enumerator {
            let values = try? fileURL.resourceValues(forKeys: [.isRegularFileKey, .fileSizeKey])
            if values?.isRegularFile == true {
                total += Int64(values?.fileSize ?? 0)
            }
        }
        return total
    }

    private func sanitizePathComponent(_ raw: String) -> String {
        let allowed = CharacterSet.alphanumerics.union(CharacterSet(charactersIn: "-_"))
        let cleaned = raw.unicodeScalars.map { allowed.contains($0) ? Character($0) : "_" }
        let result = String(cleaned)
        return result.isEmpty ? "default" : result
    }
}
