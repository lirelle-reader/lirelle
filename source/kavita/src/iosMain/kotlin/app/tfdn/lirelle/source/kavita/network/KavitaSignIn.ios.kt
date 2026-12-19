package app.tfdn.lirelle.source.kavita.network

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
import app.tfdn.lirelle.core.network.newIosKtorClient
import app.tfdn.lirelle.core.session.Credential
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.SessionStore
import app.tfdn.lirelle.core.session.SignOutReason
import app.tfdn.lirelle.core.session.awaitLoaded
import app.tfdn.lirelle.core.session.kindAndFrames
import app.tfdn.lirelle.source.kavita.network.dto.OidcSettingsDto
import io.ktor.client.statement.bodyAsChannel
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
import kotlinx.datetime.TimeZone
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

private const val ProviderSlug = "oidc"
private const val UnnamedProvider = "OpenID Connect"
private val RevocationTimeout: Duration = 10.seconds

/** iOS [KavitaKeyRevoker] deleting app-owned Kavita keys without following redirects. */
internal class KavitaRevocation(
    agent: UserAgent,
    json: Json,
    timeout: Duration = RevocationTimeout,
    private val log: () -> NetworkLog = { NetworkDiagnostics.log },
) : KavitaKeyRevoker {

    private val api = KavitaPublicApi(
        newIosKtorClient(
            agent = agent,
            json = json,
            followRedirects = false,
            requestTimeoutMs = timeout.inWholeMilliseconds,
        ),
    )

    override suspend fun revoke(serverUrl: String, key: Credential.ApiKey, with: String) {
        if (!key.ownedByApp) return
        withContext(NonCancellable) {
            val failure = runCatching {
                val answer = api.deleteKey(serverUrl, with, key.keyId)
                if (!answer.status.isSuccess()) {
                    log().warn("Kavita key not deleted: ${answer.status.value} on ${answer.request.url.encodedPath}")
                }
            }.exceptionOrNull() ?: return@withContext
            if (failure is CancellationException || failure !is Exception) throw failure
            log().warn("Kavita key not deleted: ${failure.kindAndFrames()}")
        }
    }
}

/** iOS [SourceSignIn] for Kavita (username/password, WebView OIDC, and pasted API keys). */
internal class KavitaSignIn(
    private val store: SessionStore,
    private val api: KavitaPublicApi,
    private val errors: KavitaErrors,
    deviceLabel: DeviceLabelProvider,
    private val revocation: KavitaKeyRevoker,
    now: () -> Instant = Clock.System::now,
    zone: () -> TimeZone = TimeZone::currentSystemDefault,
) : SourceSignIn,
    PastedKeySignIn by KavitaPastedKey(api, errors, KavitaProfiles(store, revocation)) {

    private val keys = KavitaKeys(KavitaProfiles(store, revocation), errors, deviceLabel, now, zone)

    override suspend fun loginOptions(serverUrl: String): ApiResult<LoginOptions> = errors.call(KavitaCall.Other) {
        val said = api.streamOidcSettings(serverUrl) { response ->
            response.ensureSuccessBody()
            response.bodyAsChannel().textUpTo(MaxSettingsBytes)
        } ?: throw SerializationException("Longer than what Kavita says of its identity provider")
        val settings = KavitaJson.decodeFromString(OidcSettingsDto.serializer(), said)
        val name = settings.providerName.ifBlank { UnnamedProvider }
        val provider = OidcProvider(ProviderSlug, name, clientId = "", scopes = "", ProviderFlow.WebView)
        LoginOptions(
            passwordEnabled = !settings.disablePasswordAuthentication,
            oidcProviders = listOfNotNull(provider.takeIf { settings.enabled }),
            identifier = SignInIdentifier.Username,
            keyEntry = true,
        )
    }

    override suspend fun signInWithPassword(serverUrl: String, identifier: String, password: String): ApiResult<Unit> =
        keys.signInWith(serverUrl, KavitaSessionProof.byPassword(api, serverUrl, identifier, password))

    override suspend fun completeWithSession(serverUrl: String, cookies: String): ApiResult<Unit> {
        val session = sessionIn(cookies) ?: return ApiResult.Failure(ApiError.SignInRefused)
        return keys.signInWith(serverUrl, KavitaSessionProof.ofSession(api, serverUrl, session))
    }

    override suspend fun beginOidc(serverUrl: String, provider: OidcProvider): ApiResult<OidcStart> = ApiResult.Success(
        OidcStart(
            url = URLBuilder(serverUrl).apply {
                appendPathSegments(ProviderSignInPage.split('/'), encodeSlash = true)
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
        val profile = store.current.value?.takeIf { it.id == profileId && it.kind == ServerKind.Kavita } ?: return
        withContext(NonCancellable) {
            if (!store.clear(profile.id, SignOutReason.UserRequest)) return@withContext
            val key = profile.session.credential as? Credential.ApiKey ?: return@withContext
            revocation.revoke(profile.session.serverUrl, key)
        }
    }

    override suspend fun endCredential(serverUrl: String, credential: Credential) {
        (credential as? Credential.ApiKey)?.let { revocation.revoke(serverUrl, it) }
    }
}
