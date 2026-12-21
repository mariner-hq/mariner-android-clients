package blue.mariner.mariner.core.api

import kotlinx.serialization.Serializable
import org.junit.Assert.assertEquals
import org.junit.Test

class MarinerJsonTest {
    @Serializable
    private data class Sample(val title: String, val year: Int = 0)

    @Test
    fun `ignores unknown additive fields and uses defaults`() {
        val decoded = MarinerJson.decodeFromString<Sample>(
            """{"title":"Test","unknown_field":true}"""
        )

        assertEquals("Test", decoded.title)
        assertEquals(0, decoded.year)
    }
}
