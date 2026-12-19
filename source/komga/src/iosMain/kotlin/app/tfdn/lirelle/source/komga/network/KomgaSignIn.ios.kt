package app.tfdn.lirelle.source.komga.network

import app.tfdn.lirelle.core.ids.platform.sha256Hex
import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.network.DeviceLabelProvider
import app.tfdn.lirelle.core.network.LoginOptions
import app.tfdn.lirelle.core.network.NetworkDiagnostics
import app.tfdn.lirelle.core.network.NetworkLog
import app.tfdn.lirelle.core.network.OidcProvider
import app.tfdn.lirelle.core.network.OidcStart
import app.tfdn.lirelle.core.network.PastedKeySignIn
import app.tfdn.lirelle.core.network.ProviderFlow
import app.tfdn.lirelle.core.network.SignInIdentifier
import app.tfdn.lirelle.core.network.SourceSignIn
import app.tfdn.lirelle.core.network.UserAgent
import app.tfdn.lirelle.core.network.deviceName
import app.tfdn.lirelle.core.network.newIosKtorClient
import app.tfdn.lirelle.core.session.Credential
import app.tfdn.lirelle.core.session.ReplacedSession
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.Session
import app.tfdn.lirelle.core.session.SessionStore
import app.tfdn.lirelle.core.session.SignOutReason
import app.tfdn.lirelle.core.session.awaitLoaded
import app.tfdn.lirelle.core.session.kindAndFrames
import app.tfdn.lirelle.source.komga.network.dto.OAuth2ProviderDto
import app.tfdn.lirelle.source.komga.network.dto.UserDto
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.request
import io.ktor.http.URLBuilder
import io.ktor.http.appendPathSegments
import io.ktor.http.isSuccess
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

private const val YearDigits = 4
private const val TwoDigits = 2
private const val PastedKeyPrefix = "pasted-"
private const val PastedKeyDigits = 12
private val KeyCharacters = '\u0021'..'\u007E'
private val RevocationTimeout: Duration = 10.seconds

internal fun pastedKeyId(key: String): String = PastedKeyPrefix + sha256Hex(key).take(PastedKeyDigits)

internal fun canBeKomgaKey(key: String): Boolean = key.isNotEmpty() && key.all { it in KeyCharacters }

internal fun keyComment(deviceName: String, madeAt: LocalDateTime): String =
    "Lirelle — $deviceName — ${formatCommentTime(madeAt)}"

private fun formatCommentTime(at: LocalDateTime): String {
    val y = at.year.toString().padStart(YearDigits, '0')
    val mo = at.month.number.toString().padStart(TwoDigits, '0')
    val d = at.day.toString().padStart(TwoDigits, '0')
    val h = at.hour.toString().padStart(TwoDigits, '0')
    val mi = at.minute.toString().padStart(TwoDigits, '0')
    val s = at.second.toString().padStart(TwoDigits, '0')
    return "$y-$mo-$d $h:$mi:$s"
}

