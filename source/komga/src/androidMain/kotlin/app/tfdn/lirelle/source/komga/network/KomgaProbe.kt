package app.tfdn.lirelle.source.komga.network

import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.network.ProbeAnswer
import app.tfdn.lirelle.core.network.ServerProbe
import app.tfdn.lirelle.core.network.newKtorClient
import io.ktor.client.HttpClient
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.request
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readBuffer
import kotlinx.io.readByteArray
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient

/** The providers' route as the probe's answer arrives at it: what is left of its address is the server's. */
private const val ProvidersPath = "/$ProvidersRoute"

/** No honest list of providers is longer; an answer that is, is some web page. */
private const val MaxProvidersBytes = 64L * 1024

private const val Unauthorized = 401
private val ServerErrors = 500..599

/**
 * Ktor client for [KomgaProbe]: disables OkHttp's own redirects so Ktor's `HttpRedirect` follows them and updates
 * `response.request.url` to the final answering address (keeping any base path a reverse proxy redirects to).
 */
internal fun komgaProbeClient(publicClient: OkHttpClient, json: Json = KomgaJson): HttpClient = newKtorClient(
    okHttp = publicClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build(),
    json = json,
    followRedirects = true,
)

/**
 * The address to remember after the probe of [typed] was answered at [answeredAt], or null when that answer gives
 * none to trust: it is not the providers' route, or it left `https` for cleartext. The probe follows redirects (a
 * reverse proxy sending `http` to `https`, or to the base path Komga sits under): the address that answered is
 * kept, base path included, so that the sign-in does not go through the redirect again.
 */
internal fun komgaAnsweringAddress(typed: String, answeredAt: HttpUrl): String? {
    if (answeredAt == "$typed$ProvidersPath".toHttpUrlOrNull()) return typed
    // The cleartext warning is only shown for an address typed with `http`.
    if (typed.toHttpUrlOrNull()?.isHttps == true && !answeredAt.isHttps) return null
    val path = answeredAt.encodedPath
    if (!path.endsWith(ProvidersPath)) return null
    return answeredAt.newBuilder()
        .encodedPath(path.removeSuffix(ProvidersPath).ifEmpty { "/" })
        .query(null)
        .fragment(null)
        .build()
        .toString()
        .trimEnd('/')
}

/**
 * A Komga server is one whose two public answers are Komga's: its providers' route answers a JSON array of
 * providers (empty when none is set up), and its account's route, asked without credentials, refuses with a Basic
 * challenge. Both, strictly: a web page, a refusal of the providers, or a 401 that challenges for anything else is
 * another server's, which another kind may know. A failing server is a failure: nothing is known of it.
 *
 * The client it is given should time out quickly: the probe comes after BookOrbit's, and a server that does not
 * answer must not make the user wait twice as long.
 */
internal class KomgaProbe(
    private val api: KomgaPublicApi,
    private val errors: KomgaErrors,
) : ServerProbe {

    override suspend fun probe(address: String): ApiResult<ProbeAnswer> = errors.call(KomgaCall.Probe) {
        val answering = api.streamProviders(address) { providers ->
            providers.failingOnServerError()
            val listed = providers.status.isSuccess() && isProviderList(providers.bodyAsChannel())
            val resolved = komgaAnsweringAddress(address, providers.request.url.toString().toHttpUrl())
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

    /** The answer, unless the server failed: a failure then, as the errors say it. */
    private fun HttpResponse.failingOnServerError(): HttpResponse {
        if (status.value in ServerErrors) throw KomgaHttpException(status.value)
        return this
    }

    /** Whether [channel] holds a JSON array (within [MaxProvidersBytes]) whose every element names a provider id. */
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
