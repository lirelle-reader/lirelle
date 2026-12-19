package app.tfdn.lirelle.ios.di

import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.network.AuthRepository
import app.tfdn.lirelle.core.network.LoginOptions
import app.tfdn.lirelle.core.network.OidcProvider
import app.tfdn.lirelle.core.network.OidcStart
import app.tfdn.lirelle.core.network.ProbeAnswer
import app.tfdn.lirelle.core.network.ServerProbe
import app.tfdn.lirelle.core.network.SourceSignIn
import app.tfdn.lirelle.core.session.Credential
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.session.SessionState
import app.tfdn.lirelle.core.session.SessionStore
import app.tfdn.lirelle.core.session.awaitLoaded
import kotlinx.coroutines.flow.StateFlow
import okio.IOException

/**
 * Multiplatform [AuthRepository] routing server probes and sign-in calls across every supported [ServerKind].
 */
@Suppress("TooManyFunctions") // One function per operation of AuthRepository.
internal class IosAuthByKind(
    private val store: SessionStore,
    private val probes: List<Pair<ServerKind, ServerProbe>>,
    private val signIns: Map<ServerKind, SourceSignIn>,
) : AuthRepository {

    override val sessionState: StateFlow<SessionState> get() = store.state

    override val serverUrl: StateFlow<String?> get() = store.serverUrl

    override val serverKind: StateFlow<ServerKind?> get() = store.serverKind

    override suspend fun connectToServer(serverUrl: String): ApiResult<Unit> {
        var failure: ApiResult.Failure? = null
        for ((kind, probe) in probes) {
            when (val answer = probe.probe(serverUrl)) {
                is ApiResult.Success -> (answer.value as? ProbeAnswer.Mine)?.let { mine ->
                    return store.remember(mine.address, kind)
                }
                is ApiResult.Failure -> {
                    if (!answer.mayHaveReachedServer) return answer
                    failure = failure ?: answer
                }
            }
        }
        return failure ?: ApiResult.Failure(ApiError.UnknownServer)
    }

    override suspend fun loginOptions(serverUrl: String, kind: ServerKind): ApiResult<LoginOptions> =
        signIns.on(kind) { it.loginOptions(serverUrl) }

    override suspend fun signInWithPassword(
        serverUrl: String,
        kind: ServerKind,
        identifier: String,
        password: String,
    ): ApiResult<Unit> = signIns.on(kind) { it.signInWithPassword(serverUrl, identifier, password) }

    override suspend fun signInWithKey(serverUrl: String, kind: ServerKind, key: String): ApiResult<Unit> =
        signIns.on(kind) { it.signInWithKey(serverUrl, key) }

    override suspend fun beginOidc(serverUrl: String, kind: ServerKind, provider: OidcProvider): ApiResult<OidcStart> =
        signIns.on(kind) { it.beginOidc(serverUrl, provider) }

    override suspend fun completeWithSession(serverUrl: String, kind: ServerKind, cookies: String): ApiResult<Unit> =
        signIns.on(kind) { it.completeWithSession(serverUrl, cookies) }

    override suspend fun completeOidc(redirectUri: String): ApiResult<Unit> =
        signIns.values.firstOrNull { it.answersPendingOidc(redirectUri) }?.completeOidc(redirectUri)
            ?: ApiResult.Failure(ApiError.OidcRefused)

    override suspend fun hasPendingOidc(): Boolean = signIns.values.any { it.hasPendingOidc() }

    override suspend fun answersPendingOidc(redirectUri: String): Boolean =
        signIns.values.any { it.answersPendingOidc(redirectUri) }

    override suspend fun cancelOidc() = signIns.values.forEach { it.cancelOidc() }

    override suspend fun signOut(profileId: String) {
        store.awaitLoaded()
        val kind = store.current.value?.takeIf { it.id == profileId }?.kind ?: return
        signIns[kind]?.signOut(profileId)
    }

    override suspend fun endCredential(kind: ServerKind, serverUrl: String, credential: Credential) {
        signIns[kind]?.endCredential(serverUrl, credential)
    }
}

private suspend fun <T> Map<ServerKind, SourceSignIn>.on(
    kind: ServerKind,
    call: suspend (SourceSignIn) -> ApiResult<T>,
): ApiResult<T> = get(kind)?.let { call(it) } ?: ApiResult.Failure(ApiError.UnknownServer)

private suspend fun SessionStore.remember(address: String, kind: ServerKind): ApiResult<Unit> = try {
    setServerUrl(address, kind)
    ApiResult.Success(Unit)
} catch (_: IOException) {
    ApiResult.Failure(ApiError.ServerUnreachable)
}
