import SwiftUI

struct WatchSettingsView: View {
    @ObservedObject var store: WatchLibraryStore
    let onSync: () -> Void
    let onDeleteAll: () -> Void
    @State private var confirmClear = false

    private var appVersion: String {
        Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "0.1.0"
    }

    var body: some View {
        List {
            Section("settings_storage") {
                Text(String(format: NSLocalizedString("settings_used", comment: ""), formatBytes(store.usedStorageBytes())))
                    .font(.caption)
                Text(String(format: NSLocalizedString("settings_free", comment: ""), formatBytes(store.freeStorageBytes())))
                    .font(.caption)
                    .foregroundStyle(WatchTheme.muted)
            }
            Section {
                Button(action: onSync) {
                    Label("settings_sync_now", systemImage: "arrow.triangle.2.circlepath")
                }
                Button(role: .destructive) {
                    confirmClear = true
                } label: {
                    Label("settings_delete_all", systemImage: "trash")
                }
            }
            Section {
                Text(String(format: NSLocalizedString("settings_version", comment: ""), appVersion))
                    .font(.caption2)
                    .foregroundStyle(WatchTheme.muted)
            }
        }
        .navigationTitle("settings_title")
        .confirmationDialog("settings_delete_all_confirm", isPresented: $confirmClear, titleVisibility: .visible) {
            Button("settings_remove", role: .destructive) {
                onDeleteAll()
            }
            Button("settings_cancel", role: .cancel) {}
        }
    }

    private func formatBytes(_ bytes: Int64) -> String {
        let formatter = ByteCountFormatter()
        formatter.countStyle = .file
        return formatter.string(fromByteCount: max(0, bytes))
    }
}
