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
    private var observations: [String: NSKeyValueObservation] = [:]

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
        let obsKey = "\(transferId)-\(isCover ? "cover" : "track")-\(fileIndex)"
        observations[obsKey] = transfer.progress.observe(\Progress.fractionCompleted, options: [.new]) { progress, _ in
            guard progress.totalUnitCount > 0 else { return }
            WatchConnectivityBridgeKt.onWatchFileTransferProgress(
                transferId: transferId,
                bytesSent: progress.completedUnitCount,
                totalBytes: progress.totalUnitCount
            )
        }
    }

    private func cancelFileTransfers(transferId: String) {
        guard let session else { return }
        for transfer in session.outstandingFileTransfers {
            if (transfer.file.metadata?[Self.transferIdKey] as? String) == transferId {
                transfer.cancel()
            }
        }
        observations = observations.filter { !$0.key.hasPrefix("\(transferId)-") }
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
        observations.removeValue(forKey: "\(transferId)-\(isCover ? "cover" : "track")-\(fileIndex)")
        if let error {
            WatchConnectivityBridgeKt.onWatchFileTransferFailed(
                transferId: transferId,
                error: error.localizedDescription
            )
        }
    }

    private func forwardWireMessage(_ payload: [String: Any]) {
        guard let json = payload[Self.wireMessageKey] as? String else { return }
        WatchConnectivityBridgeKt.onWatchWireMessageReceived(json: json)
    }
}
