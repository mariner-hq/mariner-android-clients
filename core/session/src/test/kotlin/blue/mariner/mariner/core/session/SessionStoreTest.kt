package blue.mariner.mariner.core.session

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SessionStoreTest {
    private val session = Session(
        serverUrl = "http://mariner.local:8097",
        sessionToken = "session-token",
        deviceToken = "device-token",
        username = "viewer",
        isAdmin = false
    )

    @Test
    fun `save and restore round trip credentials`() = runTest {
        val persistence = InMemorySessionPersistence()
        val store = SessionStore(persistence)

        store.save(session)
        assertEquals("session-token", store.current()?.sessionToken)
        assertEquals("device-token", store.current()?.deviceToken)

        val restored = SessionStore(persistence)
        restored.restore()
        assertEquals(session, restored.session.value)
    }

    @Test
    fun `clear removes persisted and in-memory state`() = runTest {
        val store = SessionStore(InMemorySessionPersistence(session))

        store.restore()
        store.clear()

        assertNull(store.session.value)
        assertNull(store.current())
    }
}
