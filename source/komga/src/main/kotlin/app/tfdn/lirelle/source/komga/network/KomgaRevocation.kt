package app.tfdn.lirelle.source.komga.network

import app.tfdn.lirelle.core.network.NetworkDiagnostics
import app.tfdn.lirelle.core.network.NetworkLog
import app.tfdn.lirelle.core.network.newKtorClient
import app.tfdn.lirelle.core.session.Credential
import app.tfdn.lirelle.core.session.kindAndFrames
import io.ktor.client.statement.request
import io.ktor.http.isSuccess
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

/**
 * How long a revocation may take, from its connection to its last byte: the app has let go of the key already,
 * and a server that does not answer is not waited for.
 */
private val RevocationTimeout: Duration = 10.seconds

/**
 * Revokes the device's keys on a Komga server — whether a profile still holds them or not: a key lasts until it is
 * revoked, and one the app has let go of would otherwise stay valid for ever. Only the keys the app made: one the
 * user pasted is theirs, and nothing is sent for it.
 *
 * Through the sign-in's client, made from the public one ([komgaSignInClient]): the key goes to its server only,
 * never along a redirect to another; and given up after [timeout].
 */
internal class KomgaRevocation(
    publicClient: OkHttpClient,
    json: Json,
    timeout: Duration = RevocationTimeout,
    private val log: () -> NetworkLog = { NetworkDiagnostics.log },
) {

    private val api = KomgaPublicApi(
        newKtorClient(
            komgaSignInClient(publicClient)
                .newBuilder()
                .callTimeout(timeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
                .build(),
            json,
            delegateRedirectsToOkHttp = true,
        ),
    )

    /**
     * Revokes [key] on [serverUrl] when the app made it, proven by [with] — the key itself, or another key of the
     * account — to the end even when the caller goes away, and at best: a server out of reach, or one that refuses,
     * keeps it, and nothing more can be done — the user can revoke it in Komga's web interface. A key left valid is
     * told to [log] (nowhere unless a debug build says so): by the answer's status and path, or by why no answer
     * came; never the key, nor the server.
     */
    @Suppress("TooGenericExceptionCaught") // Nothing the revocation throws may hide why it was made.
    suspend fun revoke(serverUrl: String, key: Credential.ApiKey, with: String = key.key) {
        if (!key.ownedByApp) return
        withContext(NonCancellable) {
            try {
                val answer = api.revokeKey(serverUrl, with, key.keyId)
                if (!answer.status.isSuccess()) {
                    log().warn("Komga key not revoked: ${answer.status.value} on ${answer.request.url.encodedPath}")
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Exception) {
                // Its kind only: an exception's message may name the server.
                log().warn("Komga key not revoked: ${failure.kindAndFrames()}")
            }
            Unit
        }
    }
}
