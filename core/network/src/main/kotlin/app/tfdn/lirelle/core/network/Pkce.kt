package app.tfdn.lirelle.core.network

import app.tfdn.lirelle.core.ids.platform.secureRandomBytes
import app.tfdn.lirelle.core.ids.platform.sha256
import kotlin.io.encoding.Base64

/** PKCE (RFC 7636) helpers. [randomToken] also serves for the OIDC nonce. */
object Pkce {
    private const val TokenBytes = 32
    private val encoder = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

    fun randomToken(): String = encoder.encode(secureRandomBytes(TokenBytes))

    fun challenge(verifier: String): String = encoder.encode(sha256(verifier.encodeToByteArray()))
}
