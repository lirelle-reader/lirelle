import Foundation

/// Coordinates both direct BookOrbit ticket downloads (background `URLSession` with resume data)
/// and incoming `WCSession.transferFile` fallback transfers.
/// All mutable state is serialized on the main queue (`delegateQueue: .main`).
final class WatchDownloadManager: NSObject, ObservableObject, URLSessionDownloadDelegate {
    static let backgroundSessionIdentifier = "app.tfdn.lirelle.watch.downloads"
    private static let maxCancelledIds = 64

    private struct DownloadTaskMeta: Codable {
        let transferId: String
        let filename: String
        let isCover: Bool
        let nextIndex: Int
    }

    private struct TransferJournal: Codable {
        var manifests: [String: WatchBookManifest] = [:]
        var wcReceivedTracks: [String: [Int]] = [:]
        var wcReceivedCover: [String] = []
        var completedBytesByTransfer: [String: Int64] = [:]
        var cancelledTransferIds: [String] = []
    }

    @Published private(set) var activeTransfers: [String: WatchTransferState] = [:]

    private let store: WatchLibraryStore
    private let connectivity: WatchConnectivityClient
    private let fileManager = FileManager.default
    private let journalURL: URL
    private var manifests: [String: WatchBookManifest] = [:]
    private var wcReceivedTracks: [String: Set<Int>] = [:]
    private var wcReceivedCover: Set<String> = []
    private var resumeDataByKey: [String: Data] = [:]
    private var completedBytesByTransfer: [String: Int64] = [:]
    private var cancelledTransferIds: [String] = []
    private var backgroundCompletionHandler: (() -> Void)?
    private var lastProgressEmitAt: [String: Date] = [:]

    private lazy var urlSession: URLSession = {
        let config = URLSessionConfiguration.background(withIdentifier: Self.backgroundSessionIdentifier)
        config.isDiscretionary = false
        config.sessionSendsLaunchEvents = true
        config.waitsForConnectivity = true
        return URLSession(configuration: config, delegate: self, delegateQueue: .main)
    }()

    init(store: WatchLibraryStore, connectivity: WatchConnectivityClient) {
        self.store = store
        self.connectivity = connectivity
        self.journalURL = store.stagingRootURL.appendingPathComponent("transfers.json")
        super.init()
        restoreJournal()
        // Touch lazy session on startup so pending background events reconnect immediately.
        _ = urlSession
    }

    func setBackgroundCompletionHandler(_ handler: @escaping () -> Void) {
        backgroundCompletionHandler = handler
        _ = urlSession
    }

    func startTransfer(transferId: String, manifest: WatchBookManifest) {
        cancelledTransferIds.removeAll { $0 == transferId }
        manifests[transferId] = manifest
        completedBytesByTransfer[transferId] = completedBytesByTransfer[transferId] ?? 0
        let totalBytes = manifest.tracks.reduce(Int64(0)) { $0 + max(0, $1.sizeBytes) }
        let state = WatchTransferState(
            transferId: transferId,
            profileId: manifest.profileId,
            bookId: manifest.bookId,
            title: manifest.title,
            bytesReceived: completedBytesByTransfer[transferId] ?? 0,
            totalBytes: totalBytes,
            status: .queued
        )
        activeTransfers[transferId] = state
        persistJournal()
        emitProgress(state, force: true)

        let stagingDir = store.stagingDirectory(transferId: transferId)
        try? fileManager.createDirectory(at: stagingDir, withIntermediateDirectories: true)

        switch manifest.source {
        case let .directTicket(baseUrl, bearerToken, _, trackPaths, coverPath):
            startDirectTicketTrack(
                transferId: transferId,
                baseUrl: baseUrl,
                bearerToken: bearerToken,
                trackPaths: trackPaths,
                coverPath: coverPath,
                trackIndex: 0
            )
        case .watchConnectivity:
            // Preserve receipts if files arrived before the manifest.
            if wcReceivedTracks[transferId] == nil {
                wcReceivedTracks[transferId] = []
            }
            persistJournal()
            checkWcCompletion(transferId: transferId)
        case .phoneRelay:
            failTransfer(transferId: transferId, reason: "Phone relay is not supported on watchOS")
        }
    }

