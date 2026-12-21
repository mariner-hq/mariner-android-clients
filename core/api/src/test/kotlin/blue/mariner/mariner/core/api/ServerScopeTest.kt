package blue.mariner.mariner.core.api

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerScopeTest {
    private val scope = ServerScope("https://media.example.com/mariner/".toHttpUrl())

    @Test
    fun `accepts URLs inside the origin and mount`() {
        assertTrue(scope.contains("https://media.example.com/mariner/api/v1/items".toHttpUrl()))
    }

    @Test
    fun `rejects other origins, ports and schemes`() {
        assertFalse(scope.contains("http://media.example.com/mariner/api".toHttpUrl()))
        assertFalse(scope.contains("https://media.example.com:8443/mariner/api".toHttpUrl()))
        assertFalse(scope.contains("https://artwork.example.com/mariner/poster.jpg".toHttpUrl()))
    }

    @Test
    fun `rejects paths outside the mount`() {
        assertFalse(scope.contains("https://media.example.com/other/api".toHttpUrl()))
        assertFalse(scope.contains("https://media.example.com/mariner-extra/api".toHttpUrl()))
    }

    @Test
    fun `rejects traversal and nested encoding`() {
        assertFalse(ServerScope.safePath("/mariner/%2e%2e/secret"))
        assertFalse(ServerScope.safePath("/mariner/..%2fsecret"))
        assertFalse(ServerScope.safePath("/mariner/%252e%252e/x"))
        assertFalse(ServerScope.safePath("/mariner\\evil"))
        assertTrue(ServerScope.safePath("/mariner/api/v1/items/a%2Fb"))
    }

    @Test
    fun `rejects URLs with embedded credentials`() {
        assertFalse(ServerScope.isWebUrl("https://user:pass@media.example.com/".toHttpUrl()))
        assertTrue(ServerScope.isWebUrl("http://mariner.local:8096/".toHttpUrl()))
    }
}
