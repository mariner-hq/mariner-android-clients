package blue.mariner.mariner.core.session

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SessionStorageFactoryTest {
    @Test
    fun `production factory helpers wire encrypted persistence and server address preferences`() =
        runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val key = SecretKeySpec(ByteArray(32) { (it * 3 + 1).toByte() }, "AES")
            val defaultPersistence = SessionStorageFactory.createSessionPersistence(context)
            val persistence = SessionStorageFactory.createSessionPersistence(
                context,
                AesGcmSessionCipher { key }
            )
            val addressPreferences = SessionStorageFactory.createServerAddressPreferences(context)
            val languagePreferences =
                SessionStorageFactory.createAppLanguagePreferences(context)
            val session = Session(
                serverUrl = "https://media.example.com/mariner",
                sessionToken = "session-token",
                deviceToken = "device-token",
                userId = "user-1",
                username = "alex",
                displayName = "Alex",
                isAdmin = false,
                profileKind = "standard"
            )

            assertTrue(defaultPersistence is EncryptedSessionPersistence)
            assertTrue(persistence is EncryptedSessionPersistence)
            assertTrue(addressPreferences is DataStoreServerAddressPreferences)
            assertTrue(languagePreferences is DataStoreAppLanguagePreferences)
            persistence.clear()
            addressPreferences.clear()
            languagePreferences.clear()

            persistence.write(session)
            val storedFile = context.filesDir.resolve("datastore/mariner_session.preferences_pb")
            assertTrue(storedFile.exists())
            assertFalse(storedFile.readBytes().decodeToString().contains("session-token"))
            assertEquals(session, persistence.read())

            assertEquals(
                "http://media.example.com/mariner",
                addressPreferences.remember("media.example.com/mariner/")
            )
            assertEquals("http://media.example.com/mariner", addressPreferences.restore())

            languagePreferences.store("fr")
            assertEquals("fr", languagePreferences.restore())

            persistence.clear()
            addressPreferences.clear()
            languagePreferences.clear()
            assertNull(persistence.read())
            assertNull(addressPreferences.restore())
            assertNull(languagePreferences.restore())
        }
}
