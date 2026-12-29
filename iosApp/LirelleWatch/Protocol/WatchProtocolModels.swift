import Foundation

let watchProtocolVersion = 1

enum WatchAudioKind: String, Codable, Equatable {
    case audiobook
    case mediaOverlay = "media_overlay"
}

enum WatchTransferStatus: String, Codable, Equatable {
    case queued
    case downloading
    case completed
    case failed
    case cancelled
}

struct WatchTrack: Codable, Equatable, Identifiable {
    let index: Int
    let filename: String
    let mimeType: String
    let sizeBytes: Int64
    let durationMs: Int64

    var id: Int { index }
}

struct WatchChapter: Codable, Equatable, Identifiable {
    let title: String
    let startMs: Int64
    let endMs: Int64

    var id: Int64 { startMs }
}

enum WatchDownloadSourceSpec: Codable, Equatable {
    case directTicket(
        baseUrl: String,
        bearerToken: String,
        expiresAtEpochMs: Int64,
        trackPaths: [String],
        coverPath: String?
    )
    case phoneRelay(
        host: String?,
        port: Int?,
        sessionToken: String,
        fallbackRfcomm: Bool
    )
    case watchConnectivity(
        transferId: String,
        trackCount: Int,
        hasCover: Bool
    )

    private enum CodingKeys: String, CodingKey {
        case type
        case baseUrl
        case bearerToken
        case expiresAtEpochMs
        case trackPaths
        case coverPath
        case host
        case port
        case sessionToken
        case fallbackRfcomm
        case transferId
        case trackCount
        case hasCover
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let type = try c.decode(String.self, forKey: .type)
        switch type {
        case "direct_ticket":
            self = .directTicket(
                baseUrl: try c.decode(String.self, forKey: .baseUrl),
                bearerToken: try c.decode(String.self, forKey: .bearerToken),
                expiresAtEpochMs: try c.decode(Int64.self, forKey: .expiresAtEpochMs),
                trackPaths: try c.decode([String].self, forKey: .trackPaths),
                coverPath: try c.decodeIfPresent(String.self, forKey: .coverPath)
            )
        case "phone_relay":
            self = .phoneRelay(
                host: try c.decodeIfPresent(String.self, forKey: .host),
                port: try c.decodeIfPresent(Int.self, forKey: .port),
                sessionToken: try c.decode(String.self, forKey: .sessionToken),
                fallbackRfcomm: try c.decodeIfPresent(Bool.self, forKey: .fallbackRfcomm) ?? true
            )
        case "watch_connectivity":
            self = .watchConnectivity(
                transferId: try c.decode(String.self, forKey: .transferId),
                trackCount: try c.decode(Int.self, forKey: .trackCount),
                hasCover: try c.decodeIfPresent(Bool.self, forKey: .hasCover) ?? false
            )
        default:
            throw DecodingError.dataCorruptedError(
                forKey: .type,
                in: c,
                debugDescription: "Unknown WatchDownloadSourceSpec type: \(type)"
            )
        }
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        switch self {
        case let .directTicket(baseUrl, bearerToken, expiresAtEpochMs, trackPaths, coverPath):
            try c.encode("direct_ticket", forKey: .type)
            try c.encode(baseUrl, forKey: .baseUrl)
            try c.encode(bearerToken, forKey: .bearerToken)
            try c.encode(expiresAtEpochMs, forKey: .expiresAtEpochMs)
            try c.encode(trackPaths, forKey: .trackPaths)
            try c.encode(coverPath, forKey: .coverPath)
        case let .phoneRelay(host, port, sessionToken, fallbackRfcomm):
            try c.encode("phone_relay", forKey: .type)
            try c.encode(host, forKey: .host)
            try c.encode(port, forKey: .port)
            try c.encode(sessionToken, forKey: .sessionToken)
            try c.encode(fallbackRfcomm, forKey: .fallbackRfcomm)
        case let .watchConnectivity(transferId, trackCount, hasCover):
            try c.encode("watch_connectivity", forKey: .type)
            try c.encode(transferId, forKey: .transferId)
            try c.encode(trackCount, forKey: .trackCount)
            try c.encode(hasCover, forKey: .hasCover)
        }
    }
}

