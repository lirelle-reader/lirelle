package app.tfdn.lirelle.core.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

/**
 * Default JSON configuration for Ktor clients: unknown fields added by newer servers are ignored, and omitted
 * nullable properties are not serialized as explicit nulls.
 */
val DefaultKtorJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

/**
 * Builds a Ktor [HttpClient] backed by the preconfigured [okHttp] client so it shares the app's connection pool,
 * TLS configuration, [UserAgent], and any authentication or patience interceptors.
 *
 * `expectSuccess` is disabled so callers inspect HTTP status codes explicitly and map them through their source's
 * error rules.
 */
fun newKtorClient(
    okHttp: OkHttpClient,
    json: Json = DefaultKtorJson,
    followRedirects: Boolean = true,
    delegateRedirectsToOkHttp: Boolean = false,
): HttpClient = HttpClient(OkHttp) {
    engine {
        preconfigured = okHttp
        config {
            retryOnConnectionFailure(okHttp.retryOnConnectionFailure)
            if (delegateRedirectsToOkHttp) {
                followRedirects(okHttp.followRedirects)
                followSslRedirects(okHttp.followSslRedirects)
            }
        }
    }
    val ktorRedirects = followRedirects && !delegateRedirectsToOkHttp
    this.followRedirects = ktorRedirects
    if (ktorRedirects && okHttp.callTimeoutMillis > 0) {
        install(HttpTimeout) {
            requestTimeoutMillis = okHttp.callTimeoutMillis.toLong()
        }
    }
    expectSuccess = false
    install(ContentNegotiation) {
        json(json)
    }
}