    func reconcileRestoredTransfers() {
        let wcIds = manifests.compactMap { transferId, manifest -> String? in
            if case .watchConnectivity = manifest.source { return transferId }
            return nil
        }
        for transferId in wcIds {
            checkWcCompletion(transferId: transferId)
        }
    }

    func cancelAllTransfers() {
        let ids = Array(Set(activeTransfers.keys).union(manifests.keys))
        for transferId in ids {
            cancelTransfer(transferId: transferId)
        }
    }

    func cancelTransfer(transferId: String) {
        recordCancelledTransfer(transferId)
        urlSession.getAllTasks { [weak self] tasks in
            DispatchQueue.main.async {
                guard let self else { return }
                for task in tasks where self.decodeMeta(from: task)?.transferId == transferId {
                    task.cancel()
                }
            }
        }
        let bookId = manifests[transferId]?.bookId ?? activeTransfers[transferId]?.bookId ?? ""
        manifests.removeValue(forKey: transferId)
        completedBytesByTransfer.removeValue(forKey: transferId)
        wcReceivedTracks.removeValue(forKey: transferId)
        wcReceivedCover.remove(transferId)
        lastProgressEmitAt.removeValue(forKey: transferId)
        activeTransfers.removeValue(forKey: transferId)
        store.cleanupStaging(transferId: transferId)
        persistJournal()
        connectivity.send(
            .transferProgress(
                transferId: transferId,
                bookId: bookId,
                bytesReceived: 0,
                totalBytes: 0,
                status: .cancelled,
                error: nil
            ),
            highPriority: true
        )
    }

    func handleWatchConnectivityFileFailure(transferId: String, reason: String) {
        guard !cancelledTransferIds.contains(transferId) else { return }
        failTransfer(transferId: transferId, reason: reason)
    }

    func ingestWatchConnectivityFile(
        tempURL: URL,
        transferId: String,
        fileIndex: Int,
        isCover: Bool,
        filename: String
    ) {
        defer { try? fileManager.removeItem(at: tempURL) }
        guard !cancelledTransferIds.contains(transferId) else { return }
        let stagingDir = store.stagingDirectory(transferId: transferId)
        try? fileManager.createDirectory(at: stagingDir, withIntermediateDirectories: true)
        let targetName: String
        if isCover {
            targetName = manifests[transferId]?.coverFilename ?? filename
        } else {
            targetName = manifests[transferId]?.tracks.first(where: { $0.index == fileIndex })?.filename ?? filename
        }
        let destination = stagingDir.appendingPathComponent(targetName)
        try? fileManager.removeItem(at: destination)
        do {
            try fileManager.moveItem(at: tempURL, to: destination)
        } catch {
            failTransfer(transferId: transferId, reason: error.localizedDescription)
            return
        }
        if isCover {
            wcReceivedCover.insert(transferId)
        } else {
            wcReceivedTracks[transferId, default: []].insert(fileIndex)
        }
        persistJournal()
        checkWcCompletion(transferId: transferId)
    }

    private func checkWcCompletion(transferId: String) {
        guard let manifest = manifests[transferId],
              case let .watchConnectivity(_, trackCount, hasCover) = manifest.source else { return }
        let received = wcReceivedTracks[transferId] ?? []
        let expectedTracks = max(trackCount, manifest.tracks.count)
        let coverDone = !hasCover || wcReceivedCover.contains(transferId)
        if received.count >= expectedTracks && coverDone {
            completeTransfer(transferId: transferId, manifest: manifest)
        } else if let existing = activeTransfers[transferId] {
            let receivedBytes = manifest.tracks
                .filter { received.contains($0.index) }
                .reduce(Int64(0)) { $0 + max(0, $1.sizeBytes) }
            let updated = WatchTransferState(
                transferId: transferId,
                profileId: existing.profileId,
                bookId: existing.bookId,
                title: existing.title,
                bytesReceived: max(existing.bytesReceived, receivedBytes),
                totalBytes: existing.totalBytes,
                status: .downloading
            )
            activeTransfers[transferId] = updated
            emitProgress(updated, force: false)
        }
    }

