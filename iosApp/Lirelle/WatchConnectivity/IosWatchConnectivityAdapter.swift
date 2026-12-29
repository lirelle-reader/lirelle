import Foundation
import WatchConnectivity
import LirelleKit

/// Swift `WCSessionDelegate` adapter bridging Apple Watch `WatchConnectivity` into Kotlin's
/// `WatchConnectivityBridgeKt` watch callbacks.
final class IosWatchConnectivityAdapter: NSObject, WCSessionDelegate {
    static let shared = IosWatchConnectivityAdapter()

    private static let wireMessageKey = "wireJson"
    private static let transferIdKey = "transferId"
    private static let fileIndexKey = "fileIndex"
    private static let isCoverKey = "isCover"
    private static let filenameKey = "filename"

    private let session: WCSession? = WCSession.isSupported() ? WCSession.default : nil
    private let stateLock = NSLock()
    private var observations: [String: NSKeyValueObservation] = [:]
    private var fileProgressByTransfer: [String: [Int: (completed: Int64, total: Int64)]] = [:]

    private override init() {
        super.init()
    }

    func registerAndActivate() {
        WatchConnectivityBridgeKt.registerWatchConnectivity(
            activate: { [weak self] in self?.activate() },
            refreshState: { [weak self] in self?.publishState() },
            sendWireMessage: { [weak self] json, highPriority in
                self?.sendWireMessage(json: json, highPriority: highPriority.boolValue)
            },
            transferFile: { [weak self] localPath, transferId, fileIndex, isCover, filename in
                self?.transferFile(
                    localPath: localPath,
                    transferId: transferId,
                    fileIndex: fileIndex.intValue,
                    isCover: isCover.boolValue,
                    filename: filename
                )
            },
            cancelFileTransfers: { [weak self] transferId in
                self?.cancelFileTransfers(transferId: transferId)
            }
        )
    }

    private func activate() {
        guard let session else {
            publishState()
            return
        }
        if session.delegate == nil {
            session.delegate = self
        }
        if session.activationState != .activated {
            session.activate()
        }
        publishState()
    }

    private func sendWireMessage(json: String, highPriority: Bool) {
        guard let session, session.activationState == .activated, session.isPaired, session.isWatchAppInstalled else {
            return
        }
        let payload: [String: Any] = [Self.wireMessageKey: json]
        if highPriority && session.isReachable {
            session.sendMessage(payload, replyHandler: nil) { [weak session] _ in
                session?.transferUserInfo(payload)
            }
        } else {
            session.transferUserInfo(payload)
        }
    }

    private func transferFile(
        localPath: String,
        transferId: String,
        fileIndex: Int,
        isCover: Bool,
        filename: String
    ) {
        guard let session, session.activationState == .activated, session.isPaired, session.isWatchAppInstalled else {
            WatchConnectivityBridgeKt.onWatchFileTransferFailed(
                transferId: transferId,
                error: "Apple Watch unavailable"
            )
            return
        }
        let url = URL(fileURLWithPath: localPath)
        guard FileManager.default.fileExists(atPath: url.path) else {
            WatchConnectivityBridgeKt.onWatchFileTransferFailed(
                transferId: transferId,
                error: "Missing staged audio file"
            )
            return
        }
        let metadata: [String: Any] = [
            Self.transferIdKey: transferId,
            Self.fileIndexKey: fileIndex,
            Self.isCoverKey: isCover,
            Self.filenameKey: filename,
        ]
        let transfer = session.transferFile(url, metadata: metadata)
        guard !isCover else { return }
        let fileSize = (try? FileManager.default.attributesOfItem(atPath: url.path)[.size] as? NSNumber)?.int64Value ?? 0
        let obsKey = "\(transferId)-track-\(fileIndex)"
        stateLock.lock()
        fileProgressByTransfer[transferId, default: [:]][fileIndex] = (completed: 0, total: max(0, fileSize))
        stateLock.unlock()
        let observation = transfer.progress.observe(\Progress.fractionCompleted, options: [.new]) { [weak self] progress, _ in
            guard let self, progress.totalUnitCount > 0 else { return }
            let aggregate: (bytesSent: Int64, totalBytes: Int64)? = {
                self.stateLock.lock()
                defer { self.stateLock.unlock() }
                guard self.fileProgressByTransfer[transferId] != nil else { return nil }
                self.fileProgressByTransfer[transferId]?[fileIndex] = (
                    completed: progress.completedUnitCount,
                    total: progress.totalUnitCount
                )
                let entries = self.fileProgressByTransfer[transferId]!.values
                let sent = entries.reduce(Int64(0)) { $0 + max(0, $1.completed) }
                let total = entries.reduce(Int64(0)) { $0 + max(0, $1.total) }
                return (sent, total)
            }()
            if let aggregate, aggregate.totalBytes > 0 {
                WatchConnectivityBridgeKt.onWatchFileTransferProgress(
                    transferId: transferId,
                    bytesSent: aggregate.bytesSent,
                    totalBytes: aggregate.totalBytes
                )
            }
        }
        stateLock.lock()
        observations[obsKey]?.invalidate()
        observations[obsKey] = observation
        stateLock.unlock()
    }

