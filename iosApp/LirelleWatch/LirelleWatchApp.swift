import SwiftUI
import WatchKit

enum WatchRoute: Hashable {
    case player
    case chapters
    case speed
    case sleep
    case settings
}

final class WatchAppCoordinator: ObservableObject {
    let store: WatchLibraryStore
    let outbox: WatchProgressOutbox
    let connectivity = WatchConnectivityClient()
    lazy var downloads = WatchDownloadManager(store: store, connectivity: connectivity)
    lazy var player = WatchAudioPlayer(store: store, outbox: outbox, connectivity: connectivity)

    @Published var path: [WatchRoute] = []

    init() {
        let args = ProcessInfo.processInfo.arguments
        if args.contains("-LIRELLE_WATCH_SCREENSHOT_DEMO") {
            let demoRoot = FileManager.default.temporaryDirectory
                .appendingPathComponent("LirelleWatchDemo-\(UUID().uuidString)", isDirectory: true)
            self.store = WatchLibraryStore(rootURL: demoRoot)
            self.outbox = WatchProgressOutbox(fileURL: demoRoot.appendingPathComponent("outbox.json"))
            let demo = WatchDemoSeed.records
            store.seedDemoRecords(demo)
            if let first = demo.first {
                player.seedDemoDisplay(record: first)
            }
            if let idx = args.firstIndex(of: "-LIRELLE_WATCH_DEMO_SCREEN"), idx + 1 < args.count {
                switch args[idx + 1] {
                case "player": path = [.player]
                case "chapters": path = [.player, .chapters]
                case "settings": path = [.settings]
                default: path = []
                }
            }
            return
        }

        self.store = WatchLibraryStore()
        self.outbox = WatchProgressOutbox()

        connectivity.onHelloPayloadProvider = { [weak self] in
            guard let self else {
                return .hello(protocolVersion: watchProtocolVersion, deviceName: "Apple Watch", appVersion: "0.1.0", freeStorageBytes: 0, usedStorageBytes: 0)
            }
            let version = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "0.1.0"
            return .hello(
                protocolVersion: watchProtocolVersion,
                deviceName: WKInterfaceDevice.current().name,
                appVersion: version,
                freeStorageBytes: self.store.freeStorageBytes(),
                usedStorageBytes: self.store.usedStorageBytes()
            )
        }
        connectivity.onMessage = { [weak self] message in
            self?.handle(message)
        }
        connectivity.onFileReceived = { [weak self] tempURL, transferId, fileIndex, isCover, filename in
            self?.downloads.ingestWatchConnectivityFile(
                tempURL: tempURL,
                transferId: transferId,
                fileIndex: fileIndex,
                isCover: isCover,
                filename: filename
            )
        }
        connectivity.onFileReceiveFailed = { [weak self] transferId, reason in
            self?.downloads.handleWatchConnectivityFileFailure(transferId: transferId, reason: reason)
        }
        connectivity.onSessionReady = { [weak self] in
            self?.downloads.reconcileRestoredTransfers()
            self?.player.flushOutbox()
        }
        connectivity.activate()
    }

    func syncNow() {
        sendInventory()
        player.flushOutbox()
    }

    func removeAllBooks() {
        player.unload()
        downloads.cancelAllTransfers()
        store.removeAll()
        sendInventory()
    }

    private func handle(_ message: WatchWireMessage) {
        switch message {
        case let .sendBook(transferId, manifest):
            downloads.startTransfer(transferId: transferId, manifest: manifest)
        case let .cancelTransfer(transferId, _):
            downloads.cancelTransfer(transferId: transferId)
        case let .removeBook(profileId, bookId):
            if player.currentManifest?.profileId == profileId && player.currentManifest?.bookId == bookId {
                player.unload()
            }
            store.removeBook(profileId: profileId, bookId: bookId)
            sendInventory()
        case .requestInventory:
            sendInventory()
            player.flushOutbox()
        case let .progressAck(operationIds, sessionIds):
            outbox.acknowledge(operationIds: operationIds, sessionIds: sessionIds)
        case let .ping(timestampMs):
            connectivity.send(.pong(timestampMs: timestampMs), highPriority: true)
        case .hello, .inventoryReport, .transferProgress, .progressBatch, .pong:
            break
        }
    }

    private func sendInventory() {
        let report = WatchWireMessage.inventoryReport(
            books: store.summaries,
            activeTransfers: Array(downloads.activeTransfers.values),
            freeStorageBytes: store.freeStorageBytes(),
            usedStorageBytes: store.usedStorageBytes()
        )
        connectivity.send(report, highPriority: true)
        connectivity.publishApplicationContext(report)
    }
}

final class WatchAppDelegate: NSObject, WKApplicationDelegate {
    weak var downloads: WatchDownloadManager?
    weak var connectivity: WatchConnectivityClient?

    func handle(_ backgroundTasks: Set<WKRefreshBackgroundTask>) {
        for task in backgroundTasks {
            if let urlTask = task as? WKURLSessionRefreshBackgroundTask,
               urlTask.sessionIdentifier == WatchDownloadManager.backgroundSessionIdentifier {
                downloads?.setBackgroundCompletionHandler {
                    urlTask.setTaskCompletedWithSnapshot(false)
                }
            } else if let wcTask = task as? WKWatchConnectivityRefreshBackgroundTask {
                if let connectivity {
                    connectivity.enqueueBackgroundTask(wcTask)
                } else {
                    wcTask.setTaskCompletedWithSnapshot(false)
                }
            } else {
                task.setTaskCompletedWithSnapshot(false)
            }
        }
    }
}

@main
struct LirelleWatchApp: App {
    @WKApplicationDelegateAdaptor(WatchAppDelegate.self) private var delegate
    @StateObject private var coordinator = WatchAppCoordinator()

    var body: some Scene {
        WindowGroup {
            NavigationStack(path: $coordinator.path) {
                WatchLibraryView(
                    store: coordinator.store,
                    downloads: coordinator.downloads,
                    player: coordinator.player,
                    onSync: { coordinator.syncNow() },
                    onOpenBook: { record in
                        coordinator.player.open(record: record, autoPlay: true)
                        coordinator.path.append(.player)
                    },
                    onOpenNowPlaying: { coordinator.path.append(.player) },
                    onOpenSettings: { coordinator.path.append(.settings) }
                )
                .navigationDestination(for: WatchRoute.self) { route in
                    switch route {
                    case .player:
                        WatchPlayerView(
                            player: coordinator.player,
                            store: coordinator.store,
                            onOpenChapters: { coordinator.path.append(.chapters) },
                            onOpenSpeed: { coordinator.path.append(.speed) },
                            onOpenSleep: { coordinator.path.append(.sleep) }
                        )
                    case .chapters:
                        WatchChaptersView(player: coordinator.player)
                    case .speed:
                        WatchSpeedView(player: coordinator.player)
                    case .sleep:
                        WatchSleepTimerView(player: coordinator.player)
                    case .settings:
                        WatchSettingsView(
                            store: coordinator.store,
                            onSync: { coordinator.syncNow() },
                            onDeleteAll: { coordinator.removeAllBooks() }
                        )
                    }
                }
            }
            .tint(WatchTheme.accent)
            .onAppear {
                delegate.downloads = coordinator.downloads
                delegate.connectivity = coordinator.connectivity
            }
        }
    }
}
