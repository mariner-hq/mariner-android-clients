package blue.mariner.mariner.core.session

import java.security.KeyStoreException
import java.security.ProviderException
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AesGcmSessionCipherTest {
    private val key = SecretKeySpec(ByteArray(32) { (it * 7 + 3).toByte() }, "AES")
    private val cipher = AesGcmSessionCipher { key }

    @Test
    fun `encrypts with a fresh IV and decrypts the original plaintext`() {
        val plaintext = "mariner-session-secret".encodeToByteArray()

        val first = cipher.encrypt(plaintext)
        val second = cipher.encrypt(plaintext)

        assertFalse(first.contentEquals(plaintext))
        assertFalse(first.contentEquals(second))
        assertArrayEquals(plaintext, cipher.decrypt(first))
        assertArrayEquals(plaintext, cipher.decrypt(second))
    }

    @Test
    fun `rejects truncated or tampered ciphertext as corrupt`() {
        val truncated = assertThrows(CorruptSessionCiphertextException::class.java) {
            cipher.decrypt(byteArrayOf(1, 2, 3))
        }
        assertTrue(truncated is SessionCipherException)
        val encrypted = cipher.encrypt("secret".encodeToByteArray())
        encrypted[encrypted.size - 1] = (encrypted.last().toInt() xor 1).toByte()
        assertThrows(CorruptSessionCiphertextException::class.java) {
            cipher.decrypt(encrypted)
        }
    }

    @Test
    fun `keystore and provider errors are transient not corrupt`() {
        listOf<Exception>(
            KeyStoreException("keystore locked"),
            ProviderException("provider busy")
        ).forEach { failure ->
            val failing = AesGcmSessionCipher { throw failure }

            val decryptError = assertThrows(SessionCipherUnavailableException::class.java) {
                failing.decrypt(ByteArray(28))
            }
            assertSame(failure, decryptError.cause)

            val encryptError = assertThrows(SessionCipherUnavailableException::class.java) {
                failing.encrypt("secret".encodeToByteArray())
            }
            assertSame(failure, encryptError.cause)
        }
    }
}
