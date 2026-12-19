@file:OptIn(ExperimentalForeignApi::class)

package app.tfdn.lirelle.core.session

import kotlin.coroutines.resume
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.AuthenticationServices.ASPresentationAnchor
import platform.AuthenticationServices.ASWebAuthenticationPresentationContextProvidingProtocol
import platform.AuthenticationServices.ASWebAuthenticationSession
import platform.AuthenticationServices.ASWebAuthenticationSessionErrorCodeCanceledLogin
import platform.AuthenticationServices.ASWebAuthenticationSessionErrorDomain
import platform.Foundation.NSError
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UISceneActivationStateForegroundActive
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/** Outcome of an iOS OIDC browser sign-in via `ASWebAuthenticationSession`. */
sealed interface WebAuthResult {
    /** The identity provider redirected back to [url] matching the requested callback scheme. */
    data class Redirected(val url: String) : WebAuthResult

    /** The user dismissed the authentication sheet before completing sign-in. */
    data object Cancelled : WebAuthResult

    /** The session could not start or failed with an OS/authentication error. */
    data class Failed(val reason: String? = null) : WebAuthResult
}

private val CallbackSchemePattern = Regex("^[A-Za-z][A-Za-z0-9+.-]*$")
private val AllowedAuthSchemes = setOf("http", "https")

/**
 * Launches an `ASWebAuthenticationSession` on the main thread for OIDC sign-in and awaits the
 * callback URL matching [callbackScheme].
 */
class IosWebAuthSession(private val prefersEphemeralSession: Boolean = false) {

    /**
     * Opens [url] in an authentication sheet expecting a redirect to [callbackScheme].
     * Returns [WebAuthResult.Failed] immediately when [url] or [callbackScheme] is invalid.
     */
    suspend fun authenticate(url: String, callbackScheme: String): WebAuthResult {
        val nsUrl = NSURL.URLWithString(url)?.takeIf {
            it.scheme?.lowercase() in AllowedAuthSchemes && !it.host.isNullOrBlank()
        } ?: return WebAuthResult.Failed("invalid_url")
        if (callbackScheme.isBlank()) return WebAuthResult.Failed("blank_callback_scheme")
        if (!CallbackSchemePattern.matches(callbackScheme)) return WebAuthResult.Failed("invalid_callback_scheme")

        return withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { continuation ->
                // ASWebAuthenticationSession holds presentationContextProvider weakly, so keep a strong ref.
                val provider = KeyWindowPresentationProvider()
                val session = ASWebAuthenticationSession(
                    uRL = nsUrl,
                    callbackURLScheme = callbackScheme,
                ) { callbackUrl: NSURL?, error: NSError? ->
                    // Keep `provider` alive until completion fires.
                    provider.hashCode()
                    if (!continuation.isActive) return@ASWebAuthenticationSession
                    val result = when {
                        callbackUrl != null -> WebAuthResult.Redirected(callbackUrl.absoluteString.orEmpty())
                        error?.domain == ASWebAuthenticationSessionErrorDomain &&
                            error?.code == ASWebAuthenticationSessionErrorCodeCanceledLogin -> WebAuthResult.Cancelled
                        else -> WebAuthResult.Failed(error?.localizedDescription)
                    }
                    continuation.resume(result)
                }
                session.presentationContextProvider = provider
                session.prefersEphemeralWebBrowserSession = prefersEphemeralSession
                continuation.invokeOnCancellation {
                    dispatch_async(dispatch_get_main_queue()) {
                        session.cancel()
                    }
                }
                if (!session.start() && continuation.isActive) {
                    continuation.resume(WebAuthResult.Failed("session_start_failed"))
                }
            }
        }
    }
}

private class KeyWindowPresentationProvider :
    NSObject(),
    ASWebAuthenticationPresentationContextProvidingProtocol {

    override fun presentationAnchorForWebAuthenticationSession(
        session: ASWebAuthenticationSession,
    ): ASPresentationAnchor = activeKeyWindow() ?: UIWindow()
}

private fun activeKeyWindow(): UIWindow? {
    val scenes = UIApplication.sharedApplication.connectedScenes
    val activeScene = scenes.firstOrNull { scene ->
        scene is UIWindowScene && scene.activationState == UISceneActivationStateForegroundActive
    } as? UIWindowScene
    val windows = activeScene?.windows.orEmpty().filterIsInstance<UIWindow>()
    return windows.firstOrNull { it.isKeyWindow() } ?: windows.firstOrNull()
}
