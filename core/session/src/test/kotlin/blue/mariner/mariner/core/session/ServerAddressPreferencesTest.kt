package blue.mariner.mariner.core.session

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ServerAddressPreferencesTest {
    @Test
    fun `remember normalizes and stores the address for restore`() = runTest {
        withPreferences { preferences, dataStore ->
            val saved = preferences.remember(" Media.Example.com:8097/mariner/?x=1#frag ")

            assertEquals("http://media.example.com:8097/mariner", saved)
            assertEquals("http://media.example.com:8097/mariner", preferences.restore())
            val raw = dataStore.data.first()[stringPreferencesKey("last_server_address")]
            assertEquals("http://media.example.com:8097/mariner", raw)
        }
    }

    @Test
    fun `restore normalizes legacy stored values`() = runTest {
        withPreferences { preferences, dataStore ->
            dataStore.edit {
                it[stringPreferencesKey("last_server_address")] =
                    "HTTPS://Media.Example.com/mariner/"
            }

            assertEquals("https://media.example.com/mariner", preferences.restore())
            assertEquals(
                "https://media.example.com/mariner",
                dataStore.data.first()[stringPreferencesKey("last_server_address")]
            )
        }
    }

    @Test
    fun `invalid address is rejected without overwriting the remembered value`() = runTest {
        withPreferences { preferences, _ ->
            preferences.remember("https://media.example.com")

            assertNull(preferences.remember("ftp://media.example.com"))
            assertNull(preferences.remember("https://user:pass@media.example.com"))
            assertEquals("https://media.example.com", preferences.restore())
        }
    }

    @Test
    fun `clear removes the remembered address`() = runTest {
        withPreferences { preferences, _ ->
            preferences.remember("https://media.example.com")
            preferences.clear()

            assertNull(preferences.restore())
        }
    }

    @Test
    fun `in memory preferences normalize saves and restores`() = runTest {
        val preferences = InMemoryServerAddressPreferences()

        assertEquals(
            "http://media.example.com/mariner",
            preferences.remember("media.example.com/mariner/")
        )
        assertEquals("http://media.example.com/mariner", preferences.restore())
        assertNull(preferences.remember("ftp://invalid"))
        assertEquals("http://media.example.com/mariner", preferences.restore())
        preferences.clear()
        assertNull(preferences.restore())
    }

    private suspend fun withPreferences(
        block: suspend (DataStoreServerAddressPreferences, DataStore<Preferences>) -> Unit
    ) {
        val directory = Files.createTempDirectory("mariner-address-test").toFile()
        val file = File(directory, "address.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(produceFile = { file })
        try {
            block(DataStoreServerAddressPreferences(dataStore), dataStore)
        } finally {
            directory.deleteRecursively()
        }
    }
}
