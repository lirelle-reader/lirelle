package app.tfdn.lirelle.core.ids.platform

/** Computes the SHA-256 digest of [bytes]. */
expect fun sha256(bytes: ByteArray): ByteArray

/** Computes the lowercase hexadecimal SHA-256 digest of [bytes]. */
fun sha256Hex(bytes: ByteArray): String = sha256(bytes).toHexString()

/** Computes the lowercase hexadecimal SHA-256 digest of the UTF-8 encoding of [text]. */
fun sha256Hex(text: String): String = sha256Hex(text.encodeToByteArray())

/** Returns [size] cryptographically strong random bytes. */
expect fun secureRandomBytes(size: Int): ByteArray
