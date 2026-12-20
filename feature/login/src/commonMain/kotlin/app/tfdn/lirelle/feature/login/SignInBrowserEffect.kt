package app.tfdn.lirelle.feature.login

import androidx.compose.runtime.Composable

/**
 * Watches [SignInViewModel.browserUrls] and launches the platform's authentication browser session
 * (Auth Tab / Custom Tab on Android, `ASWebAuthenticationSession` on iOS), reporting outcomes back
 * to [viewModel].
 */
@Composable
internal expect fun SignInBrowserEffect(viewModel: SignInViewModel, ephemeral: Boolean = false)
