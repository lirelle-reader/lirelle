import SwiftUI

struct WatchLibraryView: View {
    @ObservedObject var store: WatchLibraryStore
    @ObservedObject var downloads: WatchDownloadManager
    @ObservedObject var player: WatchAudioPlayer
    let onSync: () -> Void
    let onOpenBook: (WatchStoredRecord) -> Void
    let onOpenNowPlaying: () -> Void
    let onOpenSettings: () -> Void

    var body: some View {
        List {
            if let active = player.currentManifest {
                Section {
                    Button(action: onOpenNowPlaying) {
                        HStack(spacing: 8) {
                            Image(systemName: player.isPlaying ? "waveform" : "play.circle.fill")
                                .foregroundStyle(WatchTheme.accent)
                            VStack(alignment: .leading, spacing: 1) {
                                Text("library_now_playing")
                                    .font(.caption2)
                                    .foregroundStyle(WatchTheme.accent)
                                Text(active.title)
                                    .font(.caption)
                                    .lineLimit(1)
                            }
                        }
                    }
                }
            }

            if !downloads.activeTransfers.isEmpty {
                Section("library_transfers_header") {
                    ForEach(Array(downloads.activeTransfers.values)) { transfer in
                        VStack(alignment: .leading, spacing: 4) {
                            Text(transfer.title.isEmpty ? transfer.bookId : transfer.title)
                                .font(.caption)
                                .lineLimit(1)
                            let ratio = transfer.totalBytes > 0
                                ? Double(transfer.bytesReceived) / Double(transfer.totalBytes)
                                : 0
                            ProgressView(value: min(max(ratio, 0), 1))
                                .tint(WatchTheme.accent)
                            HStack {
                                Text(String(format: NSLocalizedString("library_transfer_progress", comment: ""), Int((ratio * 100).rounded())))
                                    .font(.caption2)
                                    .foregroundStyle(WatchTheme.muted)
                                Spacer()
                                Button("library_cancel") {
                                    downloads.cancelTransfer(transferId: transfer.transferId)
                                }
                                .font(.caption2)
                                .foregroundStyle(.red)
                                .buttonStyle(.plain)
                            }
                        }
                    }
                }
            }

            if store.records.isEmpty {
                Section {
                    VStack(spacing: 6) {
                        Image(systemName: "books.vertical")
                            .font(.title3)
                            .foregroundStyle(WatchTheme.accent)
                        Text("library_empty_title")
                            .font(.headline)
                            .multilineTextAlignment(.center)
                        Text("library_empty_body")
                            .font(.caption2)
                            .foregroundStyle(WatchTheme.muted)
                            .multilineTextAlignment(.center)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 8)
                }
            } else {
                Section("library_books_header") {
                    ForEach(store.records.sorted { $0.updatedAtEpochMs > $1.updatedAtEpochMs }) { record in
                        Button {
                            onOpenBook(record)
                        } label: {
                            HStack(spacing: 8) {
                                bookThumbnail(for: record.manifest)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(record.manifest.title)
                                        .font(.caption.weight(.semibold))
                                        .foregroundStyle(WatchTheme.ink)
                                        .lineLimit(2)
                                    if let author = record.manifest.authors.first, !author.isEmpty {
                                        Text(author)
                                            .font(.caption2)
                                            .foregroundStyle(WatchTheme.muted)
                                            .lineLimit(1)
                                    }
                                    if record.durationMs > 0 {
                                        ProgressView(value: Double(record.positionMs), total: Double(record.durationMs))
                                            .tint(WatchTheme.accent)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Section {
                Button(action: onSync) {
                    Label("library_sync", systemImage: "arrow.triangle.2.circlepath")
                }
                Button(action: onOpenSettings) {
                    Label("library_settings", systemImage: "gearshape")
                }
            }
        }
        .navigationTitle("library_title")
    }

    @ViewBuilder
    private func bookThumbnail(for manifest: WatchBookManifest) -> some View {
        if let url = store.coverURL(for: manifest), let image = UIImage(contentsOfFile: url.path) {
            Image(uiImage: image)
                .resizable()
                .scaledToFill()
                .frame(width: 34, height: 34)
                .clipShape(RoundedRectangle(cornerRadius: 6))
        } else {
            RoundedRectangle(cornerRadius: 6)
                .fill(WatchTheme.primary)
                .frame(width: 34, height: 34)
                .overlay(
                    Image(systemName: manifest.kind == .mediaOverlay ? "book.closed.fill" : "headphones")
                        .font(.caption)
                        .foregroundStyle(WatchTheme.accent)
                )
        }
    }
}
