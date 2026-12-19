package app.tfdn.lirelle.core.ui

import androidx.compose.runtime.Composable
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.ui.resources.Res
import app.tfdn.lirelle.core.ui.resources.library_error_not_found
import app.tfdn.lirelle.core.ui.resources.library_error_server_failed
import app.tfdn.lirelle.core.ui.resources.library_error_unexpected
import app.tfdn.lirelle.core.ui.resources.library_error_unreachable
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The string resource shown for [this] error on library screens. Raw server messages are never shown. */
fun ApiError.libraryMessageStringRes(): StringResource = when (this) {
    ApiError.ServerUnreachable -> Res.string.library_error_unreachable
    ApiError.NotFound, is ApiError.Moved -> Res.string.library_error_not_found
    ApiError.ServerFailed -> Res.string.library_error_server_failed
    else -> Res.string.library_error_unexpected
}

/** The sentence shown for [this] error on library screens. Raw server messages are never shown. */
@Composable
fun ApiError.libraryMessage(): String = stringResource(libraryMessageStringRes())

/** Retrying cannot bring back something that no longer exists. */
val ApiError.canRetry: Boolean get() = this != ApiError.NotFound && this !is ApiError.Moved

/** The device could not reach the server at all: the "No network" state, not an error of the server. */
val ApiError.isNoNetwork: Boolean get() = this == ApiError.ServerUnreachable
