package app.tfdn.lirelle.source.bookorbit.network

import app.tfdn.lirelle.core.network.ApiError
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.network.ProbeAnswer
import app.tfdn.lirelle.core.network.ServerProbe
import app.tfdn.lirelle.source.bookorbit.network.dto.ServerIdentityDto
import io.ktor.client.statement.request
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.encodedPath
import io.ktor.http.parseUrl

private const val BookOrbitProduct = "bookorbit"
private const val IdentityPath = "/api/v1/server-identity"

/**
 * The address to remember after a probe of [typed] was answered at [answeredAt], or null when
 * that answer gives no address to trust: it is not an identity route, or it left `https`
 * for cleartext.
 */
internal fun answeringAddress(typed: String, answeredAt: Url): String? {
    if (answeredAt == parseUrl("$typed$IdentityPath")) return typed
    if (parseUrl(typed)?.protocol == URLProtocol.HTTPS && answeredAt.protocol != URLProtocol.HTTPS) return null
    val path = answeredAt.encodedPath
    if (!path.endsWith(IdentityPath)) return null
    return URLBuilder(answeredAt).apply {
        encodedPath = path.removeSuffix(IdentityPath).ifEmpty { "/" }
        parameters.clear()
        fragment = ""
    }.buildString().trimEnd('/')
}

/**
 * A BookOrbit server is one whose identity route names the product. Any other answer — another product, a web
 * page, a refusal of the route — is another server's, which another kind may know.
 */
internal class BookOrbitProbe(
    private val publicApi: ApiProvider<PublicApi>,
    private val errors: ErrorMapper,
) : ServerProbe {

    override suspend fun probe(address: String): ApiResult<ProbeAnswer> {
        val answer = errors.call(CallKind.Probe) {
            val response = publicApi.forServer(address).serverIdentity()
            if (response.status == HttpStatusCode.NoContent) return@call ProbeAnswer.NotMine
            val body = response.bodyOrThrow<ServerIdentityDto>()
            val answering = answeringAddress(address, response.request.url)
            if (body.product != BookOrbitProduct || answering == null) {
                ProbeAnswer.NotMine
            } else {
                ProbeAnswer.Mine(answering)
            }
        }
        val other = (answer as? ApiResult.Failure)?.error == ApiError.UnknownServer
        return if (other) ApiResult.Success(ProbeAnswer.NotMine) else answer
    }
}
