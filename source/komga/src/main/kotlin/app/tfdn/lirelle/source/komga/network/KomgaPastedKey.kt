package app.tfdn.lirelle.source.komga.network

import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.network.PastedKeySignIn
import app.tfdn.lirelle.core.session.Credential
import java.security.MessageDigest
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import retrofit2.HttpException

/** How the name of a pasted key begins: Komga redacts keys after creation, so the server's id is never known. */
private const val PastedKeyPrefix = "pasted-"

/** How much of a key's SHA-256, in hexadecimal, names it: enough to tell two keys apart, far too little to find one. */
private const val PastedKeyDigits = 12

/**
 * What names the pasted [key]: "pasted-" and the beginning of the key's SHA-256, never the key itself. Two keys are
 * thus two sign-ins, and the same key is the same one.
 */
internal fun pastedKeyId(key: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
    return PastedKeyPrefix + digest.joinToString("") { "%02x".format(it) }.take(PastedKeyDigits)
}

/** What a key is written with: the visible characters of ASCII, the only ones a header takes without a word. */
private val KeyCharacters = '\u0021'..'\u007E'

/**
 * Whether [key] can be a key at all: not empty, and written with [KeyCharacters] only. A line break left inside a
 * copy that wrapped, a space, an accented letter make it none of Komga's — and what refuses such a header says why
 * with the header's value in it, which must never be the key.
 */
internal fun canBeKomgaKey(key: String): Boolean = key.isNotEmpty() && key.all { it in KeyCharacters }

/**
 * Signing in to Komga with a key the user made in its web interface and pasted: the account is read with it, and
 * the profile keeps it as it is. The key stays the user's ([Credential.ApiKey.ownedByApp] is false): the app
 * forgets it when the profile goes, and never revokes it on the server — unless it is the very key the app had
 * made for that profile, which stays the app's ([KomgaProfiles.save]).
 */
internal class KomgaPastedKey(
    private val api: KomgaApis<KomgaPublicApi>,
    private val errors: KomgaErrors,
    private val profiles: KomgaProfiles,
) : PastedKeySignIn {

    /**
     * A key the server does not know is [ApiError.KeyRefused]; no key at all is too, and one that cannot be a key
     * ([canBeKomgaKey]), and nothing is sent for those.
     */
    override suspend fun signInWithKey(serverUrl: String, key: String): ApiResult<Unit> {
        val pasted = key.trim()
        if (!canBeKomgaKey(pasted)) return ApiResult.Failure(ApiError.KeyRefused)
        val server = api.forServer(serverUrl)
        return errors.call(KomgaCall.Key) {
            val answer = server.accountWithKey(pasted)
            val account = if (answer.isSuccessful) answer.body() else null
            if (account == null) throw HttpException(answer)
            val credential = Credential.ApiKey(key = pasted, keyId = pastedKeyId(pasted), ownedByApp = false)
            withContext(NonCancellable) { profiles.save(serverUrl, credential, account) }
        }
    }
}
