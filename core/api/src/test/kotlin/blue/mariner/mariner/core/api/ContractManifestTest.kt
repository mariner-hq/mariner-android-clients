package blue.mariner.mariner.core.api

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContractManifestTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `manifest fixture documents the pinned server contract`() {
        val manifest = load("contracts/openapi-used.json").jsonObject
        assertEquals(1, manifest.getValue("manifest_version").jsonPrimitive.content.toInt())
        assertEquals("mariner/openapi/spec.json", manifest.getValue("source").jsonPrimitive.content)
        assertTrue(manifest.getValue("spec_version").jsonPrimitive.content.isNotBlank())
        assertTrue(manifest.getValue("openapi").jsonPrimitive.content.isNotBlank())
    }

    @Test
    fun `endpoint catalog and manifest stay aligned`() {
        val manifest = load("contracts/openapi-used.json").jsonObject
        val manifestEndpoints = manifest.getValue("endpoints").jsonArray
        assertEquals(MarinerEndpointCatalog.all.size, manifestEndpoints.size)

        val templates = manifestEndpoints.map { endpoint ->
            val entry = endpoint.jsonObject
            val method = entry.getValue("method").jsonPrimitive.content
            val path = entry.getValue("path").jsonPrimitive.content
            assertTrue(entry.getValue("used_by").jsonArray.isNotEmpty())
            assertTrue(entry.getValue("success_statuses").jsonArray.isNotEmpty())
            "$method ${normalizeTemplate(path)}"
        }.toSet()

        val clientEndpoints = MarinerEndpointCatalog.all.map {
            "${it.method} ${normalizeTemplate(it.pathTemplate)}"
        }.toSet()
        assertEquals(clientEndpoints, templates)
    }

    @Test
    fun `DTO fixtures cover the manifest DTO set`() {
        val manifest = load("contracts/openapi-used.json").jsonObject
        val fixtures = load("contracts/openapi-dto-fixtures.json").jsonObject
        assertEquals(
            manifest.getValue("dtos").jsonObject.keys,
            fixtures.keys
        )
    }

    private fun load(name: String) = json.parseToJsonElement(
        checkNotNull(javaClass.classLoader?.getResourceAsStream(name)) {
            "missing contract resource $name"
        }.bufferedReader().use { it.readText() }
    )

    private fun normalizeTemplate(path: String): String =
        path.split('/').filter(String::isNotEmpty).joinToString("/") { segment ->
            if (segment.startsWith("{") && segment.endsWith("}")) "{}" else segment
        }
}
