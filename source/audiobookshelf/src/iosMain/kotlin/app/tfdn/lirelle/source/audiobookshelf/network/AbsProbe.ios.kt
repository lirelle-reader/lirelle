package app.tfdn.lirelle.source.audiobookshelf.network

import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.network.ProbeAnswer
import app.tfdn.lirelle.core.network.ServerProbe
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.request
import io.ktor.http.URLBuilder
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.encodedPath
import io.ktor.http.parseUrl
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val StatusPath = "/$StatusRoute"
private const val AbsApp = "audiobookshelf"
internal const val MaxStatusBytes = 64L * 1024
private const val Ok = 200
private val ServerErrors = 500..599

internal fun absAnsweringAddress(typed: String, answeredAt: Url): String? {
    if (answeredAt == parseUrl("$typed$StatusPath")) return typed
    if (parseUrl(typed)?.protocol == URLProtocol.HTTPS && answeredAt.protocol != URLProtocol.HTTPS) return null
    val path = answeredAt.encodedPath
    if (!path.endsWith(StatusPath)) return null
    return URLBuilder(answeredAt).apply {
        encodedPath = path.removeSuffix(StatusPath).ifEmpty { "/" }
        parameters.clear()
        fragment = ""
    }.buildString().trimEnd('/')
}

/**
 * iOS Audiobookshelf [ServerProbe]: checks `/status` for `app == "audiobookshelf"` and minimum server version.
 */
internal class AbsProbe(
    private val api: AbsPublicApi,
    private val errors: AbsErrors,
) : ServerProbe {

    override suspend fun probe(address: String): ApiResult<ProbeAnswer> = errors.call(AbsCall.Probe) {
        api.streamStatus(address) { status ->
            status.failingOnServerError()
            val said = if (status.status.value == Ok) status.bodyAsChannel().textUpTo(MaxStatusBytes) else null
            val answering = absAnsweringAddress(address, status.request.url)
            val claims = if (status.status.value == Ok) absStatusClaims(said) else null
            if (answering == null || claims == null) return@streamStatus ProbeAnswer.NotMine
            requireRecentAbs((claims["serverVersion"] as? JsonPrimitive)?.takeIf { it.isString }?.content)
            ProbeAnswer.Mine(answering)
        }
    }

    private fun HttpResponse.failingOnServerError(): HttpResponse {
        if (status.value in ServerErrors) throw AbsHttpException(status.value)
        return this
    }
}

internal fun absStatusClaims(body: String?): JsonObject? {
    val status = try {
        body?.let(AbsJson::parseToJsonElement) as? JsonObject
    } catch (_: SerializationException) {
        null
    }
    val app = status?.get("app") as? JsonPrimitive
    return status.takeIf { app != null && app.isString && app.content == AbsApp }
}
