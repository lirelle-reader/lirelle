package app.tfdn.lirelle.feature.login

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import app.tfdn.lirelle.core.designsystem.LirelleTheme
import app.tfdn.lirelle.core.network.LoginOptions
import app.tfdn.lirelle.core.network.OidcProvider

@Preview(name = "Phone", widthDp = 411, heightDp = 891)
@Preview(name = "Tablet", widthDp = 1000, heightDp = 700)
@Composable
private fun ServerScreenPreview() {
    LirelleTheme {
        ServerScreen(
            state = ServerUiState(address = "books.example.com"),
            onAddressChange = {},
            onContinue = {},
            onCleartextConfirmed = {},
            onCleartextDismissed = {},
        )
    }
}

@Preview(name = "Phone", widthDp = 411, heightDp = 891)
@Preview(name = "Tablet", widthDp = 1000, heightDp = 700)
@Composable
private fun SignInScreenPreview() {
    LirelleTheme {
        SignInScreen(
            state = SignInUiState(
                serverUrl = "https://books.example.com",
                isLoadingOptions = false,
                options = LoginOptions(
                    passwordEnabled = true,
                    oidcProviders = listOf(OidcProvider("authentik", "Authentik", "client", "openid")),
                ),
            ),
            onUsernameChange = {},
            onPasswordChange = {},
            onSignIn = {},
            onOidc = {},
            onChangeServer = {},
            onRetry = {},
        )
    }
}
