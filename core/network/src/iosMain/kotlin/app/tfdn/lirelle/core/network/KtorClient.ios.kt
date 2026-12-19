package app.tfdn.lirelle.core.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.plugins.DefaultRequest
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.header
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

internal const val DefaultRequestTimeoutMs = 30_000L
internal const val DefaultLongTransferTimeoutMs = 180_000L

/**
 * Builds a Ktor [HttpClient] backed by Apple's `NSURLSession` ([Darwin]) carrying Lirelle's [UserAgent].
 */
fun newIosKtorClient(
    agent: UserAgent,
    json: Json? = DefaultKtorJson,
    followRedirects: Boolean = true,
    requestTimeoutMs: Long = DefaultRequestTimeoutMs,
): HttpClient = HttpClient(Darwin) {
    this.followRedirects = followRedirects
    expectSuccess = false
    install(DefaultRequest) {
        header(UserAgentHeader, agent.value)
    }
    install(HttpTimeout) {
        requestTimeoutMillis = requestTimeoutMs
        socketTimeoutMillis = requestTimeoutMs
    }
    if (json != null) {
        install(ContentNegotiation) {
            json(json)
        }
    }
}
