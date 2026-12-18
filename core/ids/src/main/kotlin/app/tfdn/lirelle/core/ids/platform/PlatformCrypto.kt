package app.tfdn.lirelle.core.ids.platform

import java.security.MessageDigest
import java.security.SecureRandom

private val Random = SecureRandom()

/** Computes the SHA-256 digest of [bytes]. Isolated here so Phase 2 KMP can provide an iOS `actual`. */
fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)

/** Computes the lowercase hexadecimal SHA-256 digest of [bytes]. */
fun sha256Hex(bytes: ByteArray): String = sha256(bytes).toHexString()

/** Computes the lowercase hexadecimal SHA-256 digest of the UTF-8 encoding of [text]. */
fun sha256Hex(text: String): String = sha256Hex(text.encodeToByteArray())

/** Returns [size] cryptographically strong random bytes. */
fun secureRandomBytes(size: Int): ByteArray = ByteArray(size).also(Random::nextBytes)
