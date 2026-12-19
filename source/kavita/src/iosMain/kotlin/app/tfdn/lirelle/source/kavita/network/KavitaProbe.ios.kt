package app.tfdn.lirelle.source.kavita.network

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
import kotlinx.serialization.json.booleanOrNull

private const val HealthPath = "/$HealthRoute"
private const val Healthy = "Ok"
private const val MaxHealthBytes = 64L
internal const val MaxSettingsBytes = 64L * 1024
private const val Ok = 200
private val ServerErrors = 500..599

internal fun kavitaAnsweringAddress(typed: String, answeredAt: Url): String? {
    if (answeredAt == parseUrl("$typed$HealthPath")) return typed
    if (parseUrl(typed)?.protocol == URLProtocol.HTTPS && answeredAt.protocol != URLProtocol.HTTPS) return null
    val path = answeredAt.encodedPath
    if (!path.endsWith(HealthPath)) return null
    return URLBuilder(answeredAt).apply {
        encodedPath = path.removeSuffix(HealthPath).ifEmpty { "/" }
        parameters.clear()
        fragment = ""
    }.buildString().trimEnd('/')
}

/**
 * iOS Kavita [ServerProbe]: checks `/api/Health` plain-text `Ok` and `/api/Settings/oidc-public-settings`.
 */
internal class KavitaProbe(
    private val api: KavitaPublicApi,
    private val errors: KavitaErrors,
) : ServerProbe {

    override suspend fun probe(address: String): ApiResult<ProbeAnswer> = errors.call(KavitaCall.Probe) {
        val answering = api.streamHealth(address) { health ->
            health.failingOnServerError()
            val said = if (health.status.value == Ok) health.bodyAsChannel().textUpTo(MaxHealthBytes) else null
            val healthy = health.status.value == Ok && said?.trim() == Healthy
            val resolved = kavitaAnsweringAddress(address, health.request.url)
            if (resolved != null && healthy) resolved else null
        } ?: return@call ProbeAnswer.NotMine
        val told = api.streamOidcSettings(answering) { settings ->
            settings.failingOnServerError()
            val settingsSaid = if (settings.status.value == Ok) {
                settings.bodyAsChannel().textUpTo(MaxSettingsBytes)
            } else {
                null
            }
            settings.status.value == Ok && isOidcSettings(settingsSaid)
        }
        if (told) ProbeAnswer.Mine(answering) else ProbeAnswer.NotMine
    }

    private fun HttpResponse.failingOnServerError(): HttpResponse {
        if (status.value in ServerErrors) throw KavitaHttpException(status.value)
        return this
    }

    private fun isOidcSettings(body: String?): Boolean {
        val parsed = try {
            KavitaJson.parseToJsonElement(body ?: return false)
        } catch (_: SerializationException) {
            return false
        }
        if (parsed !is JsonObject) return false
        return parsed.isBoolean("enabled") && parsed.isBoolean("disablePasswordAuthentication") &&
            (parsed["providerName"] as? JsonPrimitive)?.isString == true
    }

    private fun JsonObject.isBoolean(name: String): Boolean {
        val value = this[name] as? JsonPrimitive ?: return false
        return !value.isString && value.booleanOrNull != null
    }
}
