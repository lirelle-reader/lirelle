package app.tfdn.lirelle.source.bookorbit.network

import app.tfdn.lirelle.source.bookorbit.network.dto.AppInfoDto
import app.tfdn.lirelle.source.bookorbit.network.dto.AuthUserDto
import app.tfdn.lirelle.source.bookorbit.network.dto.LoginOptionsDto
import app.tfdn.lirelle.source.bookorbit.network.dto.LoginRequest
import app.tfdn.lirelle.source.bookorbit.network.dto.NativeAuthDto
import app.tfdn.lirelle.source.bookorbit.network.dto.OidcCallbackRequest
import app.tfdn.lirelle.source.bookorbit.network.dto.OidcStateDto
import app.tfdn.lirelle.source.bookorbit.network.dto.RefreshDto
import app.tfdn.lirelle.source.bookorbit.network.dto.RefreshRequest
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.contentType

/** Routes that need no access token. Paths are relative to `<server>/api/v1/`. */
class PublicApi(
    private val client: HttpClient,
    private val serverUrl: String,
) {
    /** Returns the whole response: the probe needs the URL that answered after redirects. */
    suspend fun serverIdentity(): HttpResponse =
        client.get(bookOrbitUrl(serverUrl, "server-identity"))

    internal suspend fun loginOptions(): LoginOptionsDto =
        client.get(bookOrbitUrl(serverUrl, "auth", "login-options")).bodyOrThrow()

    internal suspend fun login(body: LoginRequest): NativeAuthDto =
        client.post(bookOrbitUrl(serverUrl, "auth", "login")) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }.bodyOrThrow()

    internal suspend fun refresh(body: RefreshRequest): RefreshDto =
        client.post(bookOrbitUrl(serverUrl, "auth", "refresh")) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }.bodyOrThrow()

    internal suspend fun logout(body: RefreshRequest) {
        client.post(bookOrbitUrl(serverUrl, "auth", "logout")) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }.ensureSuccess()
    }

    internal suspend fun oidcState(slug: String): OidcStateDto =
        client.post(bookOrbitUrl(serverUrl, "auth", "oidc", slug, "state")).bodyOrThrow()

    internal suspend fun oidcCallback(body: OidcCallbackRequest): NativeAuthDto =
        client.post(bookOrbitUrl(serverUrl, "auth", "oidc", "callback")) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }.bodyOrThrow()
}

/** Routes called with the session's access token. */
class AccountApi(
    private val client: HttpClient,
    private val serverUrl: String,
) {
    internal suspend fun me(): AuthUserDto =
        client.get(bookOrbitUrl(serverUrl, "auth", "me")).bodyOrThrow()

    internal suspend fun appInfo(): AppInfoDto =
        client.get(bookOrbitUrl(serverUrl, "app-info")).bodyOrThrow()

    /**
     * Lightweight read-only route guarded by `@RequireAppAttest()` on upstream BookOrbit, used by
     * [ServerFeatures.supportsAttestedRoutes] to detect neutrally whether the connected server accepts
     * unattested JWT calls.
     */
    suspend fun probeAttestedRoutes(): HttpResponse =
        client.get(bookOrbitUrl(serverUrl, "user-preferences", "annotation-colors"))
}
