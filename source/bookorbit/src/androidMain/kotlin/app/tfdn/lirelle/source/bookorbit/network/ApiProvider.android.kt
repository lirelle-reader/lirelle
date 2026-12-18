package app.tfdn.lirelle.source.bookorbit.network

import app.tfdn.lirelle.core.network.newKtorClient
import io.ktor.client.HttpClient
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

/**
 * Builds an [ApiProvider] backed by an OkHttp-powered Ktor [HttpClient].
 *
 * When [delegateRedirectsToOkHttp] is `true` (the default for authenticated and token-refresh clients),
 * OkHttp follows redirects so its auth interceptors guard credentials across hops. When `false` (used for
 * [BookOrbitProbe]), OkHttp redirects are disabled so Ktor follows them and updates `response.request.url`
 * to the final answering address.
 */
@Suppress("FunctionNaming") // Factory matching ApiProvider's commonMain constructor for OkHttp callers.
internal fun <T : Any> ApiProvider(
    client: OkHttpClient,
    json: Json = ApiJson,
    delegateRedirectsToOkHttp: Boolean = true,
    create: (HttpClient, String) -> T,
): ApiProvider<T> = ApiProvider(
    httpClient = newKtorClient(
        okHttp = if (delegateRedirectsToOkHttp) {
            client
        } else {
            client.newBuilder()
                .followRedirects(false)
                .followSslRedirects(false)
                .build()
        },
        json = json,
        followRedirects = true,
        delegateRedirectsToOkHttp = delegateRedirectsToOkHttp,
    ),
    create = create,
)
