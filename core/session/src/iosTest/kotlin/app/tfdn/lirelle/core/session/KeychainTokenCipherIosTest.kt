package app.tfdn.lirelle.core.session

import okio.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class KeychainTokenCipherIosTest {

    private val keyA = ByteArray(32) { (it + 1).toByte() }
    private val keyB = ByteArray(32) { (it + 42).toByte() }

    @Test
    fun encryptAndDecryptRoundTripsAcrossPayloads() {
        val cipher = KeychainTokenCipher { keyA }
        val payloads = listOf(
            "",
            "short",
            "eyJhbGciOiJSUzI1NiIsInR5cCI6IkpXVCJ9.payload.signature",
            "Été à Paris 📚 — café naïve",
        )
        for (plain in payloads) {
            val encrypted = cipher.encrypt(plain)
            assertNotEquals(plain, encrypted)
            assertEquals(plain, cipher.decrypt(encrypted))
            assertEquals(plain, cipher.decryptOrThrow(encrypted))
        }
    }

    @Test
    fun encryptUsesFreshIvPerCall() {
        val cipher = KeychainTokenCipher { keyA }
        val first = cipher.encrypt("same-token")
        val second = cipher.encrypt("same-token")
        assertNotEquals(first, second)
        assertEquals("same-token", cipher.decrypt(first))
        assertEquals("same-token", cipher.decrypt(second))
    }

    @Test
    fun wrongKeyOrTamperedCiphertextReturnsNull() {
        val cipherA = KeychainTokenCipher { keyA }
        val cipherB = KeychainTokenCipher { keyB }
        val encrypted = cipherA.encrypt("secret-refresh-token")

        assertNull(cipherB.decrypt(encrypted))
        assertNull(cipherB.decryptOrThrow(encrypted))

        val tampered = encrypted.dropLast(2) + if (encrypted.endsWith("AA")) "BB" else "AA"
        assertNull(cipherA.decrypt(tampered))
        assertNull(cipherA.decryptOrThrow(tampered))

        assertNull(cipherA.decrypt("not-valid-base64!!!"))
        assertNull(cipherA.decryptOrThrow("not-valid-base64!!!"))
    }

    @Test
    fun transientKeychainErrorThrowsOnDecryptOrThrowAndReturnsNullOnDecrypt() {
        val encrypted = KeychainTokenCipher { keyA }.encrypt("token")
        val lockedCipher = KeychainTokenCipher { throw IOException("Keychain locked") }

        assertNull(lockedCipher.decrypt(encrypted))
        assertFailsWith<IOException> { lockedCipher.decryptOrThrow(encrypted) }
    }
}
