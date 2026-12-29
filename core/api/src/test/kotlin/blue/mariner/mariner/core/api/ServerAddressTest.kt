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
        assertNull(
            ServerAddress.normalize(
                "https://user:secret@media.example.com/mount/?token=hidden#fragment"
            )
        )
    }

    @Test
    fun `summary normalization preserves mount paths and removes query and fragment secrets`() {
        assertEquals(
            "https://media.example.com/mount",
            ServerAddress.normalize(
                " https://Media.Example.com/mount/?token=query-secret#fragment-secret "
            )
        )
        assertNull(
            ServerAddress.effectiveHttpAddress(
                "http://user:secret@media.example.com/mount/?token=hidden#fragment"
            )
        )
        assertNull(
            ServerAddress.effectiveRemoteHttpAddress(
                "http://user:secret/media.example.com/mount/?token=hidden#fragment"
            )
        )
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

    @Test
    fun `effective HTTP address normalizes inferred schemes paths and strips query fragments`() {
        assertEquals(
            "http://printer.local",
            ServerAddress.effectiveHttpAddress("printer.local")
        )
        assertEquals(
            "http://printer.local:7797/proxy",
            ServerAddress.effectiveHttpAddress("printer.local:7797/proxy/")
        )
        assertEquals(
            "http://localhost:7797/mount",
            ServerAddress.effectiveHttpAddress("http://localhost:7797/mount/")
        )
        assertEquals(
            "http://192.168.1.20:7797",
            ServerAddress.effectiveHttpAddress("192.168.1.20:7797")
        )
        assertEquals(
            "http://[2001:db8::1]:7797/proxy",
            ServerAddress.effectiveHttpAddress("[2001:db8::1]:7797/proxy")
        )
        assertEquals(
            "http://media.example.com:7797/mount",
            ServerAddress.effectiveHttpAddress(
                "http://media.example.com:7797/mount/?token=secret#frag"
            )
        )
        assertNull(ServerAddress.effectiveHttpAddress("https://media.example.com"))
        assertNull(ServerAddress.effectiveHttpAddress("ftp://media.example.com"))
        assertNull(ServerAddress.effectiveHttpAddress(""))
        assertNull(ServerAddress.effectiveHttpAddress("http://"))
        assertNull(ServerAddress.effectiveHttpAddress("http://user:secret@media.example.com"))
    }

    @Test
    fun `effective remote HTTP address keeps only non-local plain HTTP`() {
        assertEquals(
            "http://media.example.com:7797/mount",
            ServerAddress.effectiveRemoteHttpAddress(
                "media.example.com:7797/mount/?token=secret#frag"
            )
        )
        assertEquals(
            "http://192.168.1.20:7797",
            ServerAddress.effectiveRemoteHttpAddress("192.168.1.20:7797")
        )
        assertNull(ServerAddress.effectiveRemoteHttpAddress("http://localhost:7797"))
        assertNull(ServerAddress.effectiveRemoteHttpAddress("http://127.0.0.1:7797"))
        assertNull(ServerAddress.effectiveRemoteHttpAddress("http://printer.local:7797"))
        assertNull(ServerAddress.effectiveRemoteHttpAddress("https://media.example.com"))
        assertNull(ServerAddress.effectiveRemoteHttpAddress("http://user:secret@media.example.com"))
        assertNull(ServerAddress.effectiveRemoteHttpAddress(""))
    }
}
