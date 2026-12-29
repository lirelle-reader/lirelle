import Foundation

struct WatchOutboxPayload: Codable, Equatable {
    var updates: [WatchProgressUpdate] = []
    var sessions: [WatchListeningSession] = []
}

/// Durable JSON outbox for offline watch playback positions and listening sessions.
/// Items are removed strictly when the iPhone sends a matching `ProgressAck`.
final class WatchProgressOutbox {
    private let fileURL: URL
    private let queue = DispatchQueue(label: "app.tfdn.lirelle.watch.outbox")
    private var payload: WatchOutboxPayload
    private var hasUnsavedChanges = false

    init(fileURL: URL? = nil, fileManager: FileManager = .default) {
        if let fileURL {
            self.fileURL = fileURL
        } else {
            let base = fileManager.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
                ?? fileManager.temporaryDirectory
            let dir = base.appendingPathComponent("LirelleWatch", isDirectory: true)
            try? fileManager.createDirectory(at: dir, withIntermediateDirectories: true)
            self.fileURL = dir.appendingPathComponent("outbox.json")
        }
        if let data = try? Data(contentsOf: self.fileURL),
           let decoded = try? WatchProtocolJson.decoder.decode(WatchOutboxPayload.self, from: data) {
            self.payload = decoded
        } else {
            self.payload = WatchOutboxPayload()
        }
    }

    var isEmpty: Bool {
        queue.sync { payload.updates.isEmpty && payload.sessions.isEmpty }
    }

    @discardableResult
    func enqueue(update: WatchProgressUpdate) -> Bool {
        queue.sync {
            // Keep only the latest pending update per book to avoid spamming the phone queue.
            payload.updates.removeAll {
                $0.profileId == update.profileId && $0.bookId == update.bookId
            }
            payload.updates.append(update)
            return persistLocked()
        }
    }

    @discardableResult
    func enqueue(session: WatchListeningSession) -> Bool {
        queue.sync {
            payload.sessions.removeAll { $0.sessionId == session.sessionId }
            payload.sessions.append(session)
            return persistLocked()
        }
    }

    func snapshot() -> WatchOutboxPayload {
        queue.sync {
            if hasUnsavedChanges {
                _ = persistLocked()
            }
            return payload
        }
    }

    func acknowledge(operationIds: [String], sessionIds: [String]) {
        queue.sync {
            let opSet = Set(operationIds)
            let sessSet = Set(sessionIds)
            let beforeUpdates = payload.updates.count
            let beforeSessions = payload.sessions.count
            payload.updates.removeAll { opSet.contains($0.operationId) }
            payload.sessions.removeAll { sessSet.contains($0.sessionId) }
            if hasUnsavedChanges || payload.updates.count != beforeUpdates || payload.sessions.count != beforeSessions {
                _ = persistLocked()
            }
        }
    }

    @discardableResult
    private func persistLocked() -> Bool {
        do {
            let data = try WatchProtocolJson.encoder.encode(payload)
            try data.write(to: fileURL, options: .atomic)
            hasUnsavedChanges = false
            return true
        } catch {
            hasUnsavedChanges = true
            return false
        }
    }
}
