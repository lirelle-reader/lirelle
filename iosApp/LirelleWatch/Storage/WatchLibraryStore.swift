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
        self.records = loadIndexFromDisk()
    }

    var booksRootURL: URL {
        rootURL.appendingPathComponent("books", isDirectory: true)
    }

    var stagingRootURL: URL {
        rootURL.appendingPathComponent("staging", isDirectory: true)
    }

    var summaries: [WatchStoredBook] {
        records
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
        if fileManager.fileExists(atPath: targetDir.path) {
            try fileManager.removeItem(at: targetDir)
        }
        try fileManager.moveItem(at: stagingDir, to: targetDir)
        let manifestData = try WatchProtocolJson.encoder.encode(manifest)
        try manifestData.write(to: targetDir.appendingPathComponent("manifest.json"), options: .atomic)

        let bytes = directorySize(targetDir)
        let record = WatchStoredRecord(
            manifest: manifest,
            positionMs: manifest.initialPositionMs,
            updatedAtEpochMs: Int64(Date().timeIntervalSince1970 * 1000),
            totalBytes: bytes
        )
        upsertRecord(record)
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
        persistIndex()
    }

    func removeBook(profileId: String, bookId: String) {
        let dir = bookDirectory(profileId: profileId, bookId: bookId)
        try? fileManager.removeItem(at: dir)
        records.removeAll { $0.manifest.profileId == profileId && $0.manifest.bookId == bookId }
        persistIndex()
    }

    func removeAll() {
        try? fileManager.removeItem(at: booksRootURL)
        try? fileManager.createDirectory(at: booksRootURL, withIntermediateDirectories: true)
        records.removeAll()
        persistIndex()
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

    private func upsertRecord(_ record: WatchStoredRecord) {
        records.removeAll { $0.id == record.id }
        records.append(record)
        persistIndex()
    }

    private func loadIndexFromDisk() -> [WatchStoredRecord] {
        guard let data = try? Data(contentsOf: indexURL),
              let decoded = try? WatchProtocolJson.decoder.decode([WatchStoredRecord].self, from: data) else {
            return []
        }
        return decoded
    }

    private func persistIndex() {
        let snapshot = records
        let target = indexURL
        ioQueue.sync {
            guard let data = try? WatchProtocolJson.encoder.encode(snapshot) else { return }
            try? data.write(to: target, options: .atomic)
        }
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