    private func startDirectTicketTrack(
        transferId: String,
        baseUrl: String,
        bearerToken: String,
        trackPaths: [String],
        coverPath: String?,
        trackIndex: Int
    ) {
        guard let manifest = manifests[transferId] else { return }
        if trackIndex < trackPaths.count {
            let path = trackPaths[trackIndex]
            guard let url = resolveURL(baseUrl: baseUrl, path: path) else {
                failTransfer(transferId: transferId, reason: "Invalid track URL")
                return
            }
            let filename = manifest.tracks.first(where: { $0.index == trackIndex })?.filename
                ?? String(format: "track-%03d.m4b", trackIndex)
            let task = makeAuthorizedDownloadTask(url: url, bearerToken: bearerToken, key: "\(transferId)-t\(trackIndex)")
            task.taskDescription = encodeMeta(
                DownloadTaskMeta(transferId: transferId, filename: filename, isCover: false, nextIndex: trackIndex + 1)
            )
            task.resume()
            return
        }
        if let coverPath, !coverPath.isEmpty {
            guard let url = resolveURL(baseUrl: baseUrl, path: coverPath) else {
                completeTransfer(transferId: transferId, manifest: manifest)
                return
            }
            let filename = manifest.coverFilename ?? "cover.jpg"
            let task = makeAuthorizedDownloadTask(url: url, bearerToken: bearerToken, key: "\(transferId)-cover")
            task.taskDescription = encodeMeta(
                DownloadTaskMeta(transferId: transferId, filename: filename, isCover: true, nextIndex: trackIndex)
            )
            task.resume()
            return
        }
        completeTransfer(transferId: transferId, manifest: manifest)
    }

    private func makeAuthorizedDownloadTask(url: URL, bearerToken: String, key: String) -> URLSessionDownloadTask {
        if let resumeData = resumeDataByKey.removeValue(forKey: key) {
            return urlSession.downloadTask(withResumeData: resumeData)
        }
        var request = URLRequest(url: url)
        request.setValue("Bearer \(bearerToken)", forHTTPHeaderField: "Authorization")
        return urlSession.downloadTask(with: request)
    }

    private func resolveURL(baseUrl: String, path: String) -> URL? {
        if path.hasPrefix("http://") || path.hasPrefix("https://") {
            return URL(string: path)
        }
        let trimmedBase = baseUrl.hasSuffix("/") ? String(baseUrl.dropLast()) : baseUrl
        let normalizedPath = path.hasPrefix("/") ? path : "/\(path)"
        return URL(string: trimmedBase + normalizedPath)
    }

    private func completeTransfer(transferId: String, manifest: WatchBookManifest) {
        do {
            try store.promoteStagedBook(transferId: transferId, manifest: manifest)
            let totalBytes = manifest.tracks.reduce(Int64(0)) { $0 + max(0, $1.sizeBytes) }
            manifests.removeValue(forKey: transferId)
            completedBytesByTransfer.removeValue(forKey: transferId)
            wcReceivedTracks.removeValue(forKey: transferId)
            wcReceivedCover.remove(transferId)
            lastProgressEmitAt.removeValue(forKey: transferId)
            activeTransfers.removeValue(forKey: transferId)
            persistJournal()
            connectivity.send(
                .transferProgress(
                    transferId: transferId,
                    bookId: manifest.bookId,
                    bytesReceived: totalBytes,
                    totalBytes: totalBytes,
                    status: .completed,
                    error: nil
                ),
                highPriority: true
            )
            let report = WatchWireMessage.inventoryReport(
                books: store.summaries,
                activeTransfers: Array(activeTransfers.values),
                freeStorageBytes: store.freeStorageBytes(),
                usedStorageBytes: store.usedStorageBytes()
            )
            connectivity.send(report, highPriority: true)
            connectivity.publishApplicationContext(report)
        } catch {
            failTransfer(transferId: transferId, reason: error.localizedDescription)
        }
    }

