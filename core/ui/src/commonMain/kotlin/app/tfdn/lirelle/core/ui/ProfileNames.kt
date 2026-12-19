package app.tfdn.lirelle.core.ui

import androidx.compose.runtime.Composable
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.ui.resources.Res
import app.tfdn.lirelle.core.ui.resources.profile_label
import app.tfdn.lirelle.core.ui.resources.server_kind_audiobookshelf
import app.tfdn.lirelle.core.ui.resources.server_kind_bookorbit
import app.tfdn.lirelle.core.ui.resources.server_kind_kavita
import app.tfdn.lirelle.core.ui.resources.server_kind_komga
import app.tfdn.lirelle.core.ui.resources.sign_in_needed_key_message
import app.tfdn.lirelle.core.ui.resources.sign_in_needed_message
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The name of a kind of server, in words. The one place it is given: the sign-in screens, the profile button
 * and the list of profiles all name a profile's kind from here.
 */
val ServerKind.nameStringRes: StringResource
    get() = when (this) {
        ServerKind.BookOrbit -> Res.string.server_kind_bookorbit
        ServerKind.Komga -> Res.string.server_kind_komga
        ServerKind.Kavita -> Res.string.server_kind_kavita
        ServerKind.Audiobookshelf -> Res.string.server_kind_audiobookshelf
    }

/**
 * What is said of a profile of this kind whose server no longer takes its sign-in, "%1$s" being the profile as
 * [profileLine] names it: a session expired for BookOrbit and Audiobookshelf, whose sessions are renewed by
 * tokens, a key no longer valid for Komga and Kavita, whose keys never expire.
 */
val ServerKind.signInNeededMessageStringRes: StringResource
    get() = when (this) {
        ServerKind.BookOrbit, ServerKind.Audiobookshelf -> Res.string.sign_in_needed_message
        ServerKind.Komga, ServerKind.Kavita -> Res.string.sign_in_needed_key_message
    }

/** A profile as it is named wherever it is listed: "`<username>` · `<kind>`", the kind of server in words. */
@Composable
fun profileLine(username: String, kind: ServerKind): String =
    stringResource(Res.string.profile_label, username, stringResource(kind.nameStringRes))
