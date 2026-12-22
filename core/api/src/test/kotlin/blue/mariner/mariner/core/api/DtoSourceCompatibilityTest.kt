package blue.mariner.mariner.core.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DtoSourceCompatibilityTest {
    @Test
    fun `Person keeps the original positional order and destructuring`() {
        val person = Person("person-1", "Jane Doe", "https://example.com/jane.jpg", 7L)

        assertEquals("person-1", person.id)
        assertEquals("Jane Doe", person.name)
        assertEquals("https://example.com/jane.jpg", person.headshotUrl)
        assertEquals(7L, person.creditCount)
        assertNull(person.providerId)

        val (id, name, headshotUrl, creditCount) = person
        assertEquals("person-1", id)
        assertEquals("Jane Doe", name)
        assertEquals("https://example.com/jane.jpg", headshotUrl)
        assertEquals(7L, creditCount)

        val minimal = Person("person-2", "Cher")
        assertEquals("person-2", minimal.id)
        assertEquals("Cher", minimal.name)
        assertNull(minimal.headshotUrl)
        assertEquals(0L, minimal.creditCount)
    }

    @Test
    fun `BrowseRequest keeps the original positional order and appends filter last`() {
        val scope = BrowseScope(kind = "library", id = "lib-1")
        val request = BrowseRequest(
            scope,
            listOf("added_desc"),
            "cursor-1",
            20L,
            10L
        )

        assertEquals(scope, request.scope)
        assertEquals(listOf("added_desc"), request.sorts)
        assertEquals("cursor-1", request.cursor)
        assertEquals(20L, request.offset)
        assertEquals(10L, request.limit)
        assertNull(request.filter)

        val (requestScope, sorts, cursor, offset, limit) = request
        assertEquals(scope, requestScope)
        assertEquals(listOf("added_desc"), sorts)
        assertEquals("cursor-1", cursor)
        assertEquals(20L, offset)
        assertEquals(10L, limit)
    }

    @Test
    fun `MediaItem keeps the original positional order and appends new fields last`() {
        val item = MediaItem(
            "item-1",
            "Arrival",
            2016,
            "A linguist meets visitors.",
            "https://example.com/poster.jpg",
            "https://example.com/backdrop.jpg",
            42.5,
            6960.0,
            1,
            2,
            "Show",
            true
        )

        assertEquals("item-1", item.id)
        assertEquals("Arrival", item.title)
        assertEquals(2016, item.year)
        assertEquals("A linguist meets visitors.", item.overview)
        assertEquals("https://example.com/poster.jpg", item.posterUrl)
        assertEquals("https://example.com/backdrop.jpg", item.backdropUrl)
        assertEquals(42.5, item.positionSeconds)
        assertEquals(6960.0, item.durationSeconds)
        assertEquals(1, item.episodeNumber)
        assertEquals(2, item.seasonNumber)
        assertEquals("Show", item.showTitle)
        assertEquals(true, item.favorited)
        assertNull(item.albumId)
        assertNull(item.missingSince)

        val (
            id,
            title,
            year,
            overview,
            posterUrl,
            backdropUrl,
            positionSeconds,
            durationSeconds,
            episodeNumber,
            seasonNumber,
            showTitle,
            favorited
        ) = item
        assertEquals("item-1", id)
        assertEquals("Arrival", title)
        assertEquals(2016, year)
        assertEquals("A linguist meets visitors.", overview)
        assertEquals("https://example.com/poster.jpg", posterUrl)
        assertEquals("https://example.com/backdrop.jpg", backdropUrl)
        assertEquals(42.5, positionSeconds)
        assertEquals(6960.0, durationSeconds)
        assertEquals(1, episodeNumber)
        assertEquals(2, seasonNumber)
        assertEquals("Show", showTitle)
        assertEquals(true, favorited)
    }

    @Test
    fun `User and UserProfile keep the original positional order with appended timestamps`() {
        val profile = UserProfile(
            "profile-1",
            "Alex",
            "standard",
            "1",
            "PG-13",
            "mariner-dark"
        )
        val user = User(
            "user-1",
            "alex",
            "Alex",
            true,
            profile
        )

        assertEquals("profile-1", profile.id)
        assertEquals("Alex", profile.displayName)
        assertEquals("standard", profile.kind)
        assertEquals("1", profile.avatarKey)
        assertEquals("PG-13", profile.maxContentRating)
        assertEquals("mariner-dark", profile.themeId)
        assertEquals(0L, profile.createdAt)
        assertEquals(0L, profile.updatedAt)

        val (id, username, displayName, isAdmin, userProfile) = user
        assertEquals("user-1", id)
        assertEquals("alex", username)
        assertEquals("Alex", displayName)
        assertEquals(true, isAdmin)
        assertEquals(profile, userProfile)
        assertEquals(0L, user.createdAt)
        assertEquals(0L, user.updatedAt)
    }
}
