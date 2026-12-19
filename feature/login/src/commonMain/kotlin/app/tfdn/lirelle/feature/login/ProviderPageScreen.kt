package app.tfdn.lirelle.feature.login

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tfdn.lirelle.core.network.UserAgent
import app.tfdn.lirelle.feature.login.resources.Res
import app.tfdn.lirelle.feature.login.resources.provider_page_close
import org.jetbrains.compose.resources.stringResource

/**
 * The page of a provider that signs in through a WebView of the app, over the sign-in step whose view model holds
 * it ([SignInViewModel.providerPage]). When there is none — it ended, or the process was stopped while it was open
 * and the attempt is lost — [onClose] is asked: the sign-in step shows again.
 *
 * @param signInStep what holds the sign-in step's view model: the step under this screen.
 * @param purpose and [again] as the sign-in step was given them.
 */
@Composable
fun ProviderPageRoute(
    signInStep: ViewModelStoreOwner,
    onClose: () -> Unit,
    purpose: SignInPurpose = SignInPurpose.First,
    again: ProfileLabel? = null,
    closeSignal: Int = 0,
) {
    val viewModel = signInViewModel(purpose, again, signInStep)
    val page by viewModel.providerPage.page.collectAsStateWithLifecycle()
    val close by rememberUpdatedState(onClose)
    val initialCloseSignal = remember { closeSignal }
    LaunchedEffect(closeSignal) {
        if (closeSignal != initialCloseSignal) {
            viewModel.providerPage.end(ProviderPageEnd.Closed)
        }
    }
    LaunchedEffect(page == null) {
        if (page == null) close()
    }
    val cookies = remember { ProviderPageCookies(platformWebCookies()) }
    page?.let { ProviderPageScreen(it, cookies, viewModel.userAgent, onEnd = viewModel.providerPage::end) }
}

/**
 * The provider's [page] in a WebView, under a bar that names the provider and the host of the page shown, and
 * closes it. The system's Back closes it too: the WebView's own history is not walked back, a sign-in begun again
 * starts from the provider's first page.
 *
 * Every cookie and the pages' storage are removed ([cookies]) before the page opens — an attempt the process lost
 * may have left some — and whenever it ends, the server's session taken first once its page is reached, and handed
 * over with [onEnd]; then once more when the WebView is let go of, however the page ended. The provider's own
 * session goes too: kept, it would sign the next account added on that server in as the same one, without asking,
 * and stay on the device.
 *
 * The WebView names itself as a browser does, Lirelle's name and version added at the end ([userAgent]): the
 * provider's pages are served as to a browser, and the server's and the provider's logs say which app signed in.
 */
@Composable
internal fun ProviderPageScreen(
    page: ProviderPage,
    cookies: ProviderPageCookies,
    userAgent: UserAgent,
    onEnd: (ProviderPageEnd) -> Unit,
    modifier: Modifier = Modifier,
) {
    val end by rememberUpdatedState(onEnd)
    val close = remember(page, cookies) {
        {
            cookies.forgetAll()
            end(ProviderPageEnd.Closed)
        }
    }
    var host by remember(page) { mutableStateOf(pageHost(page.address).orEmpty()) }
    PlatformBackHandler(onBack = close)
    Column(modifier = modifier.fillMaxSize().safeDrawingPadding()) {
        ProviderPageBar(page.providerName, host, onClose = close)
        ProviderWebView(
            page = page,
            cookies = cookies,
            userAgent = userAgent,
            onOutcome = { outcome -> end(cookies.endOn(outcome, page.serverUrl)) },
            onGone = close,
            onPage = { url -> pageHost(url)?.let { host = it } },
            modifier = Modifier.fillMaxWidth().weight(1f),
        )
    }
}

/** Platform embedded web view hosting a provider's sign-in flow. */
@Composable
internal expect fun ProviderWebView(
    page: ProviderPage,
    cookies: ProviderPageCookies,
    userAgent: UserAgent,
    onOutcome: (ProviderPageOutcome) -> Unit,
    onGone: () -> Unit,
    onPage: (String) -> Unit,
    modifier: Modifier = Modifier,
)

/**
 * The provider's name, the host of the page shown under it — whole, on as many lines as it needs: it tells the user
 * whose page asks for their password — and the button that closes the page, named for a screen reader.
 */
@Composable
private fun ProviderPageBar(providerName: String, host: String, onClose: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = BarHeight)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(Res.string.provider_page_close),
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Text(
                text = providerName,
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
                style = MaterialTheme.typography.titleMedium,
            )
            if (host.isNotEmpty()) {
                Text(
                    text = host,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private val BarHeight = 56.dp

/**
 * The agent of the provider's WebView: its own ([default]), which pages and providers expect from a browser, with
 * the app's name and version added: `… Chrome/142.0 Mobile Safari/537.36 Lirelle/0.7.0`.
 */
internal fun providerUserAgent(default: String, userAgent: UserAgent): String = "$default ${userAgent.app}"
