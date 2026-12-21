package blue.mariner.mariner.core.api

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ContractDtoDecodingTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `every DTO fixture decodes into its Kotlin model`() {
        val manifest = load("contracts/openapi-used.json").jsonObject
        val fixtures = load("contracts/openapi-dto-fixtures.json").jsonObject
        val dtos = manifest.getValue("dtos").jsonObject
        assertEquals(dtos.keys, fixtures.keys)

        dtos.keys.forEach { name ->
            val fixtureObject = fixtures.getValue(name).jsonObject
            val fields = dtos.getValue(name).jsonObject.getValue("fields")
                .jsonArray
                .map { it.jsonPrimitive.content }
                .toSet()
            assertEquals(fields, fixtureObject.keys)
            decodeFixture(name, fixtureObject)
        }
    }

    @Test
    fun `LibraryEntry decodes movie music and tv variants`() {
        val fixtures = load("contracts/openapi-dto-fixtures.json").jsonObject
        val mediaItem = fixtures.getValue("MediaItem").toString()
        val show = fixtures.getValue("Show").toString()

        val movie = MarinerJson.decodeFromString<LibraryEntry>(
            """{"kind":"movie","item":$mediaItem}"""
        )
        assertEquals("movie", movie.kind)
        assertNotNull(movie.item)
        assertNull(movie.show)
        assertNull(movie.episodeCount)

        val music = MarinerJson.decodeFromString<LibraryEntry>(
            """{"kind":"music","item":$mediaItem}"""
        )
        assertEquals("music", music.kind)
        assertNotNull(music.item)
        assertNull(music.episodeCount)

        val tv = MarinerJson.decodeFromString<LibraryEntry>(
            """{"kind":"tv","show":$show,"episode_count":12}"""
        )
        assertEquals("tv", tv.kind)
        assertNotNull(tv.show)
        assertNull(tv.item)
        assertEquals(12, tv.episodeCount)
    }

    @Test
    fun `credential-bearing DTOs redact secrets from toString`() {
        val profile = UserProfile(id = "profile-1", displayName = "Alex", kind = "standard")
        val user = User(id = "user-1", username = "alex", isAdmin = false, profile = profile)
        val auth = AuthResponse(token = "session-token", user = user)
        val loginRequest = LoginRequest(username = "alex", password = "super-secret")
        val loginResult = LoginResult(auth = auth, deviceToken = "device-token")

        assertFalse(loginRequest.toString().contains("super-secret"))
        assertFalse(auth.toString().contains("session-token"))
        assertFalse(loginResult.toString().contains("session-token"))
        assertFalse(loginResult.toString().contains("device-token"))
        assertTrue(loginRequest.toString().contains("alex"))
    }

    private fun decodeFixture(name: String, fixture: JsonObject) {
        val payload = fixture.toString()
        when (name) {
            "AuthResponse" -> {
                val decoded = MarinerJson.decodeFromString<AuthResponse>(payload)
                assertEquals("session-token", decoded.token)
                assertEquals("alex", decoded.user.username)
                assertEquals("Alex", decoded.user.profile.displayName)
            }
            "ErrorBody" -> {
                val decoded = MarinerJson.decodeFromString<ErrorBody>(payload)
                assertEquals("internal_error", decoded.code)
                assertEquals("The request could not be completed.", decoded.message)
            }
            "HomeLibraryRow" -> {
                val decoded = MarinerJson.decodeFromString<HomeLibraryRow>(payload)
                assertEquals("library-1", decoded.library.id)
                assertEquals(1, decoded.recentlyAdded.size)
                assertEquals("movie", decoded.recentlyAdded.single().kind)
            }
            "HomeResponse" -> {
                val decoded = MarinerJson.decodeFromString<HomeResponse>(payload)
                assertEquals(1, decoded.libraries.size)
                assertEquals(1, decoded.featured.size)
                assertEquals(1, decoded.continueWatching.size)
                assertEquals(1, decoded.upNext.size)
                assertEquals(1, decoded.favorites.size)
                assertEquals(1, decoded.recentlyAdded.size)
                assertEquals("Sample Show", decoded.upNext.single().showTitle)
            }
            "LibraryEntry" -> {
                val decoded = MarinerJson.decodeFromString<LibraryEntry>(payload)
                assertEquals("movie", decoded.kind)
                assertNotNull(decoded.item)
                assertEquals("Sample Movie", decoded.item?.title)
            }
            "LoginRequest" -> {
                val decoded = MarinerJson.decodeFromString<LoginRequest>(payload)
                assertEquals("alex", decoded.username)
                assertEquals("correct horse battery staple", decoded.password)
            }
            "MediaItem" -> {
                val decoded = MarinerJson.decodeFromString<MediaItem>(payload)
                assertEquals("item-1", decoded.id)
                assertEquals("Sample Movie", decoded.title)
                assertEquals(2024, decoded.year)
                assertEquals(120.5, decoded.positionSeconds ?: 0.0, 0.0)
                assertEquals(7200.0, decoded.durationSeconds ?: 0.0, 0.0)
                assertEquals(3, decoded.episodeNumber)
                assertEquals(1, decoded.seasonNumber)
                assertEquals("Sample Show", decoded.showTitle)
                assertTrue(decoded.favorited)
            }
            "MediaLibrary" -> {
                val decoded = MarinerJson.decodeFromString<MediaLibrary>(payload)
                assertEquals("library-1", decoded.id)
                assertEquals("Movies", decoded.name)
                assertEquals("movie", decoded.type)
                assertEquals(12, decoded.itemCount)
            }
            "Show" -> {
                val decoded = MarinerJson.decodeFromString<Show>(payload)
                assertEquals("show-1", decoded.id)
                assertEquals("Sample Show", decoded.title)
                assertEquals(2024, decoded.year)
            }
            "User" -> {
                val decoded = MarinerJson.decodeFromString<User>(payload)
                assertEquals("user-1", decoded.id)
                assertEquals("alex", decoded.username)
                assertEquals("Alex", decoded.displayName)
                assertTrue(decoded.isAdmin)
                assertEquals("standard", decoded.profile.kind)
            }
            "UserProfile" -> {
                val decoded = MarinerJson.decodeFromString<UserProfile>(payload)
                assertEquals("profile-1", decoded.id)
                assertEquals("Alex", decoded.displayName)
                assertEquals("standard", decoded.kind)
                assertEquals("1", decoded.avatarKey)
                assertEquals("PG-13", decoded.maxContentRating)
                assertEquals("mariner-dark", decoded.themeId)
            }
            else -> fail("missing decoder for manifest DTO $name")
        }
    }

    private fun load(name: String) = json.parseToJsonElement(
        checkNotNull(javaClass.classLoader?.getResourceAsStream(name)) {
            "missing contract resource $name"
        }.bufferedReader().use { it.readText() }
    )
}
