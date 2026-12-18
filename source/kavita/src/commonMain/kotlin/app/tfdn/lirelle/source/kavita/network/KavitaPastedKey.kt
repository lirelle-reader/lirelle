package app.tfdn.lirelle.source.kavita.network

import app.tfdn.lirelle.core.ids.platform.sha256Hex
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.network.PastedKeySignIn
import app.tfdn.lirelle.core.session.Credential
import app.tfdn.lirelle.source.kavita.network.dto.AuthKeyDto
import app.tfdn.lirelle.source.kavita.network.dto.KavitaUserDto
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** How the name of a pasted key begins when the server does not say which of the account's keys it is. */
private const val UnnamedKeyPrefix = "pasted-"

/** How much of a key's SHA-256, in hexadecimal, names it: enough to tell two keys apart, far too little to find one. */
private const val UnnamedKeyDigits = 12

/**
 * What names the pasted [key] when the server does not say which of the account's keys it is: "pasted-" and the
 * beginning of the key's SHA-256, never the key itself. Two keys are thus two sign-ins, and the same key is the
 * same one.
 */
internal fun unnamedKeyId(key: String): String = UnnamedKeyPrefix + sha256Hex(key).take(UnnamedKeyDigits)

/** What a key is written with: the visible characters of ASCII, the only ones a header takes without a word. */
private val KeyCharacters = '\u0021'..'\u007E'

/**
 * Whether [key] can be a key at all: not empty, and written with [KeyCharacters] only. A line break left inside
 * a copy that wrapped, a space, an accented letter make it none of Kavita's — and what refuses such a header says
 * why with the header's value in it, which must never be the key.
 */
internal fun canBeKavitaKey(key: String): Boolean = key.isNotEmpty() && key.all { it in KeyCharacters }

/**
 * Signing in to Kavita with a key the user made in its web interface and pasted: the account is read with it, and
 * the profile keeps it as it is. The key stays the user's ([Credential.ApiKey.ownedByApp] is false): the app
 * forgets it when the profile goes, and never deletes it on the server — unless it is the very key the app had
 * made for that profile, which stays the app's ([KavitaProfiles.save]).
 */
internal class KavitaPastedKey(
    private val api: KavitaPublicApi,
    private val errors: KavitaErrors,
    private val profiles: KavitaProfiles,
) : PastedKeySignIn {

    /**
     * A key the server does not know is [ApiError.KeyRefused]; no key at all is too, and one that cannot be a key
     * ([canBeKavitaKey]), and nothing is sent for those.
     */
    override suspend fun signInWithKey(serverUrl: String, key: String): ApiResult<Unit> {
        val pasted = key.trim()
        if (!canBeKavitaKey(pasted)) return ApiResult.Failure(ApiError.KeyRefused)
        return errors.call(KavitaCall.Key) {
            val account = api.account(serverUrl, key = pasted, cookie = null)
                .bodyOrThrow<KavitaUserDto>().onRecentEnoughServer()
            val credential = Credential.ApiKey(key = pasted, keyId = idOf(serverUrl, pasted), ownedByApp = false)
            withContext(NonCancellable) { profiles.save(serverUrl, credential, account) }
        }
    }

    /**
     * The server's name for [key] among the account's keys, which it lists in clear; a name of the app's own
     * ([unnamedKeyId]) when the list cannot be read or does not hold it: the profile is saved all the same.
     */
    private suspend fun idOf(serverUrl: String, key: String): String {
        val listed = errors.call(KavitaCall.Other) { api.keys(serverUrl, key).bodyOrThrow<List<AuthKeyDto>>() }
        val found = (listed as? ApiResult.Success)?.value?.firstOrNull { it.key == key }
        return found?.id?.toString() ?: unnamedKeyId(key)
    }
}
