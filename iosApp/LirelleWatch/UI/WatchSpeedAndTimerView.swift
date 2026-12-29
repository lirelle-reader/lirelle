import SwiftUI

struct WatchSpeedView: View {
    @ObservedObject var player: WatchAudioPlayer
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        List(WatchAudioPlayer.speedOptions, id: \.self) { speed in
            let selected = abs(player.playbackRate - speed) < 0.01
            Button {
                player.setSpeed(speed)
                dismiss()
            } label: {
                HStack {
                    Text(WatchTheme.formatSpeed(speed))
                        .foregroundStyle(selected ? WatchTheme.accent : WatchTheme.ink)
                    Spacer()
                    if selected {
                        Image(systemName: "checkmark")
                            .foregroundStyle(WatchTheme.accent)
                    }
                }
            }
        }
        .navigationTitle("speed_title")
    }
}

struct WatchSleepTimerView: View {
    @ObservedObject var player: WatchAudioPlayer
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        List {
            Button {
                player.setSleepTimer(.off)
                dismiss()
            } label: {
                HStack {
                    Text("sleep_off")
                    Spacer()
                    if player.sleepTimer.mode == .off {
                        Image(systemName: "checkmark").foregroundStyle(WatchTheme.accent)
                    }
                }
            }
            ForEach(WatchAudioPlayer.sleepMinuteOptions, id: \.self) { minutes in
                Button {
                    player.setSleepTimer(.duration(minutes: minutes))
                    dismiss()
                } label: {
                    HStack {
                        Text(String(format: NSLocalizedString("sleep_minutes", comment: ""), minutes))
                        Spacer()
                        if player.sleepTimer.mode == .duration(minutes: minutes) {
                            Image(systemName: "checkmark").foregroundStyle(WatchTheme.accent)
                        }
                    }
                }
            }
            Button {
                player.setSleepTimer(.endOfChapter)
                dismiss()
            } label: {
                HStack {
                    Text("sleep_end_of_chapter")
                    Spacer()
                    if player.sleepTimer.mode == .endOfChapter {
                        Image(systemName: "checkmark").foregroundStyle(WatchTheme.accent)
                    }
                }
            }
        }
        .navigationTitle("sleep_title")
    }
}