    private func failTransfer(transferId: String, reason: String) {
        let bookId = manifests[transferId]?.bookId ?? activeTransfers[transferId]?.bookId ?? ""
        recordCancelledTransfer(transferId)
        manifests.removeValue(forKey: transferId)
        completedBytesByTransfer.removeValue(forKey: transferId)
        wcReceivedTracks.removeValue(forKey: transferId)
        wcReceivedCover.remove(transferId)
        lastProgressEmitAt.removeValue(forKey: transferId)
        activeTransfers.removeValue(forKey: transferId)
        store.cleanupStaging(transferId: transferId)
        persistJournal()
        connectivity.send(
            .transferProgress(
                transferId: transferId,
                bookId: bookId,
                bytesReceived: 0,
                totalBytes: 0,
                status: .failed,
                error: reason
            ),
            highPriority: true
        )
    }

    private func emitProgress(_ state: WatchTransferState, force: Bool) {
        let now = Date()
        if !force, let last = lastProgressEmitAt[state.transferId], now.timeIntervalSince(last) < 1.0 {
            return
        }
        lastProgressEmitAt[state.transferId] = now
        connectivity.send(
            .transferProgress(
                transferId: state.transferId,
                bookId: state.bookId,
                bytesReceived: state.bytesReceived,
                totalBytes: state.totalBytes,
                status: state.status,
                error: state.error
            ),
            highPriority: true
        )
    }

    private func recordCancelledTransfer(_ transferId: String) {
        cancelledTransferIds.removeAll { $0 == transferId }
        cancelledTransferIds.append(transferId)
        if cancelledTransferIds.count > Self.maxCancelledIds {
            cancelledTransferIds.removeFirst(cancelledTransferIds.count - Self.maxCancelledIds)
        }
    }

    private func encodeMeta(_ meta: DownloadTaskMeta) -> String? {
        guard let data = try? WatchProtocolJson.encoder.encode(meta) else { return nil }
        return String(decoding: data, as: UTF8.self)
    }

    private func decodeMeta(from task: URLSessionTask) -> DownloadTaskMeta? {
        guard let raw = task.taskDescription else { return nil }
        return try? WatchProtocolJson.decoder.decode(DownloadTaskMeta.self, from: Data(raw.utf8))
    }

    private func restoreJournal() {
        guard let data = try? Data(contentsOf: journalURL),
              let journal = try? WatchProtocolJson.decoder.decode(TransferJournal.self, from: data) else {
            return
        }
        manifests = journal.manifests
        wcReceivedTracks = journal.wcReceivedTracks.mapValues { Set($0) }
        wcReceivedCover = Set(journal.wcReceivedCover)
        completedBytesByTransfer = journal.completedBytesByTransfer
        cancelledTransferIds = journal.cancelledTransferIds
        var restored: [String: WatchTransferState] = [:]
        for (transferId, manifest) in manifests {
            let totalBytes = manifest.tracks.reduce(Int64(0)) { $0 + max(0, $1.sizeBytes) }
            restored[transferId] = WatchTransferState(
                transferId: transferId,
                profileId: manifest.profileId,
                bookId: manifest.bookId,
                title: manifest.title,
                bytesReceived: completedBytesByTransfer[transferId] ?? 0,
                totalBytes: totalBytes,
                status: .downloading
            )
        }
        activeTransfers = restored
    }

    private func persistJournal() {
        let journal = TransferJournal(
            manifests: manifests,
            wcReceivedTracks: wcReceivedTracks.mapValues { Array($0).sorted() },
            wcReceivedCover: Array(wcReceivedCover).sorted(),
            completedBytesByTransfer: completedBytesByTransfer,
            cancelledTransferIds: cancelledTransferIds
        )
        try? fileManager.createDirectory(at: store.stagingRootURL, withIntermediateDirectories: true)
        guard let data = try? WatchProtocolJson.encoder.encode(journal) else { return }
        try? data.write(to: journalURL, options: .atomic)
    }

    // MARK: - URLSessionDownloadDelegate