struct WatchBookManifest: Codable, Equatable, Identifiable {
    let profileId: String
    let bookId: String
    let title: String
    let authors: [String]
    let coverFilename: String?
    let kind: WatchAudioKind
    let tracks: [WatchTrack]
    let chapters: [WatchChapter]
    let initialPositionMs: Int64
    let playbackSpeed: Float
    let skipBackSeconds: Int
    let skipForwardSeconds: Int
    let source: WatchDownloadSourceSpec

    var id: String { "\(profileId)::\(bookId)" }

    init(
        profileId: String,
        bookId: String,
        title: String,
        authors: [String],
        coverFilename: String? = nil,
        kind: WatchAudioKind,
        tracks: [WatchTrack],
        chapters: [WatchChapter] = [],
        initialPositionMs: Int64 = 0,
        playbackSpeed: Float = 1.0,
        skipBackSeconds: Int = 15,
        skipForwardSeconds: Int = 30,
        source: WatchDownloadSourceSpec
    ) {
        self.profileId = profileId
        self.bookId = bookId
        self.title = title
        self.authors = authors
        self.coverFilename = coverFilename
        self.kind = kind
        self.tracks = tracks
        self.chapters = chapters
        self.initialPositionMs = initialPositionMs
        self.playbackSpeed = playbackSpeed
        self.skipBackSeconds = skipBackSeconds
        self.skipForwardSeconds = skipForwardSeconds
        self.source = source
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.profileId = try c.decode(String.self, forKey: .profileId)
        self.bookId = try c.decode(String.self, forKey: .bookId)
        self.title = try c.decode(String.self, forKey: .title)
        self.authors = try c.decode([String].self, forKey: .authors)
        self.coverFilename = try c.decodeIfPresent(String.self, forKey: .coverFilename)
        self.kind = try c.decode(WatchAudioKind.self, forKey: .kind)
        self.tracks = try c.decode([WatchTrack].self, forKey: .tracks)
        self.chapters = try c.decodeIfPresent([WatchChapter].self, forKey: .chapters) ?? []
        self.initialPositionMs = try c.decodeIfPresent(Int64.self, forKey: .initialPositionMs) ?? 0
        self.playbackSpeed = try c.decodeIfPresent(Float.self, forKey: .playbackSpeed) ?? 1.0
        self.skipBackSeconds = try c.decodeIfPresent(Int.self, forKey: .skipBackSeconds) ?? 15
        self.skipForwardSeconds = try c.decodeIfPresent(Int.self, forKey: .skipForwardSeconds) ?? 30
        self.source = try c.decode(WatchDownloadSourceSpec.self, forKey: .source)
    }
}

struct WatchStoredBook: Codable, Equatable, Identifiable {
    let profileId: String
    let bookId: String
    let title: String
    let authors: [String]
    let kind: WatchAudioKind
    let totalBytes: Int64
    let durationMs: Int64
    let positionMs: Int64
    let updatedAtEpochMs: Int64

    var id: String { "\(profileId)::\(bookId)" }
}

struct WatchTransferState: Codable, Equatable, Identifiable {
    let transferId: String
    let profileId: String
    let bookId: String
    let title: String
    let bytesReceived: Int64
    let totalBytes: Int64
    let status: WatchTransferStatus
    let error: String?

    var id: String { transferId }

    init(
        transferId: String,
        profileId: String,
        bookId: String,
        title: String,
        bytesReceived: Int64,
        totalBytes: Int64,
        status: WatchTransferStatus,
        error: String? = nil
    ) {
        self.transferId = transferId
        self.profileId = profileId
        self.bookId = bookId
        self.title = title
        self.bytesReceived = bytesReceived
        self.totalBytes = totalBytes
        self.status = status
        self.error = error
    }
}

struct WatchProgressUpdate: Codable, Equatable {
    let operationId: String
    let profileId: String
    let bookId: String
    let trackIndex: Int
    let trackPositionMs: Int64
    let bookPositionMs: Int64
    let recordedAtEpochMs: Int64
    let finished: Bool

