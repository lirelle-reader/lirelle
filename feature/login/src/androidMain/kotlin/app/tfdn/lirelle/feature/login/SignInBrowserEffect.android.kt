package app.tfdn.lirelle.feature.login

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.browser.auth.AuthTabIntent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

@Composable
internal actual fun SignInBrowserEffect(viewModel: SignInViewModel, ephemeral: Boolean) {
    val context = LocalContext.current
    // Registered under a saved key: the answer still finds its way here when the activity,
    // or the whole process, was recreated while the browser was in front.
    val contract = remember { AuthTabIntent.AuthenticateUserResultContract() }
    val launcher = rememberLauncherForActivityResult(contract) { result ->
        // What was opened decides how the answer reads, not what the browser can do by now.
        // Only a view model that opened nothing, after the process was killed with the
        // browser in front, has to ask the browser again.
        val fromAuthTab = viewModel.openedInAuthTab ?: (authTabBrowser(context) != null)
        authTabResultOf(result.resultCode, result.resultUri?.toString(), fromAuthTab)
            ?.let(viewModel::onAuthTabResult)
    }
    LaunchedEffect(viewModel, launcher) {
        viewModel.browserUrls.collect { start ->
            val browser = authTabBrowser(context)
            if (openForSignIn(launcher, start, browser)) {
                viewModel.onBrowserOpened(authTab = browser != null)
            } else {
                viewModel.onBrowserUnavailable()
            }
        }
    }
}
