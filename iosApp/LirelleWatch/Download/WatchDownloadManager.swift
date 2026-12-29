import Foundation

/// Coordinates both direct BookOrbit ticket downloads (background `URLSession` with resume data)
/// and incoming `WCSession.transferFile` fallback transfers.
final class WatchDownloadManager: NSObject, ObservableObject, URLSessionDownloadDelegate {
    static let backgroundSessionIdentifier = "app.tfdn.lirelle.watch.downloads"

    @Published private(set) var activeTransfers: [String: WatchTransferState] = [:]

    private let store: WatchLibraryStore
    private let connectivity: WatchConnectivityClient
    private let fileManager = FileManager.default
    private var manifests: [String: WatchBookManifest] = [:]
    private var wcReceivedTracks: [String: Set<Int>] = [:]
    private var wcReceivedCover: Set<String> = []
    private var taskMetadata: [Int: (transferId: String, filename: String, isCover: Bool, nextIndex: Int)] = [:]
    private var resumeDataByKey: [String: Data] = [:]
    private var completedBytesByTransfer: [String: Int64] = [:]
    private var backgroundCompletionHandler: (() -> Void)?
    private var lastProgressEmitAt: [String: Date] = [:]

    private lazy var urlSession: URLSession = {
        let config = URLSessionConfiguration.background(withIdentifier: Self.backgroundSessionIdentifier)
        config.isDiscretionary = false
        config.sessionSendsLaunchEvents = true
        config.waitsForConnectivity = true
        return URLSession(configuration: config, delegate: self, delegateQueue: nil)
    }()

    init(store: WatchLibraryStore, connectivity: WatchConnectivityClient) {
        self.store = store
        self.connectivity = connectivity
        super.init()
        // Touch lazy session on startup so pending background events reconnect immediately.
        _ = urlSession
    }

    func setBackgroundCompletionHandler(_ handler: @escaping () -> Void) {
        backgroundCompletionHandler = handler
        _ = urlSession
    }

    func startTransfer(transferId: String, manifest: WatchBookManifest) {
        manifests[transferId] = manifest
        completedBytesByTransfer[transferId] = 0
        let totalBytes = manifest.tracks.reduce(Int64(0)) { $0 + max(0, $1.sizeBytes) }
        let state = WatchTransferState(
            transferId: transferId,
            profileId: manifest.profileId,
            bookId: manifest.bookId,
            title: manifest.title,
            bytesReceived: 0,
            totalBytes: totalBytes,
            status: .queued
        )
        DispatchQueue.main.async {
            self.activeTransfers[transferId] = state
        }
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
            wcReceivedTracks[transferId] = []
            checkWcCompletion(transferId: transferId)
        case .phoneRelay:
            failTransfer(transferId: transferId, reason: "Phone relay is not supported on watchOS")
        }
    }

    func cancelTransfer(transferId: String) {
        urlSession.getAllTasks { [weak self] tasks in
            guard let self else { return }
            for task in tasks where self.taskMetadata[task.taskIdentifier]?.transferId == transferId {
                task.cancel()
            }
        }
        let bookId = manifests[transferId]?.bookId ?? activeTransfers[transferId]?.bookId ?? ""
        manifests.removeValue(forKey: transferId)
        completedBytesByTransfer.removeValue(forKey: transferId)
        wcReceivedTracks.removeValue(forKey: transferId)
        wcReceivedCover.remove(transferId)
        store.cleanupStaging(transferId: transferId)
        DispatchQueue.main.async {
            self.activeTransfers.removeValue(forKey: transferId)
        }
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

    func ingestWatchConnectivityFile(
        tempURL: URL,
        transferId: String,
        fileIndex: Int,
        isCover: Bool,
        filename: String
    ) {
        defer { try? fileManager.removeItem(at: tempURL) }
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
                bytesReceived: receivedBytes,
                totalBytes: existing.totalBytes,
                status: .downloading
            )
            DispatchQueue.main.async {
                self.activeTransfers[transferId] = updated
            }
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
            taskMetadata[task.taskIdentifier] = (transferId, filename, false, trackIndex + 1)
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
            taskMetadata[task.taskIdentifier] = (transferId, filename, true, trackIndex)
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
            wcReceivedTracks.removeValue(forKey: transferId)
            wcReceivedCover.remove(transferId)
            DispatchQueue.main.async {
                self.activeTransfers.removeValue(forKey: transferId)
            }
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
        manifests.removeValue(forKey: transferId)
        completedBytesByTransfer.removeValue(forKey: transferId)
        wcReceivedTracks.removeValue(forKey: transferId)
        wcReceivedCover.remove(transferId)
        store.cleanupStaging(transferId: transferId)
        DispatchQueue.main.async {
            self.activeTransfers.removeValue(forKey: transferId)
        }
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

    // MARK: - URLSessionDownloadDelegate

    func urlSession(
        _ session: URLSession,
        downloadTask: URLSessionDownloadTask,
        didWriteData bytesWritten: Int64,
        totalBytesWritten: Int64,
        totalBytesExpectedToWrite: Int64
    ) {
        guard let meta = taskMetadata[downloadTask.taskIdentifier],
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
        DispatchQueue.main.async {
            self.activeTransfers[meta.transferId] = updated
        }
        emitProgress(updated, force: false)
    }

    func urlSession(
        _ session: URLSession,
        downloadTask: URLSessionDownloadTask,
        didFinishDownloadingTo location: URL
    ) {
        guard let meta = taskMetadata.removeValue(forKey: downloadTask.taskIdentifier),
              let manifest = manifests[meta.transferId] else { return }
        if let http = downloadTask.response as? HTTPURLResponse, !(200..<300).contains(http.statusCode) {
            failTransfer(transferId: meta.transferId, reason: "HTTP \(http.statusCode)")
            return
        }
        let stagingDir = store.stagingDirectory(transferId: meta.transferId)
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
                DispatchQueue.main.async {
                    self.activeTransfers[meta.transferId] = updated
                }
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
        guard let meta = taskMetadata.removeValue(forKey: task.taskIdentifier) else { return }
        if nsError.domain == NSURLErrorDomain, nsError.code == NSURLErrorCancelled {
            return
        }
        if let resumeData = nsError.userInfo[NSURLSessionDownloadTaskResumeData] as? Data {
            let key = meta.isCover ? "\(meta.transferId)-cover" : "\(meta.transferId)-t\(max(0, meta.nextIndex - 1))"
            resumeDataByKey[key] = resumeData
        }
        failTransfer(transferId: meta.transferId, reason: error.localizedDescription)
    }

    func urlSessionDidFinishEvents(forBackgroundURLSession session: URLSession) {
        DispatchQueue.main.async {
            let handler = self.backgroundCompletionHandler
            self.backgroundCompletionHandler = nil
            handler?()
        }
    }
}
