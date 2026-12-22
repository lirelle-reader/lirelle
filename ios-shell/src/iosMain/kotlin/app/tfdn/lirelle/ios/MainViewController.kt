package app.tfdn.lirelle.ios

import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

/** Entry point called from SwiftUI (`ContentView.swift`) to host the Compose Multiplatform UI. */
@Suppress("FunctionName") // Standard Compose Multiplatform iOS entry-point convention.
fun MainViewController(): UIViewController = ComposeUIViewController {
    LirelleIosRoot(IosAppHolder)
}

/** Forwards an incoming `app.tfdn.lirelle://` OIDC redirect URL from SwiftUI `onOpenURL`. */
fun handleOpenUrl(url: String) {
    IosAppHolder.graph.oidcRedirects.deliver(url)
}

/** Notifies app-scoped foreground observers that the SwiftUI scene became active. */
fun onAppShown() {
    IosAppHolder.graph.signals.onShown()
    IosAppHolder.graph.silentProfileRefresher.onShown()
}

/** Notifies app-scoped foreground observers that the SwiftUI scene moved to the background. */
fun onAppHidden() {
    IosAppHolder.graph.signals.onHidden()
    IosAppHolder.graph.silentProfileRefresher.onHidden()
}
