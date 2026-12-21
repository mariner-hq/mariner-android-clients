package blue.mariner.mariner.core.api

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        assertEquals(
            setOf(
                "POST api/v1/auth/login",
                "GET api/v1/auth/me",
                "POST api/v1/auth/logout",
                "GET api/v1/home"
            ),
            clientEndpoints
        )
    }

    @Test
    fun `endpoint catalog concrete paths match their templates`() {
        val manifest = load("contracts/openapi-used.json").jsonObject
        val manifestByKey = manifest.getValue("endpoints").jsonArray.associate { endpoint ->
            val entry = endpoint.jsonObject
            val key = "${entry.getValue("method").jsonPrimitive.content} " +
                normalizeTemplate(entry.getValue("path").jsonPrimitive.content)
            key to entry
        }

        MarinerEndpointCatalog.all.forEach { endpoint ->
            assertTrue(endpoint.pathTemplate.startsWith("/"))
            assertFalse(endpoint.path.startsWith("/"))
            assertEquals(
                normalizeTemplate(endpoint.pathTemplate),
                normalizeTemplate(endpoint.path)
            )
            val key = "${endpoint.method} ${normalizeTemplate(endpoint.pathTemplate)}"
            val manifestEntry = checkNotNull(manifestByKey[key]) {
                "manifest missing concrete path for $key"
            }
            assertEquals(
                normalizeTemplate(manifestEntry.getValue("path").jsonPrimitive.content),
                normalizeTemplate(endpoint.path)
            )
            assertTrue(manifestEntry.getValue("used_by").jsonArray.isNotEmpty())
        }
    }

    @Test
    fun `manifest DTO definitions match Kotlin serializers`() {
        val manifest = load("contracts/openapi-used.json").jsonObject
        val manifestDtos = manifest.getValue("dtos").jsonObject
        val serializers: Map<String, KSerializer<*>> = mapOf(
            "AuthResponse" to AuthResponse.serializer(),
            "ErrorBody" to ErrorBody.serializer(),
            "HomeLibraryRow" to HomeLibraryRow.serializer(),
            "HomeResponse" to HomeResponse.serializer(),
            "LibraryEntry" to LibraryEntry.serializer(),
            "LoginRequest" to LoginRequest.serializer(),
            "MediaItem" to MediaItem.serializer(),
            "MediaLibrary" to MediaLibrary.serializer(),
            "Show" to Show.serializer(),
            "User" to User.serializer(),
            "UserProfile" to UserProfile.serializer()
        )
        assertEquals(serializers.keys, manifestDtos.keys)

        serializers.forEach { (name, serializer) ->
            val entry = manifestDtos.getValue(name).jsonObject
            val fields = entry.getValue("fields").jsonArray
                .map { it.jsonPrimitive.content }
                .toSet()
            val optional = entry.getValue("optional_fields").jsonArray
                .map { it.jsonPrimitive.content }
                .toSet()
            val serverRequired = entry.getValue("server_required").jsonArray
                .map { it.jsonPrimitive.content }
                .toSet()
            val descriptor = serializer.descriptor
            val sourceIndices = (0 until descriptor.elementsCount).toList()
            val sourceFields = sourceIndices
                .map { index -> descriptor.getElementName(index) }
                .toSet()
            val sourceOptional = sourceIndices
                .filter { index ->
                    descriptor.isElementOptional(index) ||
                        descriptor.getElementDescriptor(index).isNullable
                }
                .map { index -> descriptor.getElementName(index) }
                .toSet()

            assertEquals("$name fields", sourceFields, fields)
            assertEquals("$name optional fields", sourceOptional, optional)
            assertFalse("$name has no fields", fields.isEmpty())
            assertTrue("$name optional fields outside fields", fields.containsAll(optional))
            assertTrue("$name required fields outside fields", fields.containsAll(serverRequired))
        }
    }

    @Test
    fun `DTO fixtures cover the manifest DTO set and fields`() {
        val manifest = load("contracts/openapi-used.json").jsonObject
        val fixtures = load("contracts/openapi-dto-fixtures.json").jsonObject
        val dtos = manifest.getValue("dtos").jsonObject
        assertEquals(dtos.keys, fixtures.keys)

        dtos.forEach { (name, dto) ->
            val fields = dto.jsonObject.getValue("fields").jsonArray
                .map { it.jsonPrimitive.content }
                .toSet()
            val fixtureFields = fixtures.getValue(name).jsonObject.keys
            assertTrue("$name fixture missing fields", fixtureFields.containsAll(fields))
        }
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
