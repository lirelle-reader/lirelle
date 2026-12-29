import SwiftUI

struct WatchPlayerView: View {
    @ObservedObject var player: WatchAudioPlayer
    let store: WatchLibraryStore
    let onOpenChapters: () -> Void
    let onOpenSpeed: () -> Void
    let onOpenSleep: () -> Void

    var body: some View {
        if let manifest = player.currentManifest {
            VStack(spacing: 4) {
                VStack(spacing: 1) {
                    Text(manifest.title)
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(WatchTheme.ink)
                        .lineLimit(2)
                        .multilineTextAlignment(.center)
                    if let subtitle = currentSubtitle(for: manifest) {
                        Text(subtitle)
                            .font(.system(size: 11))
                            .foregroundStyle(WatchTheme.muted)
                            .lineLimit(1)
                    }
                }

                if player.durationMs > 0 {
                    VStack(spacing: 1) {
                        ProgressView(value: Double(player.positionMs), total: Double(player.durationMs))
                            .tint(WatchTheme.accent)
                        HStack {
                            Text(WatchTheme.formatDuration(ms: player.positionMs))
                            Spacer()
                            Text(WatchTheme.formatDuration(ms: player.durationMs))
                        }
                        .font(.system(size: 9, design: .monospaced))
                        .foregroundStyle(WatchTheme.muted)
                    }
                    .padding(.horizontal, 4)
                }

                HStack(spacing: 16) {
                    Button {
                        player.skipBack()
                    } label: {
                        Image(systemName: "gobackward.\(manifest.skipBackSeconds)")
                            .font(.body)
                    }
                    .accessibilityLabel(String(format: NSLocalizedString("player_skip_back", comment: ""), manifest.skipBackSeconds))
                    .buttonStyle(.plain)

                    Button {
                        player.togglePlayPause()
                    } label: {
                        Image(systemName: player.isPlaying ? "pause.circle.fill" : "play.circle.fill")
                            .font(.system(size: 36))
                            .foregroundStyle(WatchTheme.accent)
                    }
                    .accessibilityLabel(NSLocalizedString(player.isPlaying ? "player_pause" : "player_play", comment: ""))
                    .buttonStyle(.plain)

                    Button {
                        player.skipForward()
                    } label: {
                        Image(systemName: "goforward.\(manifest.skipForwardSeconds)")
                            .font(.body)
                    }
                    .accessibilityLabel(String(format: NSLocalizedString("player_skip_forward", comment: ""), manifest.skipForwardSeconds))
                    .buttonStyle(.plain)
                }

                Spacer(minLength: 0)

                HStack(spacing: 6) {
                    Button(action: onOpenChapters) {
                        Image(systemName: "list.bullet")
                            .font(.caption)
                            .foregroundStyle(WatchTheme.ink)
                            .frame(maxWidth: .infinity, minHeight: 28)
                            .background(WatchTheme.surface, in: Capsule())
                    }
                    .accessibilityLabel(NSLocalizedString("player_chapters", comment: ""))
                    .buttonStyle(.plain)

                    Button(action: onOpenSpeed) {
                        Text(WatchTheme.formatSpeed(player.playbackRate))
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(WatchTheme.ink)
                            .frame(maxWidth: .infinity, minHeight: 28)
                            .background(WatchTheme.surface, in: Capsule())
                    }
                    .buttonStyle(.plain)

                    Button(action: onOpenSleep) {
                        Image(systemName: player.sleepTimer.isActive ? "moon.fill" : "moon")
                            .font(.caption)
                            .foregroundStyle(player.sleepTimer.isActive ? WatchTheme.accent : WatchTheme.ink)
                            .frame(maxWidth: .infinity, minHeight: 28)
                            .background(WatchTheme.surface, in: Capsule())
                    }
                    .accessibilityLabel(NSLocalizedString("player_sleep_timer", comment: ""))
                    .buttonStyle(.plain)
                }

                if let error = player.loadError {
                    Text(error)
                        .font(.caption2)
                        .foregroundStyle(.red)
                        .multilineTextAlignment(.center)
                }
            }
            .padding(.horizontal, 6)
            .padding(.bottom, 2)
            .focusable()
            .digitalCrownRotation(
                $player.volumeLevel,
                from: 0.0,
                through: 1.0,
                by: 0.05,
                sensitivity: .medium,
                isContinuous: false,
                isHapticFeedbackEnabled: true
            )
            .containerBackground(WatchTheme.primary.gradient, for: .navigation)
        } else {
            Text("player_no_book")
                .foregroundStyle(WatchTheme.muted)
        }
    }

    private func currentSubtitle(for manifest: WatchBookManifest) -> String? {
        if let idx = player.currentChapterIndex, manifest.chapters.indices.contains(idx) {
            return manifest.chapters[idx].title
        }
        return manifest.authors.first
    }
}