internal class KomgaRevocation(
    agent: UserAgent,
    json: Json,
    timeout: Duration = RevocationTimeout,
    private val log: () -> NetworkLog = { NetworkDiagnostics.log },
) {
    private val api = KomgaPublicApi(
        newIosKtorClient(
            agent = agent,
            json = json,
            followRedirects = false,
            requestTimeoutMs = timeout.inWholeMilliseconds,
        ),
    )

    @Suppress("TooGenericExceptionCaught")
    suspend fun revoke(serverUrl: String, key: Credential.ApiKey, with: String = key.key) {
        if (!key.ownedByApp) return
        withContext(NonCancellable) {
            try {
                val answer = api.revokeKey(serverUrl, with, key.keyId)
                if (!answer.status.isSuccess()) {
                    log().warn("Komga key not revoked: ${answer.status.value} on ${answer.request.url.encodedPath}")
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Exception) {
                log().warn("Komga key not revoked: ${failure.kindAndFrames()}")
            }
            Unit
        }
    }
}

internal class KomgaProfiles(
    private val store: SessionStore,
    private val revocation: KomgaRevocation,
) {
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

    private fun Credential.ApiKey.isAppsOwn(pasted: Credential.ApiKey): Boolean =
        ownedByApp && !pasted.ownedByApp && key == pasted.key

    private suspend fun endReplaced(serverUrl: String, replaced: ReplacedSession?, saved: Credential.ApiKey) {
        val old = replaced?.credential as? Credential.ApiKey ?: return
        if (old.isSameSignIn(saved) || old.key == saved.key) return
        revocation.revoke(serverUrl, old, with = saved.key)
    }
}

internal class KomgaKeys(
    private val profiles: KomgaProfiles,
    private val errors: KomgaErrors,
    private val deviceLabel: DeviceLabelProvider,
    private val now: () -> Instant,
    private val zone: () -> TimeZone,
) {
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

internal class KomgaPastedKey(
    private val api: KomgaPublicApi,
    private val errors: KomgaErrors,
    private val profiles: KomgaProfiles,
) : PastedKeySignIn {
    override suspend fun signInWithKey(serverUrl: String, key: String): ApiResult<Unit> {
        val pasted = key.trim()
        if (!canBeKomgaKey(pasted)) return ApiResult.Failure(ApiError.KeyRefused)
        return errors.call(KomgaCall.Key) {
            val account: UserDto = api.accountWithKey(serverUrl, pasted).bodyOrThrow()
            val credential = Credential.ApiKey(key = pasted, keyId = pastedKeyId(pasted), ownedByApp = false)
            withContext(NonCancellable) { profiles.save(serverUrl, credential, account) }
        }
    }
}

/** iOS [SourceSignIn] for Komga (email/password, WebView OAuth2, and pasted API keys). */
internal class KomgaSignIn(
    private val store: SessionStore,
    private val api: KomgaPublicApi,
    private val errors: KomgaErrors,
    deviceLabel: DeviceLabelProvider,
    private val revocation: KomgaRevocation,
    now: () -> Instant = Clock.System::now,
    zone: () -> TimeZone = TimeZone::currentSystemDefault,
) : SourceSignIn,
    PastedKeySignIn by KomgaPastedKey(api, errors, KomgaProfiles(store, revocation)) {

    private val keys = KomgaKeys(KomgaProfiles(store, revocation), errors, deviceLabel, now, zone)

    override suspend fun loginOptions(serverUrl: String): ApiResult<LoginOptions> = errors.call(KomgaCall.Other) {
        val answer = api.providers(serverUrl)
        if (!answer.status.isSuccess()) throw KomgaHttpException(answer.status.value)
        val providers = KomgaJson.decodeFromString(Providers, answer.bodyAsText())
        LoginOptions(
            passwordEnabled = true,
            oidcProviders = providers.map {
                OidcProvider(it.registrationId, it.name, clientId = "", scopes = "", ProviderFlow.WebView)
            },
            identifier = SignInIdentifier.Email,
            keyEntry = true,
        )
    }

    override suspend fun signInWithPassword(serverUrl: String, identifier: String, password: String): ApiResult<Unit> =
        keys.signInWith(serverUrl, KomgaSessionProof.byPassword(api, serverUrl, identifier, password))

    override suspend fun completeWithSession(serverUrl: String, cookies: String): ApiResult<Unit> {
        val session = sessionIn(cookies) ?: return ApiResult.Failure(ApiError.SignInRefused)
        return keys.signInWith(serverUrl, KomgaSessionProof.ofSession(api, serverUrl, session))
    }

    override suspend fun beginOidc(serverUrl: String, provider: OidcProvider): ApiResult<OidcStart> = ApiResult.Success(
        OidcStart(
            url = URLBuilder(serverUrl).apply {
                appendPathSegments(listOf("oauth2", "authorization", provider.slug), encodeSlash = true)
            }.buildString(),
            redirectScheme = null,
        ),
    )

    override suspend fun completeOidc(redirectUri: String): ApiResult<Unit> = ApiResult.Failure(ApiError.OidcRefused)

    override suspend fun hasPendingOidc(): Boolean = false

    override suspend fun answersPendingOidc(redirectUri: String): Boolean = false

    override suspend fun cancelOidc() = Unit

    override suspend fun signOut(profileId: String) {
        store.awaitLoaded()
        val profile = store.current.value?.takeIf { it.id == profileId && it.kind == ServerKind.Komga } ?: return
        withContext(NonCancellable) {
            if (!store.clear(profile.id, SignOutReason.UserRequest)) return@withContext
            val key = profile.session.credential as? Credential.ApiKey ?: return@withContext
            revocation.revoke(profile.session.serverUrl, key)
        }
    }

    override suspend fun endCredential(serverUrl: String, credential: Credential) {
        (credential as? Credential.ApiKey)?.let { revocation.revoke(serverUrl, it) }
    }

    private companion object {
        val Providers = ListSerializer(OAuth2ProviderDto.serializer())
    }
}
