package app.tfdn.lirelle.core.ids.platform

import java.security.MessageDigest
import java.security.SecureRandom

private val Random = SecureRandom()

actual fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)

actual fun secureRandomBytes(size: Int): ByteArray = ByteArray(size).also(Random::nextBytes)
