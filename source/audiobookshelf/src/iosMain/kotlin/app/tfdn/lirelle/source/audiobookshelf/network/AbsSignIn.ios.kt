package app.tfdn.lirelle.source.audiobookshelf.network

import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiErrorException
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.network.LoginOptions
import app.tfdn.lirelle.core.network.NetworkDiagnostics
import app.tfdn.lirelle.core.network.NetworkLog
import app.tfdn.lirelle.core.network.NoPastedKey
import app.tfdn.lirelle.core.network.OidcProvider
import app.tfdn.lirelle.core.network.OidcStart
import app.tfdn.lirelle.core.network.PastedKeySignIn
import app.tfdn.lirelle.core.network.Pkce
import app.tfdn.lirelle.core.network.ProviderFlow
import app.tfdn.lirelle.core.network.SignInIdentifier
import app.tfdn.lirelle.core.network.SourceSignIn
import app.tfdn.lirelle.core.network.UserAgent
import app.tfdn.lirelle.core.network.newIosKtorClient
import app.tfdn.lirelle.core.session.Credential
import app.tfdn.lirelle.core.session.PendingOidcRequest
import app.tfdn.lirelle.core.session.PendingOidcStore
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.Session
import app.tfdn.lirelle.core.session.SessionStore
import app.tfdn.lirelle.core.session.SignOutReason
import app.tfdn.lirelle.core.session.Tokens
import app.tfdn.lirelle.core.session.awaitLoaded
import app.tfdn.lirelle.core.session.kindAndFrames
import app.tfdn.lirelle.source.audiobookshelf.network.dto.AbsLoginDto
import app.tfdn.lirelle.source.audiobookshelf.network.dto.AbsLoginRequest
import app.tfdn.lirelle.source.audiobookshelf.network.dto.AbsStatusDto
import app.tfdn.lirelle.source.audiobookshelf.network.dto.AbsUserDto
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.URLProtocol
import io.ktor.http.isSuccess
import io.ktor.http.parseUrl
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException

internal const val ProviderSlug = "openid"
private const val UnnamedProvider = "OpenID"
private const val LocalMethod = "local"
private const val OpenIdMethod = "openid"
private val LogoutTimeout: Duration = 10.seconds
private val PendingOidcLifetime: Duration = 10.minutes
private const val Found = 302
private const val BadRequest = 400

internal val DrawSignInId: () -> String = { Uuid.random().toString() }

internal class AbsOidcApi(private val client: HttpClient) {

    suspend fun begin(
        serverUrl: String,
        codeChallenge: String,
        returnAddress: String,
        state: String,
    ): HttpResponse = client.get(absUrl(serverUrl, "auth", "openid")) {
        parameter("response_type", "code")
        parameter("code_challenge", codeChallenge)
        parameter("code_challenge_method", "S256")
        parameter("redirect_uri", returnAddress)
        parameter("state", state)
    }

    suspend fun exchange(
        serverUrl: String,
        state: String,
        code: String,
        codeVerifier: String,
        cookies: String?,
    ): HttpResponse = client.get(absUrl(serverUrl, "auth", "openid", "callback")) {
        parameter("state", state)
        parameter("code", code)
        parameter("code_verifier", codeVerifier)
        cookies?.let { header(HttpHeaders.Cookie, it) }
    }
}

internal class AbsLogout(
    agent: UserAgent,
    timeout: Duration = LogoutTimeout,
    private val log: () -> NetworkLog = { NetworkDiagnostics.log },
) {
    private val api = AbsPublicApi(
        newIosKtorClient(
            agent = agent,
            json = AbsJson,
            followRedirects = false,
            requestTimeoutMs = timeout.inWholeMilliseconds,
        ),
    )

    suspend fun close(serverUrl: String, refreshToken: String) {
        withContext(NonCancellable) {
            val failure = runCatching {
                val answer = api.logout(serverUrl, refreshToken)
                if (!answer.status.isSuccess()) log().warn("Audiobookshelf session not closed: ${answer.status.value}")
            }.exceptionOrNull() ?: return@withContext
            if (failure is CancellationException || failure !is Exception) throw failure
            log().warn("Audiobookshelf session not closed: ${failure.kindAndFrames()}")
        }
    }
}