    init(
        operationId: String,
        profileId: String,
        bookId: String,
        trackIndex: Int,
        trackPositionMs: Int64,
        bookPositionMs: Int64,
        recordedAtEpochMs: Int64,
        finished: Bool = false
    ) {
        self.operationId = operationId
        self.profileId = profileId
        self.bookId = bookId
        self.trackIndex = trackIndex
        self.trackPositionMs = trackPositionMs
        self.bookPositionMs = bookPositionMs
        self.recordedAtEpochMs = recordedAtEpochMs
        self.finished = finished
    }
}

struct WatchListeningSession: Codable, Equatable {
    let sessionId: String
    let profileId: String
    let bookId: String
    let startedAtEpochMs: Int64
    let endedAtEpochMs: Int64
    let durationMs: Int64
    let startPositionMs: Int64
    let endPositionMs: Int64
}

enum WatchWireMessage: Codable, Equatable {
    case hello(
        protocolVersion: Int,
        deviceName: String,
        appVersion: String,
        freeStorageBytes: Int64,
        usedStorageBytes: Int64
    )
    case sendBook(transferId: String, manifest: WatchBookManifest)
    case cancelTransfer(transferId: String, bookId: String)
    case removeBook(profileId: String, bookId: String)
    case requestInventory
    case inventoryReport(
        books: [WatchStoredBook],
        activeTransfers: [WatchTransferState],
        freeStorageBytes: Int64,
        usedStorageBytes: Int64
    )
    case transferProgress(
        transferId: String,
        bookId: String,
        bytesReceived: Int64,
        totalBytes: Int64,
        status: WatchTransferStatus,
        error: String?
    )
    case progressBatch(updates: [WatchProgressUpdate], sessions: [WatchListeningSession])
    case progressAck(operationIds: [String], sessionIds: [String])
    case ping(timestampMs: Int64)
    case pong(timestampMs: Int64)

