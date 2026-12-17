package app.tfdn.lirelle.source.komga.network

import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.network.DeviceLabelProvider
import app.tfdn.lirelle.core.network.deviceName
import app.tfdn.lirelle.core.session.Credential
import app.tfdn.lirelle.source.komga.network.dto.UserDto
import kotlin.time.Instant
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * The device's own key, made with the session of a sign-in — by password or through a provider — and held by the
 * profile saved with it ([KomgaProfiles]).
 *
 * Once the key is asked for, it may exist on the server: making it, ending the session and saving the profile go
 * on to the end even when the screen is left, and a profile that cannot be saved revokes its key at once.
 *
 * @param now and [zone] say when a key is made, in its comment.
 */
internal class KomgaKeys(
    private val profiles: KomgaProfiles,
    private val errors: KomgaErrors,
    private val deviceLabel: DeviceLabelProvider,
    private val now: () -> Instant,
    private val zone: () -> TimeZone,
) {

    /**
     * Reads the account with [proof], then makes the device's key with its session ([keyFor]). An account that
     * cannot be read ends the session at best: one a provider opened exists already.
     */
    suspend fun signInWith(serverUrl: String, proof: KomgaSessionProof): ApiResult<Unit> {
        val account = when (val read = errors.call(proof.reading) { proof.account() }) {
            is ApiResult.Success -> read.value
            is ApiResult.Failure -> {
                withContext(NonCancellable) { proof.end() }
                return read
            }
        }
        return errors.call(KomgaCall.Mint) { keyFor(serverUrl, proof, account) }
    }

    /**
     * Makes the key with [proof]'s session, ends that session, and saves the profile of [account] on [serverUrl]
     * with the key, all to the end whatever happens to the caller.
     */
    private suspend fun keyFor(serverUrl: String, proof: KomgaSessionProof, account: UserDto) =
        withContext(NonCancellable) {
            val comment = keyComment(deviceLabel.deviceName(), now().toLocalDateTime(zone()))
            val key = try {
                proof.mint(comment)
            } finally {
                proof.end()
            }
            val credential = Credential.ApiKey(key = key.key, keyId = key.id, ownedByApp = true)
            profiles.save(serverUrl, credential, account)
        }
}