internal class AbsProfiles(
    private val store: SessionStore,
    private val logout: AbsLogout,
    private val now: () -> Instant,
    private val newSignInId: () -> String,
) {
    suspend fun save(serverUrl: String, user: AbsUserDto) {
        val tokens = user.tokens(now()) ?: throw ApiErrorException(ApiError.Unexpected)
        val credential = Credential.RotatingTokens(newSignInId(), tokens)
        val replaced = store.save(Session(serverUrl, credential, user.toProfile()), ServerKind.Audiobookshelf) ?: return
        val old = replaced.credential as? Credential.RotatingTokens ?: return
        if (old.isSameSignIn(credential)) return
        logout.close(serverUrl, old.tokens.refreshToken)
    }
}

private fun AbsUserDto.tokens(now: Instant): Tokens? {
    val access = accessToken?.takeIf { it.isNotBlank() } ?: return null
    val refresh = refreshToken?.takeIf { it.isNotBlank() } ?: return null
    return Tokens(access, AbsJwt.accessExpiry(access, now), refresh, AbsJwt.refreshExpiry(refresh, now))
}

internal class AbsOidc(
    private val pendingOidc: PendingOidcStore,
    private val api: AbsOidcApi,
    private val errors: AbsErrors,
    private val profiles: AbsProfiles,
    private val now: () -> Instant,
) {
    suspend fun begin(serverUrl: String): ApiResult<OidcStart> = errors.call(AbsCall.Other) {
        val state = Pkce.randomToken()
        val verifier = Pkce.randomToken()
        val challenge = Pkce.challenge(verifier)
        val begun = firstCall(serverUrl, LirelleReturn, state, challenge)
            ?: firstCall(serverUrl, OfficialAppReturn, state, challenge)
            ?: throw ApiErrorException(ApiError.Unexpected)
        val begunAt = now().toEpochMilliseconds()
        pendingOidc.save(
            PendingOidcRequest(serverUrl, ProviderSlug, state, verifier, "", begunAt, begun.address, begun.cookies),
        )
        OidcStart(begun.providerPage, redirectScheme = begun.address.substringBefore(':'))
    }

    private suspend fun firstCall(serverUrl: String, address: String, state: String, challenge: String): Begun? {
        val answer = api.begin(serverUrl, challenge, address, state)
        return when (answer.status.value) {
            Found -> begun(answer, address, state)
            BadRequest -> null
            else -> throw AbsHttpException(answer.status.value)
        }
    }

    suspend fun complete(redirectUri: String): ApiResult<Unit> {
        val address = pendingOidc.peek()?.redirectUri ?: return ApiResult.Failure(ApiError.OidcRefused)
        val answer = AbsOidcReturn.parse(redirectUri, address)
        val pending = answer.state?.let { state ->
            pendingOidc.takeWhen { it.state == state && it.redirectUri == address }
        }
        if (pending == null || answer !is AbsOidcReturn.Code || pending.expired(now())) {
            return ApiResult.Failure(ApiError.OidcRefused)
        }
        return errors.call(AbsCall.OidcExchange) {
            val login: AbsLoginDto = api
                .exchange(pending.serverUrl, pending.state, answer.code, pending.codeVerifier, pending.cookies)
                .bodyOrThrow()
            profiles.save(pending.serverUrl, login.user)
        }
    }

    suspend fun answers(redirectUri: String): Boolean {
        val pending = pendingOidc.peek() ?: return false
        val address = pending.redirectUri ?: return false
        return AbsOidcReturn.parse(redirectUri, address).state == pending.state
    }

    suspend fun isPending(): Boolean = pendingOidc.isPending()

    suspend fun cancel() {
        pendingOidc.clear()
    }
}

private class Begun(val providerPage: String, val address: String, val cookies: String) {
    override fun toString(): String = "Begun(address=$address)"
}

