package blue.mariner.mariner.offline

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest

/** Transport and cleanup tests need a real loopback client, without Room or WorkManager. */
internal class OfflineServerFixture(scope: CoroutineScope, val server: MockWebServer) :
    CoroutineScope by scope {
    val gateway = OfflineFakeSessionGateway(null)
    val session = gateway.connectTo(server.url("/").toString().trimEnd('/'))
    val key = requireNotNull(OfflineAccountIdentity.from(session))
}

internal fun offlineServerTest(block: suspend OfflineServerFixture.() -> Unit) {
    MockWebServer().use { server ->
        server.start()
        runBlocking { OfflineServerFixture(this, server).block() }
    }
}

internal fun MockWebServer.awaitRequest(): RecordedRequest =
    checkNotNull(takeRequest(5, TimeUnit.SECONDS)) { "No recorded request within five seconds" }
