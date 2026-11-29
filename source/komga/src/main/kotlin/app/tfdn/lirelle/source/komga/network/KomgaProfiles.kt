package app.tfdn.lirelle.source.komga.network

import app.tfdn.lirelle.core.session.Credential
import app.tfdn.lirelle.core.session.ReplacedSession
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.Session
import app.tfdn.lirelle.core.session.SessionStore
import app.tfdn.lirelle.core.session.UserProfile
import app.tfdn.lirelle.source.komga.network.dto.UserDto

/**
 * The roles a download needs: the administrator's consent to downloads, and the pages it fetches. Komga has no
 * role hierarchy: `ADMIN` implies neither.
 */
private val DownloadRoles = setOf("FILE_DOWNLOAD", "PAGE_STREAMING")

/**
 * The saving of a Komga profile, whichever key it holds: the device's own or one the user pasted.
 *
 * A key the app made that no profile could be saved with is revoked at once — a key no profile holds would stay
 * valid on the server for ever. For the same reason, the key of the profile an account added again replaces is
 * revoked once the new one is saved, when the app had made it — even one the server had refused. And a key the
 * app made stays the app's should the user paste it into the profile that holds it.
 */
internal class KomgaProfiles(
    private val store: SessionStore,
    private val revocation: KomgaRevocation,
) {

    /**
     * Saves the profile of [account] on [serverUrl] with [credential], the device's key or one the user pasted,
     * then revokes the key the profile held before, when the account was added again ([endReplaced]). A key of the
     * app's that no profile could be saved with is revoked at once, and the failure goes on as it is.
     */
    suspend fun save(serverUrl: String, credential: Credential.ApiKey, account: UserDto) {
        var saved = false
        val replaced = try {
            store.save(Session(serverUrl, credential, account.toProfile()), ServerKind.Komga).also { saved = true }
        } finally {
            if (!saved) revocation.revoke(serverUrl, credential)
        }
        val held = replaced?.credential as? Credential.ApiKey
        if (held != null && held.isAppsOwn(pasted = credential)) {
            store.save(Session(serverUrl, held, account.toProfile()), ServerKind.Komga)
        } else {
            endReplaced(serverUrl, replaced, credential)
        }
    }

    /** Whether this key, which the app made, is the very key [pasted] by the user. */
    private fun Credential.ApiKey.isAppsOwn(pasted: Credential.ApiKey): Boolean =
        ownedByApp && !pasted.ownedByApp && key == pasted.key

    /**
     * Revokes the key of the profile that [saved] replaced, with the new key: the same account, added again. Only
     * a key the app made ([KomgaRevocation.revoke]): one the user pasted is theirs. Also when the server had
     * refused it (the profile waited for a sign-in): the refusal may have been a reverse proxy's, for a while, and
     * the key would stay valid for ever; revoked there already, the revocation fails and nothing is lost. Not when
     * it is the very key saved.
     */
    private suspend fun endReplaced(serverUrl: String, replaced: ReplacedSession?, saved: Credential.ApiKey) {
        val old = replaced?.credential as? Credential.ApiKey ?: return
        if (old.isSameSignIn(saved) || old.key == saved.key) return
        revocation.revoke(serverUrl, old, with = saved.key)
    }
}

/** The account as the app keeps it: Komga names its accounts by their email, and gives them no picture. */
internal fun UserDto.toProfile() = UserProfile(
    id = id,
    username = email,
    name = email,
    email = email,
    canDownload = roles.containsAll(DownloadRoles),
    avatarUrl = null,
)
