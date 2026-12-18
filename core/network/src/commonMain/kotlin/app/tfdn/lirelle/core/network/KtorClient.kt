package app.tfdn.lirelle.core.network

import kotlinx.serialization.json.Json

/**
 * Default JSON configuration for Ktor clients: unknown fields added by newer servers are ignored, and omitted
 * nullable properties are not serialized as explicit nulls.
 */
val DefaultKtorJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}
