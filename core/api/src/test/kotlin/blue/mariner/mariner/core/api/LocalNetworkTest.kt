package blue.mariner.mariner.core.api

import java.net.InetAddress
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalNetworkTest {
    @Test
    fun `local IP ranges use normalized hosts without changing cleartext warnings`() {
        listOf(
            "https://10.2.3.4:9876/media",
            "192.168.0.5",
            "172.16.0.1",
            "172.31.255.255",
            "100.64.0.1",
            "100.127.255.254",
            "169.254.1.1",
            "http://[fe80::abcd]",
            "[fc00::4]",
            "[fdab::1]",
            "[::ffff:192.168.2.1]"
        ).forEach { assertTrue(it, LocalNetwork.isLocal(it)) }
        assertTrue(ServerAddress.isCleartextRemote("192.168.0.5"))
        listOf(
            "localhost",
            "127.1.2.3",
            "[::1]",
            "[2001:db8::1]",
            "100.63.255.255",
            "100.128.0.0",
            "172.15.0.1",
            "172.32.0.1",
            "192.169.0.5",
            "ftp://10.1.2.3",
            "https://user:pass@media.local"
        ).forEach { assertFalse(it, LocalNetwork.isLocal(it)) }
        assertTrue(LocalNetwork.isLocal("[2001:db8::1]") { true })
    }

    @Test
    fun `local names avoid mDNS and split DNS only gates exclusively local answers`() {
        val noLookup: (String) -> Array<InetAddress> = { error("Unexpected DNS") }
        assertTrue(LocalNetwork.isLocal("https://Media.LOCAL.:443/base", noLookup))
        assertTrue(LocalNetwork.isLocal("nas.home.arpa", noLookup))
        assertFalse(LocalNetwork.isLocal("localhost.", noLookup))
        val local = InetAddress.getByName("10.2.3.4")
        val remote = InetAddress.getByName("203.0.113.1")
        val server = "https://media.example.org/10.2.3.4"
        assertTrue(
            LocalNetwork.isLocal(server, resolve = {
                assertEquals("media.example.org", it)
                arrayOf(local)
            })
        )
        assertFalse(LocalNetwork.isLocal(server, { arrayOf(local, remote) }))
        assertFalse(LocalNetwork.isLocal(server, { throw UnknownHostException() }))
        assertTrue(LocalNetwork.isLocal("nas:8080", { throw UnknownHostException() }))
    }
}
