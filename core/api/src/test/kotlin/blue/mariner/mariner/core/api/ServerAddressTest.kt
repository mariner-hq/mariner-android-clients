package blue.mariner.mariner.core.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerAddressTest {
    @Test
    fun `defaults missing scheme to http and trims trailing slash`() {
        assertEquals("http://mariner.local:8096", ServerAddress.normalize("mariner.local:8096/"))
    }

    @Test
    fun `preserves https, port and path prefix`() {
        assertEquals(
            "https://media.example.com/mariner",
            ServerAddress.normalize("https://media.example.com/mariner/?foo=bar#frag")
        )
    }

    @Test
    fun `accepts uppercase scheme and trims surrounding whitespace`() {
        assertEquals(
            "https://media.example.com",
            ServerAddress.normalize("  HTTPS://Media.Example.com/  ")
        )
    }

    @Test
    fun `rejects blank input`() {
        assertNull(ServerAddress.normalize("   "))
    }

    @Test
    fun `rejects unsupported schemes`() {
        assertNull(ServerAddress.normalize("ftp://media.example.com"))
        assertNull(ServerAddress.normalize("ws://media.example.com"))
    }

    @Test
    fun `rejects embedded credentials`() {
        assertNull(ServerAddress.normalize("https://user:secret@media.example.com"))
        assertNull(ServerAddress.normalize("https://user@media.example.com"))
    }

    @Test
    fun `rejects malformed hosts`() {
        assertNull(ServerAddress.normalize("https://"))
        assertNull(ServerAddress.normalize("http://exa mple.com"))
    }

    @Test
    fun `warns only for remote plain HTTP addresses`() {
        assertEquals(true, ServerAddress.isCleartextRemote("http://media.example.com"))
        assertEquals(false, ServerAddress.isCleartextRemote("http://localhost:7797"))
        assertEquals(false, ServerAddress.isCleartextRemote("http://192.168.1.10.local:7797"))
        assertEquals(false, ServerAddress.isCleartextRemote("https://media.example.com"))
        assertEquals(false, ServerAddress.isCleartextRemote("not a host"))
    }
}
