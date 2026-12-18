package app.tfdn.lirelle.core.session

import okio.IOException

interface TokenCipher {
    fun encrypt(plainText: String): String

    /** Returns null when [cipherText] cannot be decrypted, for example after the key was lost. */
    fun decrypt(cipherText: String): String?

    /**
     * [decrypt] for who is about to delete what the text gave access to, and must first know why it cannot be
     * read: a keystore that fails for a moment is not an account that left.
     *
     * @return null when [cipherText] can never be read again: the key is gone or was invalidated for good, or
     *   the text is not what this key encrypted.
     * @throws IOException when it could not be read for now: any other failure of the keystore. A cipher that
     *   cannot tell the two apart never throws.
     */
    fun decryptOrThrow(cipherText: String): String? = decrypt(cipherText)
}
