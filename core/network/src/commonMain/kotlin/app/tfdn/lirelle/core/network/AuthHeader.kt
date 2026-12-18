package app.tfdn.lirelle.core.network

/**
 * A header that proves the profile's account to its server, as its source sends it: `Authorization: Bearer …` for
 * BookOrbit, `X-API-Key` for a key.
 */
data class AuthHeader(val name: String, val value: String) {
    /** Never prints the value: this text ends up in logs and in failed assertions. */
    override fun toString(): String = "AuthHeader($name: <redacted>)"
}