    private func cancelFileTransfers(transferId: String) {
        guard let session else { return }
        for transfer in session.outstandingFileTransfers {
            if (transfer.file.metadata?[Self.transferIdKey] as? String) == transferId {
                transfer.cancel()
            }
        }
        stateLock.lock()
        let prefix = "\(transferId)-"
        let removedKeys = observations.keys.filter { $0.hasPrefix(prefix) }
        for key in removedKeys {
            observations.removeValue(forKey: key)?.invalidate()
        }
        fileProgressByTransfer.removeValue(forKey: transferId)
        stateLock.unlock()
    }

    private func publishState() {
        guard let session else {
            WatchConnectivityBridgeKt.onWatchSessionStateChanged(
                isSupported: false,
                isPaired: false,
                isWatchAppInstalled: false,
                isReachable: false
            )
            return
        }
        let active = session.activationState == .activated
        WatchConnectivityBridgeKt.onWatchSessionStateChanged(
            isSupported: true,
            isPaired: active && session.isPaired,
            isWatchAppInstalled: active && session.isWatchAppInstalled,
            isReachable: active && session.isReachable
        )
    }

    // MARK: - WCSessionDelegate

    func session(
        _ session: WCSession,
        activationDidCompleteWith activationState: WCSessionActivationState,
        error: Error?
    ) {
        publishState()
        if activationState == .activated && !session.receivedApplicationContext.isEmpty {
            forwardWireMessage(session.receivedApplicationContext)
        }
    }

    func sessionDidBecomeInactive(_ session: WCSession) {
        publishState()
    }

    func sessionDidDeactivate(_ session: WCSession) {
        session.activate()
        publishState()
    }

    func sessionReachabilityDidChange(_ session: WCSession) {
        publishState()
    }

    func sessionWatchStateDidChange(_ session: WCSession) {
        publishState()
    }

    func session(_ session: WCSession, didReceiveMessage message: [String: Any]) {
        forwardWireMessage(message)
    }

    func session(
        _ session: WCSession,
        didReceiveMessage message: [String: Any],
        replyHandler: @escaping ([String: Any]) -> Void
    ) {
        forwardWireMessage(message)
        replyHandler([:])
    }

    func session(_ session: WCSession, didReceiveUserInfo userInfo: [String: Any] = [:]) {
        forwardWireMessage(userInfo)
    }

    func session(_ session: WCSession, didReceiveApplicationContext applicationContext: [String: Any]) {
        forwardWireMessage(applicationContext)
    }

    func session(_ session: WCSession, didFinish fileTransfer: WCSessionFileTransfer, error: Error?) {
        let meta = fileTransfer.file.metadata
        guard let transferId = meta?[Self.transferIdKey] as? String else { return }
        let isCover = (meta?[Self.isCoverKey] as? Bool) ?? false
        let fileIndex = (meta?[Self.fileIndexKey] as? Int) ?? 0
        let obsKey = "\(transferId)-track-\(fileIndex)"
        var aggregate: (bytesSent: Int64, totalBytes: Int64)?
        stateLock.lock()
        observations.removeValue(forKey: obsKey)?.invalidate()
        if error != nil {
            fileProgressByTransfer.removeValue(forKey: transferId)
        } else if !isCover, var perTrack = fileProgressByTransfer[transferId] {
            if let existing = perTrack[fileIndex] {
                perTrack[fileIndex] = (completed: existing.total, total: existing.total)
                fileProgressByTransfer[transferId] = perTrack
            }
            let sent = perTrack.values.reduce(Int64(0)) { $0 + max(0, $1.completed) }
            let total = perTrack.values.reduce(Int64(0)) { $0 + max(0, $1.total) }
            if sent >= total {
                fileProgressByTransfer.removeValue(forKey: transferId)
            } else {
                aggregate = (sent, total)
            }
        }
        stateLock.unlock()
        if let error {
            WatchConnectivityBridgeKt.onWatchFileTransferFailed(
                transferId: transferId,
                error: error.localizedDescription
            )
        } else if let aggregate, aggregate.totalBytes > 0 {
            WatchConnectivityBridgeKt.onWatchFileTransferProgress(
                transferId: transferId,
                bytesSent: aggregate.bytesSent,
                totalBytes: aggregate.totalBytes
            )
        }
    }

    private func forwardWireMessage(_ payload: [String: Any]) {
        guard let json = payload[Self.wireMessageKey] as? String else { return }
        WatchConnectivityBridgeKt.onWatchWireMessageReceived(json: json)
    }
}