    private enum CodingKeys: String, CodingKey {
        case type
        case protocolVersion, deviceName, appVersion, freeStorageBytes, usedStorageBytes
        case transferId, manifest, bookId, profileId
        case books, activeTransfers
        case bytesReceived, totalBytes, status, error
        case updates, sessions, operationIds, sessionIds
        case timestampMs
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let type = try c.decode(String.self, forKey: .type)
        switch type {
        case "hello":
            self = .hello(
                protocolVersion: try c.decodeIfPresent(Int.self, forKey: .protocolVersion) ?? watchProtocolVersion,
                deviceName: try c.decode(String.self, forKey: .deviceName),
                appVersion: try c.decode(String.self, forKey: .appVersion),
                freeStorageBytes: try c.decode(Int64.self, forKey: .freeStorageBytes),
                usedStorageBytes: try c.decodeIfPresent(Int64.self, forKey: .usedStorageBytes) ?? 0
            )
        case "send_book":
            self = .sendBook(
                transferId: try c.decode(String.self, forKey: .transferId),
                manifest: try c.decode(WatchBookManifest.self, forKey: .manifest)
            )
        case "cancel_transfer":
            self = .cancelTransfer(
                transferId: try c.decode(String.self, forKey: .transferId),
                bookId: try c.decode(String.self, forKey: .bookId)
            )
        case "remove_book":
            self = .removeBook(
                profileId: try c.decode(String.self, forKey: .profileId),
                bookId: try c.decode(String.self, forKey: .bookId)
            )
        case "request_inventory":
            self = .requestInventory
        case "inventory_report":
            self = .inventoryReport(
                books: try c.decode([WatchStoredBook].self, forKey: .books),
                activeTransfers: try c.decode([WatchTransferState].self, forKey: .activeTransfers),
                freeStorageBytes: try c.decode(Int64.self, forKey: .freeStorageBytes),
                usedStorageBytes: try c.decode(Int64.self, forKey: .usedStorageBytes)
            )
        case "transfer_progress":
            self = .transferProgress(
                transferId: try c.decode(String.self, forKey: .transferId),
                bookId: try c.decode(String.self, forKey: .bookId),
                bytesReceived: try c.decode(Int64.self, forKey: .bytesReceived),
                totalBytes: try c.decode(Int64.self, forKey: .totalBytes),
                status: try c.decode(WatchTransferStatus.self, forKey: .status),
                error: try c.decodeIfPresent(String.self, forKey: .error)
            )
        case "progress_batch":
            self = .progressBatch(
                updates: try c.decode([WatchProgressUpdate].self, forKey: .updates),
                sessions: try c.decodeIfPresent([WatchListeningSession].self, forKey: .sessions) ?? []
            )
        case "progress_ack":
            self = .progressAck(
                operationIds: try c.decode([String].self, forKey: .operationIds),
                sessionIds: try c.decodeIfPresent([String].self, forKey: .sessionIds) ?? []
            )
        case "ping":
            self = .ping(timestampMs: try c.decode(Int64.self, forKey: .timestampMs))
        case "pong":
            self = .pong(timestampMs: try c.decode(Int64.self, forKey: .timestampMs))
        default:
            throw DecodingError.dataCorruptedError(
                forKey: .type,
                in: c,
                debugDescription: "Unknown WatchWireMessage type: \(type)"
            )
        }
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        switch self {
        case let .hello(protocolVersion, deviceName, appVersion, freeStorageBytes, usedStorageBytes):
            try c.encode("hello", forKey: .type)
            try c.encode(protocolVersion, forKey: .protocolVersion)
            try c.encode(deviceName, forKey: .deviceName)
            try c.encode(appVersion, forKey: .appVersion)
            try c.encode(freeStorageBytes, forKey: .freeStorageBytes)
            try c.encode(usedStorageBytes, forKey: .usedStorageBytes)
        case let .sendBook(transferId, manifest):
            try c.encode("send_book", forKey: .type)
            try c.encode(transferId, forKey: .transferId)
            try c.encode(manifest, forKey: .manifest)
        case let .cancelTransfer(transferId, bookId):
            try c.encode("cancel_transfer", forKey: .type)
            try c.encode(transferId, forKey: .transferId)
            try c.encode(bookId, forKey: .bookId)
        case let .removeBook(profileId, bookId):
            try c.encode("remove_book", forKey: .type)
            try c.encode(profileId, forKey: .profileId)
            try c.encode(bookId, forKey: .bookId)
        case .requestInventory:
            try c.encode("request_inventory", forKey: .type)
        case let .inventoryReport(books, activeTransfers, freeStorageBytes, usedStorageBytes):
            try c.encode("inventory_report", forKey: .type)
            try c.encode(books, forKey: .books)
            try c.encode(activeTransfers, forKey: .activeTransfers)
            try c.encode(freeStorageBytes, forKey: .freeStorageBytes)
            try c.encode(usedStorageBytes, forKey: .usedStorageBytes)
        case let .transferProgress(transferId, bookId, bytesReceived, totalBytes, status, error):
            try c.encode("transfer_progress", forKey: .type)
            try c.encode(transferId, forKey: .transferId)
            try c.encode(bookId, forKey: .bookId)
            try c.encode(bytesReceived, forKey: .bytesReceived)
            try c.encode(totalBytes, forKey: .totalBytes)
            try c.encode(status, forKey: .status)
            try c.encode(error, forKey: .error)
        case let .progressBatch(updates, sessions):
            try c.encode("progress_batch", forKey: .type)
            try c.encode(updates, forKey: .updates)
            try c.encode(sessions, forKey: .sessions)
        case let .progressAck(operationIds, sessionIds):
            try c.encode("progress_ack", forKey: .type)
            try c.encode(operationIds, forKey: .operationIds)
            try c.encode(sessionIds, forKey: .sessionIds)
        case let .ping(timestampMs):
            try c.encode("ping", forKey: .type)
            try c.encode(timestampMs, forKey: .timestampMs)
        case let .pong(timestampMs):
            try c.encode("pong", forKey: .type)
            try c.encode(timestampMs, forKey: .timestampMs)
        }
    }
}

enum WatchProtocolJson {
    static let encoder: JSONEncoder = {
        let e = JSONEncoder()
        e.outputFormatting = [.withoutEscapingSlashes]
        return e
    }()

    static let decoder = JSONDecoder()

    static func encode(_ message: WatchWireMessage) throws -> String {
        let data = try encoder.encode(message)
        return String(decoding: data, as: UTF8.self)
    }

    static func decode(_ json: String) throws -> WatchWireMessage {
        try decoder.decode(WatchWireMessage.self, from: Data(json.utf8))
    }
}
