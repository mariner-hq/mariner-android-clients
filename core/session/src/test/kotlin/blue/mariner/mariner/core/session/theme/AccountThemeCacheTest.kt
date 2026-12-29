package blue.mariner.mariner.core.session.theme

import blue.mariner.mariner.core.api.ResolvedTheme
import blue.mariner.mariner.core.api.ThemeBootPayload
import blue.mariner.mariner.core.session.CachedTheme
import blue.mariner.mariner.core.session.InMemoryThemeCachePreferences
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.core.session.ThemeCachePreferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class AccountThemeCacheTest {
    private val first = SessionSignOutFence("https://media.example.com", "1", 1L)
    private val theme = ResolvedTheme(id = "light", name = "Light", tokens = emptyMap())

    @Test
    fun `reset invalidates a startup snapshot already read from disk`() = runTest {
        val reading = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        val preferences = object : ThemeCachePreferences by InMemoryThemeCachePreferences() {
            override suspend fun restore(): CachedTheme {
                reading.complete(Unit)
                resume.await()
                return CachedTheme(theme, serverUrl = first.serverUrl, userId = first.userId)
            }
        }
        val cache = AccountThemeCache(preferences, this) { first }
        val snapshot = async { cache.restoreAtStartup() }
        reading.await()
        cache.clear()
        resume.complete(Unit)
        assertNull(snapshot.await())
        assertFalse(cache.hasOwner)
    }

    @Test
    fun `queued write cannot overwrite cached palette after same user replacement`() = runTest {
        val disk = InMemoryThemeCachePreferences()
        val cached = CachedTheme(theme, true, first.serverUrl, first.userId)
        disk.store(cached)
        var current = first
        val cache = AccountThemeCache(disk, this) { current }
        cache.restoreAtStartup()
        cache.store(first, ThemeBootPayload(theme.copy(id = "old-request"), false))
        current = first.copy(generation = first.generation + 1)
        testScheduler.runCurrent()
        assertEquals(cached, disk.stored)
        assertFalse(cache.belongsToAnotherAccount(current))
    }

    @Test
    fun `switching servers during a write leaves the new account on disk`() = runTest {
        val writing = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        val disk = InMemoryThemeCachePreferences()
        val preferences = object : ThemeCachePreferences by disk {
            override suspend fun store(cached: CachedTheme) {
                if (cached.serverUrl == first.serverUrl) {
                    writing.complete(Unit)
                    resume.await()
                }
                disk.store(cached)
            }
        }
        var current = first
        val cache = AccountThemeCache(preferences, this) { current }
        cache.store(first, ThemeBootPayload(theme, true))
        writing.await()
        current = first.copy(serverUrl = "https://other.example.com")
        cache.clear()
        cache.store(current, ThemeBootPayload(theme, false))
        testScheduler.runCurrent()
        resume.complete(Unit)
        testScheduler.advanceUntilIdle()
        assertEquals(CachedTheme(theme, false, current.serverUrl, current.userId), disk.stored)
    }
}
