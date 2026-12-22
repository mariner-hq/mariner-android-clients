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
class AppLanguagePreferencesTest {
    @Test
    fun `store restore and clear persist a normalized supported code`() = runTest {
        withPreferences { preferences, dataStore ->
            assertNull(preferences.restore())

            preferences.store(" FR ")
            assertEquals("fr", preferences.restore())
            assertEquals(
                "fr",
                dataStore.data.first()[stringPreferencesKey("interface_language_override")]
            )

            preferences.store("en")
            assertEquals("en", preferences.restore())

            preferences.clear()
            assertNull(preferences.restore())
        }
    }

    @Test
    fun `blank unsupported and corrupt values clear the override safely`() = runTest {
        withPreferences { preferences, dataStore ->
            preferences.store("de")
            preferences.store("")
            assertNull(preferences.restore())

            preferences.store("arabic")
            assertNull(preferences.restore())

            dataStore.edit {
                it[stringPreferencesKey("interface_language_override")] = "zhx"
            }
            assertNull(preferences.restore())
            assertNull(dataStore.data.first()[stringPreferencesKey("interface_language_override")])

            dataStore.edit {
                it[stringPreferencesKey("interface_language_override")] = "AR"
            }
            assertEquals("ar", preferences.restore())
            assertEquals(
                "ar",
                dataStore.data.first()[stringPreferencesKey("interface_language_override")]
            )
        }
    }

    @Test
    fun `in memory language preferences normalize and clear`() = runTest {
        val preferences = InMemoryAppLanguagePreferences("ES")
        assertEquals("es", preferences.restore())
        assertEquals("es", preferences.storedValue)

        preferences.store(" pt ")
        assertEquals("pt", preferences.restore())

        preferences.store("english")
        assertNull(preferences.restore())

        preferences.store(null)
        assertNull(preferences.restore())
    }

    private suspend fun withPreferences(
        block: suspend (DataStoreAppLanguagePreferences, DataStore<Preferences>) -> Unit
    ) {
        val directory = Files.createTempDirectory("mariner-language-test").toFile()
        val file = File(directory, "language.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(produceFile = { file })
        try {
            block(DataStoreAppLanguagePreferences(dataStore), dataStore)
        } finally {
            directory.deleteRecursively()
        }
    }
}
