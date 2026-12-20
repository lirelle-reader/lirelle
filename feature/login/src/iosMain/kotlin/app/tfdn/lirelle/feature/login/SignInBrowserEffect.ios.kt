package app.tfdn.lirelle.feature.login

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import app.tfdn.lirelle.core.session.IosWebAuthSession
import app.tfdn.lirelle.core.session.WebAuthResult

@Composable
internal actual fun SignInBrowserEffect(viewModel: SignInViewModel, ephemeral: Boolean) {
    LaunchedEffect(viewModel, ephemeral) {
        val session = IosWebAuthSession(prefersEphemeralSession = ephemeral)
        viewModel.browserUrls.collect { start ->
            val callbackScheme = start.redirectScheme
            if (callbackScheme == null) {
                viewModel.onBrowserUnavailable()
                return@collect
            }
            viewModel.onBrowserOpened(authTab = true)
            when (val result = session.authenticate(url = start.url, callbackScheme = callbackScheme)) {
                is WebAuthResult.Redirected -> viewModel.onAuthTabResult(AuthTabResult.Redirected(result.url))
                WebAuthResult.Cancelled -> viewModel.onAuthTabResult(AuthTabResult.Cancelled)
                is WebAuthResult.Failed -> viewModel.onBrowserUnavailable()
            }
        }
    }
}
