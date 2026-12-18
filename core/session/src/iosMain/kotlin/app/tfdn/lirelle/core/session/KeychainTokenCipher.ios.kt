@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package app.tfdn.lirelle.core.session

import app.tfdn.lirelle.core.ids.platform.secureRandomBytes
import app.tfdn.lirelle.core.ids.platform.sha256
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreCrypto.CCCrypt
import platform.CoreCrypto.CCHmac
import platform.CoreCrypto.kCCAlgorithmAES
import platform.CoreCrypto.kCCBlockSizeAES128
import platform.CoreCrypto.kCCDecrypt
import platform.CoreCrypto.kCCEncrypt
import platform.CoreCrypto.kCCHmacAlgSHA256
import platform.CoreCrypto.kCCOptionPKCS7Padding
import platform.CoreCrypto.kCCSuccess
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.create
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import platform.posix.memcpy
import platform.posix.size_tVar
import kotlin.io.encoding.Base64
import okio.IOException

/**
 * Authenticated AES-256-CBC + HMAC-SHA256 (Encrypt-then-MAC) cipher backed by a 256-bit master key stored in
 * the iOS Keychain (`kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`).
 */
class KeychainTokenCipher internal constructor(
    private val loadOrCreateMasterKey: () -> ByteArray,
) : TokenCipher {

    constructor() : this(::loadOrCreateKeychainKey)

    private val masterKey: ByteArray by lazy(loadOrCreateMasterKey)
    private val encKey: ByteArray by lazy { sha256(masterKey + EncDomain) }
    private val macKey: ByteArray by lazy { sha256(masterKey + MacDomain) }

    override fun encrypt(plainText: String): String {
        val iv = secureRandomBytes(IvBytes)
        val plainBytes = plainText.encodeToByteArray()
        val encrypted = aesCbc(kCCEncrypt, encKey, iv, plainBytes)
        val ivAndCipher = iv + encrypted
        val mac = hmacSha256(macKey, ivAndCipher)
        return Base64.Default.encode(ivAndCipher + mac)
    }

    @Suppress("TooGenericExceptionCaught")
    override fun decrypt(cipherText: String): String? = try {
        decryptOrThrow(cipherText)
    } catch (_: Exception) {
        null
    }

    override fun decryptOrThrow(cipherText: String): String? {
        val bytes = try {
            Base64.Default.decode(cipherText)
        } catch (_: IllegalArgumentException) {
            return null
        }
        val validLength = bytes.size >= IvBytes + BlockBytes + MacBytes
        if (!validLength) return null
        val ivAndCipher = bytes.copyOfRange(0, bytes.size - MacBytes)
        val providedMac = bytes.copyOfRange(bytes.size - MacBytes, bytes.size)
        val expectedMac = hmacSha256(macKey, ivAndCipher)
        if (!constantTimeEquals(providedMac, expectedMac)) return null
        val iv = ivAndCipher.copyOfRange(0, IvBytes)
        val cipherBytes = ivAndCipher.copyOfRange(IvBytes, ivAndCipher.size)
        return aesCbcOrNull(kCCDecrypt, encKey, iv, cipherBytes)?.decodeToString()
    }

    private companion object {
        const val Service = "app.tfdn.lirelle.session"
        const val Account = "lirelle.session"
        const val KeyBytes = 32
        const val IvBytes = 16
        const val BlockBytes = 16
        const val MacBytes = 32
        const val QueryCapacity = 5L
        val EncDomain = "enc".encodeToByteArray()
        val MacDomain = "mac".encodeToByteArray()

        fun loadOrCreateKeychainKey(): ByteArray {
            val existing = readKeychainKey()
            if (existing != null) return existing
            val fresh = secureRandomBytes(KeyBytes)
            storeKeychainKey(fresh)
            return fresh
        }

        fun readKeychainKey(): ByteArray? = memScoped {
            val query = CFDictionaryCreateMutable(null, QueryCapacity, null, null)
                ?: throw IOException("Could not allocate Keychain query")
            val serviceRef = CFBridgingRetain(Service)
            val accountRef = CFBridgingRetain(Account)
            try {
                CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
                CFDictionarySetValue(query, kSecAttrService, serviceRef)
                CFDictionarySetValue(query, kSecAttrAccount, accountRef)
                CFDictionarySetValue(query, kSecReturnData, kCFBooleanTrue)
                CFDictionarySetValue(query, kSecMatchLimit, kSecMatchLimitOne)

                val result = alloc<CFTypeRefVar>()
                val status = SecItemCopyMatching(query, result.ptr)
                if (status == errSecItemNotFound) return null
                if (status != errSecSuccess) {
                    throw IOException("Keychain lookup failed with status $status")
                }
                val data = CFBridgingRelease(result.value) as? NSData
                    ?: throw IOException("Keychain returned non-NSData entry")
                data.toByteArray()
            } finally {
                CFRelease(query)
                serviceRef?.let { CFRelease(it) }
                accountRef?.let { CFRelease(it) }
            }
        }

        fun storeKeychainKey(key: ByteArray) {
            val query = CFDictionaryCreateMutable(null, QueryCapacity, null, null)
                ?: throw IOException("Could not allocate Keychain add query")
            val serviceRef = CFBridgingRetain(Service)
            val accountRef = CFBridgingRetain(Account)
            val dataRef = CFBridgingRetain(key.toNsData())
            try {
                CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
                CFDictionarySetValue(query, kSecAttrService, serviceRef)
                CFDictionarySetValue(query, kSecAttrAccount, accountRef)
                CFDictionarySetValue(query, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
                CFDictionarySetValue(query, kSecValueData, dataRef)

                val status = SecItemAdd(query, null)
                if (status != errSecSuccess) {
                    throw IOException("Keychain store failed with status $status")
                }
            } finally {
                CFRelease(query)
                serviceRef?.let { CFRelease(it) }
                accountRef?.let { CFRelease(it) }
                dataRef?.let { CFRelease(it) }
            }
        }

        fun aesCbc(operation: UInt, key: ByteArray, iv: ByteArray, input: ByteArray): ByteArray =
            aesCbcOrNull(operation, key, iv, input)
                ?: throw IOException("AES-256-CBC operation failed")

        fun aesCbcOrNull(operation: UInt, key: ByteArray, iv: ByteArray, input: ByteArray): ByteArray? = memScoped {
            val output = ByteArray(input.size + kCCBlockSizeAES128.toInt())
            val outLength = alloc<size_tVar>()
            val status = key.usePinned { keyPinned ->
                iv.usePinned { ivPinned ->
                    output.usePinned { outPinned ->
                        if (input.isEmpty()) {
                            CCCrypt(
                                operation,
                                kCCAlgorithmAES,
                                kCCOptionPKCS7Padding,
                                keyPinned.addressOf(0),
                                key.size.convert(),
                                ivPinned.addressOf(0),
                                null,
                                0u,
                                outPinned.addressOf(0),
                                output.size.convert(),
                                outLength.ptr,
                            )
                        } else {
                            input.usePinned { inPinned ->
                                CCCrypt(
                                    operation,
                                    kCCAlgorithmAES,
                                    kCCOptionPKCS7Padding,
                                    keyPinned.addressOf(0),
                                    key.size.convert(),
                                    ivPinned.addressOf(0),
                                    inPinned.addressOf(0),
                                    input.size.convert(),
                                    outPinned.addressOf(0),
                                    output.size.convert(),
                                    outLength.ptr,
                                )
                            }
                        }
                    }
                }
            }
            val written = outLength.value
            if (status != kCCSuccess) null else output.copyOf(written.toInt())
        }

        fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
            val mac = ByteArray(MacBytes)
            key.usePinned { keyPinned ->
                data.usePinned { dataPinned ->
                    mac.usePinned { macPinned ->
                        CCHmac(
                            kCCHmacAlgSHA256,
                            keyPinned.addressOf(0),
                            key.size.convert(),
                            dataPinned.addressOf(0),
                            data.size.convert(),
                            macPinned.addressOf(0),
                        )
                    }
                }
            }
            return mac
        }

        fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean {
            if (a.size != b.size) return false
            var diff = 0
            for (i in a.indices) {
                diff = diff or (a[i].toInt() xor b[i].toInt())
            }
            return diff == 0
        }

        fun ByteArray.toNsData(): NSData = usePinned { pinned ->
            NSData.create(bytes = pinned.addressOf(0), length = size.convert())
        }

        fun NSData.toByteArray(): ByteArray {
            val size = length.toInt()
            if (size == 0) return ByteArray(0)
            val result = ByteArray(size)
            result.usePinned { pinned ->
                memcpy(pinned.addressOf(0), bytes, length)
            }
            return result
        }
    }
}
