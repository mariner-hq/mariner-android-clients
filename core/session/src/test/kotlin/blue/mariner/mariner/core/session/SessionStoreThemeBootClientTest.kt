package blue.mariner.mariner.core.session

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SessionStoreThemeBootClientTest {
    @Test
    fun `signed out theme boot client uses remembered server anonymously`() = runTest {
        MockWebServer().use { server ->
            val script = "(function(){var t={\"schema\":1,\"id\":\"mariner-light\"," +
                "\"name\":\"Mariner Light\"," +
                "\"tokens\":{\"background\":\"#f8fafc\",\"color-scheme\":\"light\"}};" +
                "var r=document.documentElement;window.__MARINER_THEME_ENGINE__=true;" +
                "window.__MARINER_THEME__=t;})();"
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .addHeader("Content-Type", "application/javascript")
                    .body(script)
                    .build()
            )
            server.start()
            val preferences = InMemoryServerAddressPreferences(server.url("/").toString())
            val store = SessionStore(InMemorySessionPersistence(), preferences)
            val client = store.themeBootClient()
            assertNotNull(client)
            val payload = client?.themeBoot()
            assertEquals("mariner-light", payload?.theme?.id)
            assertEquals(true, payload?.engineEnabled)
            val request = server.takeRequest()
            assertEquals("/api/v1/theme/boot.js", request.target)
            assertNull(request.headers["Authorization"])
            assertNull(request.headers["X-Mariner-Device"])
        }
    }

    @Test
    fun `theme boot client is null without a session or remembered server`() = runTest {
        val store = SessionStore(InMemorySessionPersistence(), InMemoryServerAddressPreferences())
        assertNull(store.themeBootClient())
    }
}
