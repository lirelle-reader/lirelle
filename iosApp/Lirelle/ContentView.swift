import SwiftUI
import UIKit
import LirelleKit

struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

struct ContentView: View {
    @State private var statusBarHidden = false

    var body: some View {
        ComposeView()
            .ignoresSafeArea()
            .statusBarHidden(statusBarHidden)
            .persistentSystemOverlays(statusBarHidden ? .hidden : .automatic)
            .onReceive(
                NotificationCenter.default.publisher(for: Notification.Name("LirelleStatusBarHiddenChanged"))
            ) { notification in
                statusBarHidden = (notification.userInfo?["hidden"] as? Bool) ?? false
            }
    }
}