private fun begun(answer: HttpResponse, address: String, state: String): Begun {
    val location = answer.headers[HttpHeaders.Location]
    val page = location?.let(::parseUrl)
    val cookies = answer.headers.getAll(HttpHeaders.SetCookie).orEmpty()
        .map { it.substringBefore(';').trim() }
        .filter { it.indexOf('=') > 0 }
    val refusal = when {
        location == null || page == null -> ApiError.Unexpected
        page.protocol != URLProtocol.HTTPS -> ApiError.UnencryptedSignInPage
        page.parameters["state"] != state || cookies.isEmpty() -> ApiError.Unexpected
        else -> return Begun(location, address, cookies.joinToString("; "))
    }
    throw ApiErrorException(refusal)
}

private fun PendingOidcRequest.expired(now: Instant): Boolean {
    val begunAt = begunAtMillis ?: return true
    return (now - Instant.fromEpochMilliseconds(begunAt)).absoluteValue > PendingOidcLifetime
}

/** iOS [SourceSignIn] for Audiobookshelf (username/password and browser OIDC). */
internal class AbsSignIn(
    private val store: SessionStore,
    private val api: AbsPublicApi,
    oidcApi: AbsOidcApi,
    pendingOidc: PendingOidcStore,
    private val errors: AbsErrors,
    private val logout: AbsLogout,
    now: () -> Instant = Clock.System::now,
    newSignInId: () -> String = DrawSignInId,
) : SourceSignIn,
    PastedKeySignIn by NoPastedKey {

    private val profiles = AbsProfiles(store, logout, now, newSignInId)
    private val oidc = AbsOidc(pendingOidc, oidcApi, errors, profiles, now)

    override suspend fun loginOptions(serverUrl: String): ApiResult<LoginOptions> = errors.call(AbsCall.Other) {
        val said = api.streamStatus(serverUrl) { response ->
            response.ensureSuccessBody()
            response.bodyAsChannel().textUpTo(MaxStatusBytes)
        }
        if (absStatusClaims(said) == null) throw SerializationException("Not Audiobookshelf's status")
        val status = AbsJson.decodeFromString(AbsStatusDto.serializer(), said.orEmpty())
        requireRecentAbs(status.serverVersion)
        val name = status.authFormData?.authOpenIDButtonText?.takeIf { it.isNotBlank() } ?: UnnamedProvider
        val provider = OidcProvider(ProviderSlug, name, clientId = "", scopes = "", ProviderFlow.Browser)
        LoginOptions(
            passwordEnabled = LocalMethod in status.authMethods,
            oidcProviders = listOfNotNull(provider.takeIf { OpenIdMethod in status.authMethods }),
            identifier = SignInIdentifier.Username,
            keyEntry = false,
        )
    }

    override suspend fun signInWithPassword(serverUrl: String, identifier: String, password: String): ApiResult<Unit> =
        errors.call(AbsCall.SignIn) {
            val user = api.login(serverUrl, AbsLoginRequest(identifier, password)).bodyOrThrow<AbsLoginDto>().user
            profiles.save(serverUrl, user)
        }

    override suspend fun beginOidc(serverUrl: String, provider: OidcProvider): ApiResult<OidcStart> =
        oidc.begin(serverUrl)

    override suspend fun completeOidc(redirectUri: String): ApiResult<Unit> = oidc.complete(redirectUri)

    override suspend fun completeWithSession(serverUrl: String, cookies: String): ApiResult<Unit> =
        ApiResult.Failure(ApiError.OidcRefused)

    override suspend fun hasPendingOidc(): Boolean = oidc.isPending()

    override suspend fun answersPendingOidc(redirectUri: String): Boolean = oidc.answers(redirectUri)

    override suspend fun cancelOidc() = oidc.cancel()

    override suspend fun signOut(profileId: String) {
        store.awaitLoaded()
        val profile = store.current.value?.takeIf { it.id == profileId && it.kind == ServerKind.Audiobookshelf }
            ?: return
        withContext(NonCancellable) {
            if (!store.clear(profile.id, SignOutReason.UserRequest)) return@withContext
            val tokens = (profile.session.credential as? Credential.RotatingTokens)?.tokens ?: return@withContext
            logout.close(profile.session.serverUrl, tokens.refreshToken)
        }
    }

    override suspend fun endCredential(serverUrl: String, credential: Credential) {
        (credential as? Credential.RotatingTokens)?.let { logout.close(serverUrl, it.tokens.refreshToken) }
    }
}
