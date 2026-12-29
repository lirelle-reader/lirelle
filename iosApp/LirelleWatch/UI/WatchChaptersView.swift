import SwiftUI

struct WatchChaptersView: View {
    @ObservedObject var player: WatchAudioPlayer
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        List {
            let chapters = player.currentManifest?.chapters ?? []
            if chapters.isEmpty {
                Text("chapters_empty")
                    .foregroundStyle(WatchTheme.muted)
            } else {
                ForEach(Array(chapters.enumerated()), id: \.offset) { idx, chapter in
                    let isCurrent = player.currentChapterIndex == idx
                    Button {
                        player.jumpToChapter(chapter)
                        dismiss()
                    } label: {
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(chapter.title)
                                    .font(.caption.weight(isCurrent ? .bold : .regular))
                                    .foregroundStyle(isCurrent ? WatchTheme.accent : WatchTheme.ink)
                                    .lineLimit(2)
                                Text(WatchTheme.formatDuration(ms: chapter.startMs))
                                    .font(.system(size: 10, design: .monospaced))
                                    .foregroundStyle(WatchTheme.muted)
                            }
                            Spacer()
                            if isCurrent {
                                Image(systemName: "waveform")
                                    .font(.caption2)
                                    .foregroundStyle(WatchTheme.accent)
                            }
                        }
                    }
                }
            }
        }
        .navigationTitle("chapters_title")
    }
}
