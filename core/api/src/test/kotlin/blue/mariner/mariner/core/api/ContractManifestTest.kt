package blue.mariner.mariner.core.api

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContractManifestTest {
    @Test
    fun `manifest fixture documents the pinned server contract`() {
        val manifest = ContractFixtures.manifest
        assertEquals(1, manifest.getValue("manifest_version").jsonPrimitive.content.toInt())
        assertEquals("mariner/openapi/spec.json", manifest.getValue("source").jsonPrimitive.content)
        assertTrue(manifest.getValue("spec_version").jsonPrimitive.content.isNotBlank())
        assertTrue(manifest.getValue("openapi").jsonPrimitive.content.isNotBlank())
    }

    @Test
    fun `endpoint catalog and manifest stay aligned`() {
        val manifest = ContractFixtures.manifest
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
                "POST api/v1/auth/device/start",
                "POST api/v1/auth/device/poll",
                "POST api/v1/auth/device/approve",
                "DELETE api/v1/me/sessions",
                "GET api/v1/items/{}/previous-episode",
                "GET api/v1/auth/me",
                "GET api/v1/activity-feed",
                "POST api/v1/auth/logout",
                "GET api/v1/home",
                "POST api/v1/browse",
                "GET api/v1/items/{}",
                "GET api/v1/shows/{}",
                "GET api/v1/seasons/{}",
                "GET api/v1/seasons/{}/items",
                "GET api/v1/search",
                "GET api/v1/items/{}/technical-info",
                "GET api/v1/items/{}/playback-state",
                "PUT api/v1/items/{}/playback-state",
                "GET api/v1/items/{}/playback-sync",
                "POST api/v1/playback-sync/snapshots",
                "POST api/v1/items/{}/playback-sync",
                "PUT api/v1/items/{}/playback-sync",
                "GET api/v1/items/{}/stream",
                "GET api/v1/items/{}/hls",
                "DELETE api/v1/hls/{}",
                "GET api/v1/hls/{}/{}",
                "GET api/v1/downloads",
                "GET api/v1/items/{}/download/options",
                "GET api/v1/items/{}/download/original",
                "POST api/v1/items/{}/download",
                "POST api/v1/downloads/{}/cancel",
                "POST api/v1/downloads/{}/retry",
                "DELETE api/v1/downloads/{}",
                "GET api/v1/downloads/{}/file",
                "GET api/v1/items/{}/subtitles",
                "GET api/v1/items/{}/subtitles/search",
                "POST api/v1/items/{}/subtitles/preview",
                "POST api/v1/items/{}/subtitles/download",
                "GET api/v1/items/{}/subtitles/{}",
                "DELETE api/v1/items/{}/subtitles/{}",
                "GET api/v1/items/{}/markers",
                "GET api/v1/items/{}/trickplay",
                "GET api/v1/items/{}/trickplay/sprite.jpg",
                "GET api/v1/items/{}/next-up",
                "GET api/v1/parties",
                "POST api/v1/parties",
                "GET api/v1/parties/{}",
                "POST api/v1/parties/{}/join",
                "POST api/v1/parties/{}/leave",
                "POST api/v1/parties/{}/ready",
                "POST api/v1/parties/{}/start",
                "POST api/v1/parties/{}/chat",
                "POST api/v1/parties/{}/control",
                "GET api/v1/parties/{}/events",
                "GET api/v1/events",
                "GET api/v1/favorites",
                "PUT api/v1/favorites/{}",
                "DELETE api/v1/favorites/{}",
                "POST api/v1/browse/favorites",
                "GET api/v1/collections",
                "POST api/v1/collections",
                "GET api/v1/collections/{}",
                "PUT api/v1/collections/{}",
                "DELETE api/v1/collections/{}",
                "GET api/v1/collections/{}/items",
                "POST api/v1/collections/{}/items",
                "DELETE api/v1/collections/{}/items/{}",
                "GET api/v1/smart-playlists",
                "POST api/v1/smart-playlists",
                "GET api/v1/smart-playlists/{}",
                "PUT api/v1/smart-playlists/{}",
                "DELETE api/v1/smart-playlists/{}",
                "GET api/v1/smart-playlists/{}/items",
                "GET api/v1/genres",
                "GET api/v1/genres/{}",
                "GET api/v1/genres/{}/items",
                "GET api/v1/people",
                "GET api/v1/people/{}",
                "GET api/v1/people/{}/credits",
                "PUT api/v1/me/profile",
                "PUT api/v1/me/password",
                "GET api/v1/me/preferences",
                "PUT api/v1/me/preferences/{}",
                "DELETE api/v1/me/preferences/{}",
                "GET api/v1/me/devices",
                "PATCH api/v1/me/devices/{}",
                "POST api/v1/me/devices/{}/merge",
                "POST api/v1/me/devices/{}/revoke",
                "GET api/v1/me/sessions",
                "DELETE api/v1/me/sessions/{}",
                "GET api/v1/me/stats",
                "GET api/v1/locale/boot.js",
                "GET api/v1/themes",
                "PUT api/v1/me/theme",
                "GET api/v1/theme/boot.js",
                "GET api/v1/items/{}/images/{}",
                "GET api/v1/shows/{}/images/{}",
                "GET api/v1/seasons/{}/images/{}",
                "GET api/v1/people/{}/images/{}"
            ),
            clientEndpoints
        )
    }

    @Test
    fun `endpoint catalog concrete paths match their templates`() {
        val manifest = ContractFixtures.manifest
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
        val manifest = ContractFixtures.manifest
        val manifestDtos = manifest.getValue("dtos").jsonObject
        assertEquals(dtoFixtures.keys, manifestDtos.keys)

        dtoFixtures.forEach { (name, fixture) ->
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
            val descriptor = fixture.serializer.descriptor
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
        val manifest = ContractFixtures.manifest
        val fixtures = ContractFixtures.payloads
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

    private fun normalizeTemplate(path: String): String =
        path.split('/').filter(String::isNotEmpty).joinToString("/") { segment ->
            if (segment.startsWith("{") && segment.endsWith("}")) "{}" else segment
        }

    @Test
    fun `image serving endpoints pin binary success redirect auth and missing statuses`() {
        val manifest = ContractFixtures.manifest
        val endpoints = manifest.getValue("endpoints").jsonArray
            .map { it.jsonObject }
            .filter { it.getValue("path").jsonPrimitive.content.contains("/images/{kind}") }
        assertEquals(
            setOf(
                "/api/v1/items/{id}/images/{kind}",
                "/api/v1/shows/{id}/images/{kind}",
                "/api/v1/seasons/{id}/images/{kind}",
                "/api/v1/people/{id}/images/{kind}"
            ),
            endpoints.map { it.getValue("path").jsonPrimitive.content }.toSet()
        )
        endpoints.forEach { entry ->
            val method = entry.getValue("method").jsonPrimitive.content
            assertEquals("GET", method)
            val responses = entry.getValue("responses").jsonObject.keys
            assertTrue("$entry missing 200", responses.contains("200"))
            assertTrue("$entry missing 302", responses.contains("302"))
            assertTrue("$entry missing 401", responses.contains("401"))
            assertTrue("$entry missing 404", responses.contains("404"))
        }
    }
}
