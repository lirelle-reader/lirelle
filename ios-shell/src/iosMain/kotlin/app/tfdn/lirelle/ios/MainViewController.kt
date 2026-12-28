package app.tfdn.lirelle.ios

import androidx.compose.ui.window.ComposeUIViewController
import app.tfdn.lirelle.core.downloads.di.DownloadsProfileEntry
import kotlinx.coroutines.launch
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

/**
 * Forwards `UIApplicationDelegate.application(_:handleEventsForBackgroundURLSession:completionHandler:)`
 * so the shared background `NSURLSession` is recreated and the system completion handler is invoked once
 * all pending background download events have been delivered.
 */
fun handleBackgroundUrlSessionEvents(identifier: String, completionHandler: () -> Unit) {
    IosAppHolder.graph.backgroundDownloads.registerBackgroundEventsCompletionHandler(
        sessionIdentifier = identifier,
        completionHandler = completionHandler,
    )
}

/**
 * Handles the "Download now" notification action on the Wi-Fi wait notice, allowing queued downloads
 * of [profileId] (when it is still the active profile) to run over cellular immediately.
 */
fun handleDownloadNowAction(profileId: String) {
    val open = IosAppHolder.graph.openProfiles.current.value ?: return
    if (profileId.isNotEmpty() && open.profileId != profileId) return
    val downloads = (open.component as? DownloadsProfileEntry)?.downloadsQueue() ?: return
    IosAppHolder.appScope.launch {
        downloads.allowAnyNetworkNow()
    }
}

/** Handles tapping a download notification to open the Downloads tab when [profileId] matches the active profile. */
fun handleOpenDownloadsFromNotification(profileId: String) {
    IosAppHolder.requestOpenDownloads(profileId)
}
