package app.tfdn.lirelle.ios

import androidx.compose.ui.window.ComposeUIViewController
import app.tfdn.lirelle.core.downloads.di.DownloadsProfileEntry
import app.tfdn.lirelle.ios.di.IosWatchProfileEntry
import kotlinx.coroutines.launch
import platform.UIKit.UIViewController
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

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
    val bridge = (IosAppHolder.graph.openProfiles.current.value?.component as? IosWatchProfileEntry)?.watchBridge()
    if (bridge != null) {
        IosAppHolder.appScope.launch { bridge.syncNow() }
    }
}

/** Notifies app-scoped foreground observers that the SwiftUI scene moved to the background. */
fun onAppHidden() {
    IosAppHolder.graph.signals.onHidden()
    IosAppHolder.graph.silentProfileRefresher.onHidden()
    IosAppHolder.graph.backgroundDownloads.onAppBackgrounded()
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
 * of [profileId] (when it is still the active profile) to run over cellular immediately, then invoking
 * [completion] on the main queue once the registry update settles.
 */
fun handleDownloadNowAction(profileId: String, completion: () -> Unit) {
    val open = IosAppHolder.graph.openProfiles.current.value
    val downloads = open
        ?.takeIf { profileId.isEmpty() || it.profileId == profileId }
        ?.let { (it.component as? DownloadsProfileEntry)?.downloadsQueue() }
    if (downloads == null) {
        dispatch_async(dispatch_get_main_queue(), completion)
        return
    }
    IosAppHolder.appScope.launch {
        try {
            downloads.allowAnyNetworkNow()
        } finally {
            dispatch_async(dispatch_get_main_queue(), completion)
        }
    }
}

/** Handles tapping a download notification to open the Downloads tab when [profileId] matches the active profile. */
fun handleOpenDownloadsFromNotification(profileId: String) {
    IosAppHolder.requestOpenDownloads(profileId)
}
