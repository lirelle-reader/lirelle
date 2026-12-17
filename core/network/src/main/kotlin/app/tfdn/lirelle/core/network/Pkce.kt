package app.tfdn.lirelle.core.network

import java.security.MessageDigest
import java.security.SecureRandom
import kotlin.io.encoding.Base64

/** PKCE (RFC 7636) helpers. [randomToken] also serves for the OIDC nonce. */
object Pkce {
    private const val TokenBytes = 32
    private val random = SecureRandom()
    private val encoder = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

    fun randomToken(): String = encoder.encode(ByteArray(TokenBytes).also(random::nextBytes))

    fun challenge(verifier: String): String =
        encoder.encode(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
}
