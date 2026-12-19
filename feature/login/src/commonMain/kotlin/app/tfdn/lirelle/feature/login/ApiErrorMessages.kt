package app.tfdn.lirelle.feature.login

import androidx.compose.runtime.Composable
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.SignInIdentifier
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.feature.login.resources.Res
import app.tfdn.lirelle.feature.login.resources.error_account_locked
import app.tfdn.lirelle.feature.login.resources.error_browser_unavailable
import app.tfdn.lirelle.feature.login.resources.error_default_password
import app.tfdn.lirelle.feature.login.resources.error_invalid_credentials
import app.tfdn.lirelle.feature.login.resources.error_invalid_email_credentials
import app.tfdn.lirelle.feature.login.resources.error_key_refused
import app.tfdn.lirelle.feature.login.resources.error_oidc_cancelled
import app.tfdn.lirelle.feature.login.resources.error_oidc_refused
import app.tfdn.lirelle.feature.login.resources.error_server_failed
import app.tfdn.lirelle.feature.login.resources.error_server_too_old
import app.tfdn.lirelle.feature.login.resources.error_server_too_old_audiobookshelf
import app.tfdn.lirelle.feature.login.resources.error_server_too_old_kavita
import app.tfdn.lirelle.feature.login.resources.error_server_unreachable
import app.tfdn.lirelle.feature.login.resources.error_session_expired
import app.tfdn.lirelle.feature.login.resources.error_sign_in_refused
import app.tfdn.lirelle.feature.login.resources.error_too_many_attempts
import app.tfdn.lirelle.feature.login.resources.error_unencrypted_sign_in_page
import app.tfdn.lirelle.feature.login.resources.error_unexpected
import app.tfdn.lirelle.feature.login.resources.error_unknown_server
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private const val SecondsPerMinute = 60

/** Whole minutes to wait, rounded up, never less than one. */
internal fun lockedMinutes(retryAfterSeconds: Long): Int =
    ((retryAfterSeconds + SecondsPerMinute - 1) / SecondsPerMinute).coerceAtLeast(1).toInt()

/** Wrong credentials, naming what the server takes with the password. */
private val SignInIdentifier.invalidCredentials: StringResource
    get() = when (this) {
        SignInIdentifier.Username -> Res.string.error_invalid_credentials
        SignInIdentifier.Email -> Res.string.error_invalid_email_credentials
    }

/** A server too old, naming its kind where the app knows a minimum version for it. */
private val ServerKind.tooOld: StringResource
    get() = when (this) {
        ServerKind.Kavita -> Res.string.error_server_too_old_kavita
        ServerKind.Audiobookshelf -> Res.string.error_server_too_old_audiobookshelf
        // No minimum is checked for these: a sentence that names no kind, should one ever be.
        ServerKind.BookOrbit, ServerKind.Komga -> Res.string.error_server_too_old
    }

/**
 * The localised sentence shown for [this] error. Raw server messages are never shown.
 *
 * @param identifier what the server takes with the password, which wrong credentials name.
 */
@Composable
fun ApiError.message(identifier: SignInIdentifier = SignInIdentifier.Username): String = when (this) {
    ApiError.InvalidCredentials -> stringResource(identifier.invalidCredentials)
    is ApiError.AccountLocked -> {
        val minutes = lockedMinutes(retryAfterSeconds)
        pluralStringResource(Res.plurals.error_account_locked, minutes, minutes)
    }
    is ApiError.ServerTooOld -> stringResource(kind.tooOld, version, minimum)
    else -> stringResource(plainMessage)
}

/** The sentence of an error that says nothing more than what it is; [message] words the others itself. */
private val ApiError.plainMessage: StringResource
    get() = when (this) {
        ApiError.ServerUnreachable -> Res.string.error_server_unreachable
        ApiError.UnknownServer -> Res.string.error_unknown_server
        ApiError.TooManyAttempts -> Res.string.error_too_many_attempts
        ApiError.DefaultPasswordMustChange -> Res.string.error_default_password
        ApiError.OidcCancelled -> Res.string.error_oidc_cancelled
        ApiError.OidcRefused -> Res.string.error_oidc_refused
        ApiError.SignInRefused -> Res.string.error_sign_in_refused
        ApiError.UnencryptedSignInPage -> Res.string.error_unencrypted_sign_in_page
        ApiError.KeyRefused -> Res.string.error_key_refused
        ApiError.BrowserUnavailable -> Res.string.error_browser_unavailable
        ApiError.SessionExpired -> Res.string.error_session_expired
        ApiError.ServerFailed -> Res.string.error_server_failed
        // Wrong credentials, a locked account and a server too old are worded by [message], with what they carry.
        ApiError.NotFound, is ApiError.Moved, ApiError.Unexpected, ApiError.InvalidCredentials,
        is ApiError.AccountLocked, is ApiError.ServerTooOld -> Res.string.error_unexpected
    }
