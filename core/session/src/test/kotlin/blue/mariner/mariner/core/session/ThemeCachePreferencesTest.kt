package blue.mariner.mariner.core.session

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import blue.mariner.mariner.core.api.ResolvedTheme
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ThemeCachePreferencesTest {
    @Test
    fun `store restore and clear a resolved theme with engine and owner`() = runTest {
        withPreferences { preferences, dataStore ->
            assertNull(preferences.restore())
            val cached = CachedTheme(
                theme = ResolvedTheme(
                    id = "mariner-light",
                    name = "Mariner Light",
                    tokens = mapOf("color-scheme" to "light", "background" to "#f8fafc")
                ),
                engineEnabled = false,
                serverUrl = "https://media.example.com",
                userId = "user-1"
            )

            preferences.store(cached)
            val restored = preferences.restore()
            assertEquals("mariner-light", restored?.theme?.id)
            assertEquals("#f8fafc", restored?.theme?.tokens?.get("background"))
            assertFalse(restored?.engineEnabled ?: true)
            assertEquals("https://media.example.com", restored?.serverUrl)
            assertEquals("user-1", restored?.userId)
            assertTrue(
                dataStore.data.first()[stringPreferencesKey("last_theme_boot")]
                    ?.contains("mariner-light") == true
            )

            preferences.clear()
            assertNull(preferences.restore())
        }
    }

    @Test
    fun `malformed or incomplete cached themes are removed safely`() = runTest {
        withPreferences { preferences, dataStore ->
            dataStore.edit { it[stringPreferencesKey("last_theme_boot")] = "not-json" }
            assertNull(preferences.restore())
            assertNull(dataStore.data.first()[stringPreferencesKey("last_theme_boot")])

            dataStore.edit {
                it[stringPreferencesKey("last_theme_boot")] = """{"theme":{"id":"","name":""}}"""
            }
            assertNull(preferences.restore())
            assertNull(dataStore.data.first()[stringPreferencesKey("last_theme_boot")])
        }
    }

    @Test
    fun `in memory cache stores and clears`() = runTest {
        val cached = CachedTheme(
            theme = ResolvedTheme(id = "paper", name = "Paper"),
            engineEnabled = true
        )
        val preferences = InMemoryThemeCachePreferences()
        assertNull(preferences.restore())
        preferences.store(cached)
        assertEquals(cached, preferences.restore())
        assertEquals(cached, preferences.stored)
        preferences.clear()
        assertNull(preferences.restore())
    }

    private suspend fun withPreferences(
        block: suspend (DataStoreThemeCachePreferences, DataStore<Preferences>) -> Unit
    ) {
        val directory = Files.createTempDirectory("mariner-theme-cache-test").toFile()
        val file = File(directory, "theme.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(produceFile = { file })
        try {
            block(DataStoreThemeCachePreferences(dataStore), dataStore)
        } finally {
            directory.deleteRecursively()
        }
    }
}
