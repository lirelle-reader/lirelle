package app.tfdn.lirelle.source.komga.network

import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.network.ProbeAnswer
import app.tfdn.lirelle.core.network.ServerProbe
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.request
import io.ktor.http.HttpHeaders
import io.ktor.http.URLBuilder
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.encodedPath
import io.ktor.http.isSuccess
import io.ktor.http.parseUrl
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readBuffer
import kotlinx.io.readByteArray
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val ProvidersPath = "/$ProvidersRoute"
private const val MaxProvidersBytes = 64L * 1024
private const val Unauthorized = 401
private val ServerErrors = 500..599

internal fun komgaAnsweringAddress(typed: String, answeredAt: Url): String? {
    if (answeredAt == parseUrl("$typed$ProvidersPath")) return typed
    if (parseUrl(typed)?.protocol == URLProtocol.HTTPS && answeredAt.protocol != URLProtocol.HTTPS) return null
    val path = answeredAt.encodedPath
    if (!path.endsWith(ProvidersPath)) return null
    return URLBuilder(answeredAt).apply {
        encodedPath = path.removeSuffix(ProvidersPath).ifEmpty { "/" }
        parameters.clear()
        fragment = ""
    }.buildString().trimEnd('/')
}

/**
 * iOS Komga [ServerProbe]: checks Komga's OAuth2 providers endpoint (JSON array) and anonymous `/me`
 * Basic challenge.
 */
internal class KomgaProbe(
    private val api: KomgaPublicApi,
    private val errors: KomgaErrors,
) : ServerProbe {

    override suspend fun probe(address: String): ApiResult<ProbeAnswer> = errors.call(KomgaCall.Probe) {
        val answering = api.streamProviders(address) { providers ->
            providers.failingOnServerError()
            val listed = providers.status.isSuccess() && isProviderList(providers.bodyAsChannel())
            val resolved = komgaAnsweringAddress(address, providers.request.url)
            if (resolved != null && listed) resolved else null
        } ?: return@call ProbeAnswer.NotMine
        val account = api.anonymousAccount(answering).failingOnServerError()
        val challenge = account.headers.getAll(HttpHeaders.WWWAuthenticate).orEmpty()
        val basicChallenge = challenge.any { it.trim().startsWith("Basic", ignoreCase = true) }
        if (account.status.value == Unauthorized && basicChallenge) {
            ProbeAnswer.Mine(answering)
        } else {
            ProbeAnswer.NotMine
        }
    }

    private fun HttpResponse.failingOnServerError(): HttpResponse {
        if (status.value in ServerErrors) throw KomgaHttpException(status.value)
        return this
    }

    private suspend fun isProviderList(channel: ByteReadChannel): Boolean {
        val bytes = channel.readBuffer(MaxProvidersBytes + 1).readByteArray()
        if (bytes.size > MaxProvidersBytes) return false
        val parsed = try {
            KomgaJson.parseToJsonElement(bytes.decodeToString())
        } catch (_: SerializationException) {
            return false
        }
        return parsed is JsonArray && parsed.all { it is JsonObject && it["registrationId"] is JsonPrimitive }
    }
}
