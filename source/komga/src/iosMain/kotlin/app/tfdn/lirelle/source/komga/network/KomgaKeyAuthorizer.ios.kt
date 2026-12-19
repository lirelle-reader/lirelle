package app.tfdn.lirelle.source.komga.network

import app.tfdn.lirelle.core.network.IosSessionAuthorizer
import app.tfdn.lirelle.core.session.Credential
import app.tfdn.lirelle.core.session.Session
import app.tfdn.lirelle.core.session.profile.ProfileSession
import okio.IOException

/**
 * iOS [IosSessionAuthorizer] for Komga: attaches `X-API-Key` to same-origin requests and marks the
 * profile expired when the server rejects the held key with 401.
 */
internal class KomgaKeyAuthorizer(private val session: ProfileSession) : IosSessionAuthorizer {

    override val serverUrl: String
        get() = session.session.value.serverUrl

    override suspend fun authHeader(): Pair<String, String> {
        val signInNeeded = session.signInNeeded.value
        val known = session.session.value
        if (signInNeeded) throw IOException("The key was refused: nothing is asked in the profile's name")
        return ApiKeyHeader to known.key().key
    }

    override suspend fun onUnauthorized(sentHeaderValue: String?): Boolean {
        val held = session.session.value.key()
        if (held.key == sentHeaderValue) session.expire(refused = held)
        val signInNeeded = session.signInNeeded.value
        val now = session.session.value.key()
        if (signInNeeded || now.key == sentHeaderValue) {
            throw IOException("The server refused the key: nothing is asked in the profile's name")
        }
        return true
    }

    private fun Session.key(): Credential.ApiKey =
        credential as? Credential.ApiKey ?: throw IOException("The session holds no key: nothing is asked in its name")
}