    func urlSession(
        _ session: URLSession,
        downloadTask: URLSessionDownloadTask,
        didWriteData bytesWritten: Int64,
        totalBytesWritten: Int64,
        totalBytesExpectedToWrite: Int64
    ) {
        guard let meta = decodeMeta(from: downloadTask),
              !meta.isCover,
              let existing = activeTransfers[meta.transferId] else { return }
        let expected = existing.totalBytes > 0 ? existing.totalBytes : max(totalBytesExpectedToWrite, 0)
        let prior = completedBytesByTransfer[meta.transferId] ?? 0
        let updated = WatchTransferState(
            transferId: meta.transferId,
            profileId: existing.profileId,
            bookId: existing.bookId,
            title: existing.title,
            bytesReceived: max(existing.bytesReceived, prior + totalBytesWritten),
            totalBytes: expected,
            status: .downloading
        )
        activeTransfers[meta.transferId] = updated
        emitProgress(updated, force: false)
    }

    func urlSession(
        _ session: URLSession,
        downloadTask: URLSessionDownloadTask,
        didFinishDownloadingTo location: URL
    ) {
        guard let meta = decodeMeta(from: downloadTask),
              !cancelledTransferIds.contains(meta.transferId),
              let manifest = manifests[meta.transferId] else { return }
        if let http = downloadTask.response as? HTTPURLResponse, !(200..<300).contains(http.statusCode) {
            failTransfer(transferId: meta.transferId, reason: "HTTP \(http.statusCode)")
            return
        }
        let stagingDir = store.stagingDirectory(transferId: meta.transferId)
        try? fileManager.createDirectory(at: stagingDir, withIntermediateDirectories: true)
        let destination = stagingDir.appendingPathComponent(meta.filename)
        try? fileManager.removeItem(at: destination)
        do {
            try fileManager.moveItem(at: location, to: destination)
        } catch {
            failTransfer(transferId: meta.transferId, reason: error.localizedDescription)
            return
        }
        if meta.isCover {
            completeTransfer(transferId: meta.transferId, manifest: manifest)
        } else {
            let fileSize = (try? fileManager.attributesOfItem(atPath: destination.path)[.size] as? NSNumber)?.int64Value
                ?? manifest.tracks.first(where: { $0.index == max(0, meta.nextIndex - 1) })?.sizeBytes
                ?? 0
            let accumulated = (completedBytesByTransfer[meta.transferId] ?? 0) + max(0, fileSize)
            completedBytesByTransfer[meta.transferId] = accumulated
            persistJournal()
            if let existing = activeTransfers[meta.transferId] {
                let updated = WatchTransferState(
                    transferId: existing.transferId,
                    profileId: existing.profileId,
                    bookId: existing.bookId,
                    title: existing.title,
                    bytesReceived: max(existing.bytesReceived, accumulated),
                    totalBytes: existing.totalBytes,
                    status: .downloading
                )
                activeTransfers[meta.transferId] = updated
                emitProgress(updated, force: true)
            }
            if case let .directTicket(baseUrl, bearerToken, _, trackPaths, coverPath) = manifest.source {
                startDirectTicketTrack(
                    transferId: meta.transferId,
                    baseUrl: baseUrl,
                    bearerToken: bearerToken,
                    trackPaths: trackPaths,
                    coverPath: coverPath,
                    trackIndex: meta.nextIndex
                )
            }
        }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        guard let error else { return }
        let nsError = error as NSError
        guard let meta = decodeMeta(from: task) else { return }
        if nsError.domain == NSURLErrorDomain, nsError.code == NSURLErrorCancelled {
            return
        }
        if cancelledTransferIds.contains(meta.transferId) {
            return
        }
        if let resumeData = nsError.userInfo[NSURLSessionDownloadTaskResumeData] as? Data {
            let key = meta.isCover ? "\(meta.transferId)-cover" : "\(meta.transferId)-t\(max(0, meta.nextIndex - 1))"
            resumeDataByKey[key] = resumeData
        }
        failTransfer(transferId: meta.transferId, reason: error.localizedDescription)
    }

    func urlSessionDidFinishEvents(forBackgroundURLSession session: URLSession) {
        let handler = backgroundCompletionHandler
        backgroundCompletionHandler = nil
        handler?()
    }
}
