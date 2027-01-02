package blue.mariner.mariner.core.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalListApiTest {
    private val download = fixture("DownloadResponse")
    private val session = fixture("SessionResponse")

    @Test
    fun `downloads return all pages in server order even for repeated media items`() = apiTest {
        server.enqueue(jsonResponse(200, fixture("DownloadPage")))
        server.enqueue(jsonResponse(200, page(download.replace("download-1", "d2"), 1, true)))
        server.enqueue(jsonResponse(200, page(download.replace("download-1", "d3"), 2, false)))

        assertEquals(listOf("download-1", "d2", "d3"), client.downloads().map { it.id })
        server.expectRequest("GET", "/api/v1/downloads").assertScopedHeaders()
        server.expectRequest("GET", "/api/v1/downloads?offset=1&limit=1").assertScopedHeaders()
        server.expectRequest("GET", "/api/v1/downloads?offset=2&limit=1").assertScopedHeaders()
    }

    @Test
    fun `sessions follow server window and accept a short final page`() = apiTest {
        val other = session.replace("true", "false")
        val first = "$session,${other.replace("session-1", "s2")}"
        server.enqueue(jsonResponse(200, page(first, 0, true, 2)))
        server.enqueue(jsonResponse(200, page(other.replace("session-1", "s3"), 2, false, 2)))

        assertEquals(listOf("session-1", "s2", "s3"), client.ownSessions().map { it.id })
        server.expectRequest("GET", "/api/v1/me/sessions").assertScopedHeaders()
        server.expectRequest("GET", "/api/v1/me/sessions?offset=2&limit=2").assertScopedHeaders()
    }

    @Test
    fun `empty first page and legacy array are authoritative`() = apiTest {
        for (body in listOf("[]", page("", 0, false))) {
            repeat(2) { server.enqueue(jsonResponse(200, body)) }
            assertTrue(client.downloads().isEmpty())
            assertTrue(client.ownSessions().isEmpty())
        }
    }

    @Test
    fun `pages require explicit correctly typed metadata and complete windows`() = apiTest {
        val invalid = listOf(
            "{}",
            """{"offset":0,"limit":1,"items":[]}""",
            """{"offset":0,"limit":1,"has_more":false}""",
            """{"offset":"0","limit":1,"has_more":false,"items":[]}""",
            """{"offset":0,"limit":1,"has_more":"false","items":[]}""",
            page("", 0, true),
            page(download, 0, true, 2),
            page(download, 1, false),
            page("", 0, false, 0),
            page("", 0, false, 101),
            page("$download,$download", 0, false),
            page("{}", 0, false),
            "[$download,$download]",
            "[${download.replace("item-1", " ")}]"
        )
        for (body in invalid) {
            server.enqueue(jsonResponse(200, body))
            assertDecoding { client.downloads() }
        }
    }

    @Test
    fun `inconsistent continuation never exposes a prefix for offline reconciliation`() = apiTest {
        val second = download.replace("download-1", "d2")
        for (body in listOf(
            "[]",
            "null",
            page("", 1, false),
            page(second, 0, false),
            page(second, 1, false, 2),
            page(download, 1, false),
            page(second.replace("user-1", "other"), 1, false),
            page(second.replace("d2", " "), 1, false),
            page("{}", 1, false)
        )) {
            server.enqueue(jsonResponse(200, fixture("DownloadPage")))
            server.enqueue(jsonResponse(200, body))
            assertDecoding { client.downloads() }
        }
        server.enqueue(jsonResponse(206, "[]"))
        assertDecoding { client.downloads() }
    }

    @Test
    fun `sessions reject repeated identities`() = apiTest {
        server.enqueue(jsonResponse(200, page(session, 0, true)))
        server.enqueue(jsonResponse(200, page(session, 1, false)))
        assertDecoding { client.ownSessions() }
    }

    @Test
    fun `both lists propagate late authorization failure`() = apiTest {
        server.enqueue(jsonResponse(200, page(session, 0, true)))
        server.enqueue(unauthorizedResponse())
        assertUnauthorized { client.ownSessions() }

        server.enqueue(jsonResponse(200, fixture("DownloadPage")))
        server.enqueue(unauthorizedResponse())
        assertUnauthorized { client.downloads() }
    }

    private fun page(rows: String, offset: Int, more: Boolean, limit: Int = 1): String =
        """{"offset":$offset,"limit":$limit,"has_more":$more,"items":[$rows],"future":true}"""

    private suspend fun assertDecoding(block: suspend () -> Unit) {
        val failure = runCatching { block() }.exceptionOrNull()
        assertTrue("Expected decoding failure, got $failure", failure is MarinerError.Decoding)
    }
}
