import SwiftUI
import LirelleKit

@main
struct LirelleApp: App {
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            ContentView()
                .onOpenURL { url in
                    MainViewControllerKt.handleOpenUrl(url: url.absoluteString)
                }
                .onChange(of: scenePhase) { _, newPhase in
                    switch newPhase {
                    case .active:
                        MainViewControllerKt.onAppShown()
                    case .background:
                        MainViewControllerKt.onAppHidden()
                    default:
                        break
                    }
                }
        }
    }
}
