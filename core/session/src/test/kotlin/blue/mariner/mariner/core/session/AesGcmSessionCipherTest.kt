package blue.mariner.mariner.core.session

import java.security.KeyStoreException
import java.security.ProviderException
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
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
        assertThrows(CorruptSessionCiphertextException::class.java) {
            cipher.decrypt(byteArrayOf(1, 2, 3))
        }
        val encrypted = cipher.encrypt("secret".encodeToByteArray())
        encrypted[encrypted.size - 1] = (encrypted.last().toInt() xor 1).toByte()
        assertThrows(CorruptSessionCiphertextException::class.java) {
            cipher.decrypt(encrypted)
        }
    }

    @Test
    fun `android keystore creates keys only on encrypt and fails closed when missing`() {
        val keys = mutableMapOf<String, SecretKey>()
        val created = mutableListOf<String>()
        val androidCipher = AndroidKeystoreSessionCipher(
            alias = "mariner.session",
            keyLookup = { keys[it] },
            keyCreator = { alias ->
                created += alias
                key.also { keys[alias] = it }
            }
        )
        val plaintext = "mariner-session-secret".encodeToByteArray()

        assertThrows(SessionCipherUnavailableException::class.java) {
            androidCipher.decrypt(ByteArray(28))
        }
        assertEquals(emptyList<String>(), created)

        val encrypted = androidCipher.encrypt(plaintext)
        assertEquals(listOf("mariner.session"), created)
        assertArrayEquals(plaintext, androidCipher.decrypt(encrypted))

        keys.clear()
        assertThrows(SessionCipherUnavailableException::class.java) {
            androidCipher.decrypt(encrypted)
        }
        assertEquals(listOf("mariner.session"), created)
        assertThrows(CorruptSessionCiphertextException::class.java) {
            androidCipher.decrypt(ByteArray(3))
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
