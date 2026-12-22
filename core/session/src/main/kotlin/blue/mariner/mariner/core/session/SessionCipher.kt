package blue.mariner.mariner.core.session

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.AEADBadTagException
import javax.crypto.BadPaddingException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

open class SessionCipherException(cause: Throwable) : Exception("Session encryption failure", cause)

/** Stored ciphertext is malformed or failed authentication and can never decrypt. */
class CorruptSessionCiphertextException(cause: Throwable) : SessionCipherException(cause)

/** Key material or the security provider was temporarily unavailable; keep stored bytes. */
class SessionCipherUnavailableException(cause: Throwable) : SessionCipherException(cause)

/** Encrypts and decrypts the persisted session record. */
interface SessionCipher {
    fun encrypt(plaintext: ByteArray): ByteArray

    fun decrypt(ciphertext: ByteArray): ByteArray
}

/** AES-GCM envelope with a random 12-byte IV prefixed to the ciphertext. */
internal class AesGcmSessionCipher(private val keyProvider: () -> SecretKey) : SessionCipher {
    override fun encrypt(plaintext: ByteArray): ByteArray = try {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, keyProvider())
        val iv = cipher.iv
        if (iv.size != IV_LENGTH) {
            throw SessionCipherUnavailableException(IllegalStateException("Bad IV"))
        }
        iv + cipher.doFinal(plaintext)
    } catch (error: SessionCipherException) {
        throw error
    } catch (error: Exception) {
        throw SessionCipherUnavailableException(error)
    }

    override fun decrypt(ciphertext: ByteArray): ByteArray {
        if (ciphertext.size < IV_LENGTH + TAG_LENGTH) {
            throw CorruptSessionCiphertextException(
                IllegalArgumentException("Truncated ciphertext")
            )
        }
        return try {
            val iv = ciphertext.copyOfRange(0, IV_LENGTH)
            val payload = ciphertext.copyOfRange(IV_LENGTH, ciphertext.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, keyProvider(), GCMParameterSpec(TAG_BITS, iv))
            cipher.doFinal(payload)
        } catch (error: AEADBadTagException) {
            throw CorruptSessionCiphertextException(error)
        } catch (error: BadPaddingException) {
            throw CorruptSessionCiphertextException(error)
        } catch (error: SessionCipherException) {
            throw error
        } catch (error: Exception) {
            throw SessionCipherUnavailableException(error)
        }
    }

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_LENGTH = 12
        const val TAG_BITS = 128
        const val TAG_LENGTH = TAG_BITS / 8
    }
}

/** Android Keystore-backed AES-GCM cipher for the session record. */
class AndroidKeystoreSessionCipher(private val alias: String = DEFAULT_ALIAS) : SessionCipher {
    private val delegate = AesGcmSessionCipher { keyOrCreate() }

    override fun encrypt(plaintext: ByteArray): ByteArray = delegate.encrypt(plaintext)

    override fun decrypt(ciphertext: ByteArray): ByteArray = delegate.decrypt(ciphertext)

    private fun keyOrCreate(): SecretKey = existingKey() ?: createKey()

    private fun existingKey(): SecretKey? {
        val store = KeyStore.getInstance(ANDROID_KEYSTORE)
        store.load(null)
        return store.getKey(alias, null) as? SecretKey
    }

    private fun createKey(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(false)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val DEFAULT_ALIAS = "mariner.session"
    }
}
