import Foundation
import WatchConnectivity
import WatchKit

/// Manages `WCSession` communication between the Apple Watch app and the companion iPhone app.
final class WatchConnectivityClient: NSObject, ObservableObject, WCSessionDelegate {
    private static let wireMessageKey = "wireJson"
    private static let transferIdKey = "transferId"
    private static let fileIndexKey = "fileIndex"
    private static let isCoverKey = "isCover"
    private static let filenameKey = "filename"

    @Published private(set) var isReachable = false

    var onMessage: ((WatchWireMessage) -> Void)?
    var onFileReceived: ((_ fileURL: URL, _ transferId: String, _ fileIndex: Int, _ isCover: Bool, _ filename: String) -> Void)?
    var onFileReceiveFailed: ((_ transferId: String, _ reason: String) -> Void)?
    var onHelloPayloadProvider: (() -> WatchWireMessage)?
    var onSessionReady: (() -> Void)?

    private let session: WCSession? = WCSession.isSupported() ? WCSession.default : nil
    private var pendingBackgroundTasks: [WKWatchConnectivityRefreshBackgroundTask] = []
    private var contentPendingObservation: NSKeyValueObservation?

    func activate() {
        guard let session else {
            completePendingBackgroundTasksIfIdle()
            return
        }
        session.delegate = self
        if contentPendingObservation == nil {
            contentPendingObservation = session.observe(\.hasContentPending, options: [.new]) { [weak self] _, _ in
                DispatchQueue.main.async {
                    self?.completePendingBackgroundTasksIfIdle()
                }
            }
        }
        if session.activationState != .activated {
            session.activate()
        }
    }

    func enqueueBackgroundTask(_ task: WKWatchConnectivityRefreshBackgroundTask) {
        DispatchQueue.main.async {
            self.pendingBackgroundTasks.append(task)
            self.activate()
            self.completePendingBackgroundTasksIfIdle()
        }
    }

    private func completePendingBackgroundTasksIfIdle() {
        guard !pendingBackgroundTasks.isEmpty else { return }
        if let session, session.activationState != .activated || session.hasContentPending {
            return
        }
        let tasks = pendingBackgroundTasks
        pendingBackgroundTasks.removeAll()
        tasks.forEach { $0.setTaskCompletedWithSnapshot(false) }
    }

    func send(_ message: WatchWireMessage, highPriority: Bool = false) {
        guard let session, session.activationState == .activated else { return }
        guard let json = try? WatchProtocolJson.encode(message) else { return }
        let payload: [String: Any] = [Self.wireMessageKey: json]
        if highPriority && session.isReachable {
            session.sendMessage(payload, replyHandler: nil) { [weak session] _ in
                session?.transferUserInfo(payload)
            }
        } else {
            session.transferUserInfo(payload)
        }
    }

    func sendHello() {
        if let message = onHelloPayloadProvider?() {
            send(message, highPriority: true)
        }
    }

    func publishApplicationContext(_ message: WatchWireMessage) {
        guard let session, session.activationState == .activated else { return }
        guard let json = try? WatchProtocolJson.encode(message) else { return }
        try? session.updateApplicationContext([Self.wireMessageKey: json])
    }

    // MARK: - WCSessionDelegate

    func session(
        _ session: WCSession,
        activationDidCompleteWith activationState: WCSessionActivationState,
        error: Error?
    ) {
        DispatchQueue.main.async {
            self.isReachable = session.isReachable
            if activationState == .activated {
                self.sendHello()
                self.onSessionReady?()
                self.completePendingBackgroundTasksIfIdle()
            } else if error != nil || activationState != .activated {
                let tasks = self.pendingBackgroundTasks
                self.pendingBackgroundTasks.removeAll()
                tasks.forEach { $0.setTaskCompletedWithSnapshot(false) }
            }
        }
    }

    func sessionReachabilityDidChange(_ session: WCSession) {
        DispatchQueue.main.async {
            self.isReachable = session.isReachable
            if session.isReachable {
                self.sendHello()
                self.onSessionReady?()
            }
        }
    }

    func session(_ session: WCSession, didReceiveMessage message: [String: Any]) {
        handleIncomingPayload(message)
    }

    func session(
        _ session: WCSession,
        didReceiveMessage message: [String: Any],
        replyHandler: @escaping ([String: Any]) -> Void
    ) {
        handleIncomingPayload(message)
        replyHandler([:])
    }

    func session(_ session: WCSession, didReceiveUserInfo userInfo: [String: Any] = [:]) {
        handleIncomingPayload(userInfo)
    }

    func session(_ session: WCSession, didReceive file: WCSessionFile) {
        let meta = file.metadata ?? [:]
        guard let transferId = meta[Self.transferIdKey] as? String else { return }
        let fileIndex = (meta[Self.fileIndexKey] as? Int) ?? 0
        let isCover = (meta[Self.isCoverKey] as? Bool) ?? false
        let filename = (meta[Self.filenameKey] as? String) ?? file.fileURL.lastPathComponent
        // Move synchronously out of WatchConnectivity's temporary location before returning.
        let tempCopy = FileManager.default.temporaryDirectory
            .appendingPathComponent("wc-\(UUID().uuidString)-\(filename)")
        do {
            try FileManager.default.copyItem(at: file.fileURL, to: tempCopy)
            DispatchQueue.main.async {
                self.onFileReceived?(tempCopy, transferId, fileIndex, isCover, filename)
                self.completePendingBackgroundTasksIfIdle()
            }
        } catch {
            let reason = error.localizedDescription
            DispatchQueue.main.async {
                self.onFileReceiveFailed?(transferId, reason)
                self.completePendingBackgroundTasksIfIdle()
            }
        }
    }

    private func handleIncomingPayload(_ payload: [String: Any]) {
        guard let json = payload[Self.wireMessageKey] as? String,
              let message = try? WatchProtocolJson.decode(json) else {
            DispatchQueue.main.async {
                self.completePendingBackgroundTasksIfIdle()
            }
            return
        }
        DispatchQueue.main.async {
            self.onMessage?(message)
            self.completePendingBackgroundTasksIfIdle()
        }
    }
}
