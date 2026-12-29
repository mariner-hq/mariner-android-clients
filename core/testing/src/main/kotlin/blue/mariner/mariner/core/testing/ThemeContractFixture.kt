package blue.mariner.mariner.core.testing

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.session.CachedTheme
import blue.mariner.mariner.core.session.InMemoryThemeCachePreferences
import blue.mariner.mariner.core.session.theme.ThemeStore
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

/** Shared behavior exercised against each shell's actual repository and localized errors. */
class ThemeContractFixture(
    private val repository: ThemeStore,
    private val gateway: FakeThemeGateway,
    private val cache: InMemoryThemeCachePreferences
) {
    private suspend fun start() {
        repository.start()
        repository.awaitReady()
        repository.onRestoreCompleted(signedIn = true)
    }

    suspend fun authenticatedBoot() {
        val light = sampleTheme()
        gateway.bootHandler = { sampleThemePayload(light, engineEnabled = true) }

        start()
        repository.state.first { it.bootSettled }

        assertEquals("mariner-light", repository.state.value.resolvedThemeId)
        assertTrue(repository.state.value.engineEnabled)
        assertEquals("mariner-light", MarinerThemeRuntime.current.id)
        assertEquals("Mariner Light", MarinerThemeRuntime.current.name)
        assertEquals("#f8fafc", MarinerThemeRuntime.current.tokenValue("background"))
        assertEquals("mariner-light", cache.stored?.theme?.id)
        assertEquals("https://media.example.com", cache.stored?.serverUrl)
        assertEquals("user-1", cache.stored?.userId)
        assertEquals(1, gateway.bootCalls)
    }

    suspend fun cachedBootFailure() {
        val cachedTheme = sampleTheme(
            id = "cached-paper",
            name = "Cached Paper",
            background = "#faf7f2"
        )
        cache.store(
            CachedTheme(
                theme = cachedTheme,
                engineEnabled = true,
                serverUrl = "https://media.example.com",
                userId = "user-1"
            )
        )
        val bootGate = CompletableDeferred<Unit>()
        gateway.bootHandler = {
            bootGate.await()
            throw MarinerError.Network(IOException("offline"))
        }
        repository.start()
        repository.awaitReady()
        assertEquals("cached-paper", MarinerThemeRuntime.current.id)
        assertFalse(repository.state.value.bootSettled)
        assertEquals(0, gateway.bootCalls)
        assertEquals("#faf7f2", MarinerThemeRuntime.current.tokenValue("background"))

        repository.onRestoreCompleted(signedIn = true)
        assertEquals(1, gateway.bootCalls)
        assertEquals("cached-paper", MarinerThemeRuntime.current.id)
        bootGate.complete(Unit)
        repository.state.first { it.bootSettled }

        assertEquals("cached-paper", MarinerThemeRuntime.current.id)
        assertEquals("#faf7f2", MarinerThemeRuntime.current.tokenValue("background"))
        assertFalse(repository.state.value.bootLoading)
        assertTrue(repository.state.value.engineEnabled)
        assertEquals("cached-paper", cache.stored?.theme?.id)
    }

    suspend fun catalogRetry(offlineMessage: String) {
        val bootGate = CompletableDeferred<Unit>()
        val themesGate = CompletableDeferred<Unit>()
        gateway.bootHandler = {
            bootGate.await()
            sampleThemePayload(engineEnabled = true)
        }
        gateway.themesHandler = {
            themesGate.await()
            listOf(
                sampleThemeSummary("mariner-dark", "Mariner Dark", "Default dark"),
                sampleThemeSummary("paper", "Paper", "Warm paper")
            )
        }
        start()
        repository.loadCatalog()
        assertEquals(0, gateway.themesCalls)

        bootGate.complete(Unit)
        repository.state.first { it.bootSettled }
        repository.loadCatalog()
        repository.state.first { it.catalogLoading }
        assertEquals(1, gateway.themesCalls)

        themesGate.complete(Unit)
        repository.state.first { it.catalog.size == 2 }
        assertEquals("paper", repository.state.value.catalog[1].id)
        assertEquals("Warm paper", repository.state.value.catalog[1].description)
        assertFalse(repository.state.value.catalogLoading)

        gateway.themesHandler = {
            throw MarinerError.Network(IOException("offline"))
        }
        repository.retryCatalog()
        repository.state.first { it.catalogError != null }
        assertEquals(
            offlineMessage,
            repository.state.value.catalogError
        )
        assertEquals(2, gateway.themesCalls)

        gateway.themesHandler = {
            listOf(sampleThemeSummary("paper", "Paper"))
        }
        repository.retryCatalog()
        repository.state.first { !it.catalogLoading && it.catalogError == null }
        assertEquals(listOf("paper"), repository.state.value.catalog.map { it.id })
        assertEquals(3, gateway.themesCalls)
    }

    suspend fun disabledEngine() {
        gateway.bootHandler = {
            sampleThemePayload(
                sampleTheme(id = "mariner-dark", scheme = "dark", background = "#131314"),
                engineEnabled = false
            )
        }
        start()
        repository.state.first { it.bootSettled }

        assertFalse(repository.state.value.engineEnabled)
        assertEquals("mariner-dark", repository.state.value.resolvedThemeId)
        repository.loadCatalog()
        repository.retryCatalog()
        assertEquals(0, gateway.themesCalls)
        assertTrue(repository.state.value.catalog.isEmpty())
        assertNull(repository.state.value.catalogError)
    }

    suspend fun backgroundDuringBoot() {
        val gate = CompletableDeferred<Unit>()
        gateway.bootHandler = {
            gate.await()
            throw MarinerError.Network(IOException("offline"))
        }
        start()
        assertEquals(1, gateway.bootCalls)
        repository.onBackground()
        assertFalse(repository.state.value.bootLoading)
        gate.complete(Unit)
        assertFalse(repository.state.value.bootLoading)
        assertFalse(repository.state.value.bootSettled)

        gateway.bootHandler = { sampleThemePayload() }
        repository.onForeground()
        repository.state.first { it.bootSettled }
        assertEquals("mariner-light", repository.state.value.resolvedThemeId)
    }

    suspend fun backgroundDuringSelection() {
        val paper = sampleTheme(
            id = "paper",
            name = "Paper",
            background = "#faf7f2",
            accent = "#b45309"
        )
        val bootStart = CompletableDeferred<Unit>()
        val bootGate = CompletableDeferred<Unit>()
        var bootCalls = 0
        gateway.bootHandler = {
            bootCalls += 1
            if (bootCalls == 1) {
                sampleThemePayload(sampleTheme(id = "mariner-dark", scheme = "dark"))
            } else {
                bootStart.complete(Unit)
                bootGate.await()
                sampleThemePayload(paper)
            }
        }
        gateway.themesHandler = { listOf(sampleThemeSummary("paper", "Paper")) }

        start()
        repository.state.first { it.bootSettled }
        repository.loadCatalog()
        repository.state.first { it.catalog.size == 1 }

        repository.selectTheme("paper")
        bootStart.await()
        repository.onBackground()
        assertFalse(repository.state.value.bootLoading)
        assertFalse(repository.state.value.selectingTheme)

        gateway.bootHandler = { sampleThemePayload(paper) }
        repository.onForeground()
        repository.state.first { it.resolvedThemeId == "paper" }
        assertEquals("paper", MarinerThemeRuntime.current.id)
        assertEquals("#faf7f2", MarinerThemeRuntime.current.tokenValue("background"))
        assertTrue(gateway.bootCalls >= 3)
        assertEquals("paper", cache.stored?.theme?.id)
    }
}
