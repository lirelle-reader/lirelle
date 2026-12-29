import SwiftUI

enum WatchTheme {
    static let background = Color(red: 0.07, green: 0.08, blue: 0.13)
    static let surface = Color(red: 0.12, green: 0.14, blue: 0.22)
    static let primary = Color(red: 0.122, green: 0.165, blue: 0.333) // #1F2A55
    static let accent = Color(red: 0.949, green: 0.710, blue: 0.267)  // #F2B544
    static let ink = Color(red: 0.984, green: 0.973, blue: 0.945)     // #FBF8F1
    static let muted = Color(red: 0.69, green: 0.72, blue: 0.80)

    static func formatDuration(ms: Int64) -> String {
        let totalSeconds = max(0, Int(ms / 1000))
        let hours = totalSeconds / 3600
        let minutes = (totalSeconds % 3600) / 60
        let seconds = totalSeconds % 60
        if hours > 0 {
            return String(format: "%d:%02d:%02d", hours, minutes, seconds)
        }
        return String(format: "%d:%02d", minutes, seconds)
    }

    static func formatSpeed(_ speed: Float) -> String {
        if abs(speed - speed.rounded()) < 0.01 {
            return String(format: "%.0f×", speed)
        }
        if abs(speed * 10 - (speed * 10).rounded()) < 0.01 {
            return String(format: "%.1f×", speed)
        }
        return String(format: "%.2f×", speed)
    }
}
