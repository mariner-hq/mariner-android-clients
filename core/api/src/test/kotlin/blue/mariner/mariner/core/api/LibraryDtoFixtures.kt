package blue.mariner.mariner.core.api

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

internal val libraryDtoFixtures = listOf(
    DtoFixture("HomeLibraryRow", HomeLibraryRow.serializer()) { decoded ->
        assertEquals("library-1", decoded.library.id)
        assertEquals(1, decoded.recentlyAdded.size)
        assertEquals("movie", decoded.recentlyAdded.single().kind)
    },
    DtoFixture("HomeResponse", HomeResponse.serializer()) { decoded ->
        assertEquals(1, decoded.libraries.size)
        assertEquals(1, decoded.featured.size)
        assertEquals(1, decoded.continueWatching.size)
        assertEquals(1, decoded.upNext.size)
        assertEquals(1, decoded.favorites.size)
        assertEquals(1, decoded.recentlyAdded.size)
        assertEquals("Sample Show", decoded.upNext.single().showTitle)
    },
    DtoFixture("LibraryEntry", LibraryEntry.serializer()) { decoded ->
        assertEquals("movie", decoded.kind)
        assertNotNull(decoded.item)
        assertEquals("Sample Movie", decoded.item?.title)
    },
    DtoFixture("MediaItem", MediaItem.serializer()) { decoded ->
        assertEquals("item-1", decoded.id)
        assertEquals("Sample Movie", decoded.title)
        assertEquals(2024, decoded.year)
        assertEquals(120.5, decoded.positionSeconds ?: 0.0, 0.0)
        assertEquals(7200.0, decoded.durationSeconds ?: 0.0, 0.0)
        assertEquals(3, decoded.episodeNumber)
        assertEquals(1, decoded.seasonNumber)
        assertEquals("Sample Show", decoded.showTitle)
        assertEquals("album-1", decoded.albumId)
        assertEquals(1_704_067_500L, decoded.missingSince)
        assertTrue(decoded.favorited)
    },
    DtoFixture("MediaLibrary", MediaLibrary.serializer()) { decoded ->
        assertEquals("library-1", decoded.id)
        assertEquals("Movies", decoded.name)
        assertEquals("movie", decoded.type)
        assertEquals(12, decoded.itemCount)
    },
    DtoFixture("Show", Show.serializer()) { decoded ->
        assertEquals("show-1", decoded.id)
        assertEquals("Sample Show", decoded.title)
        assertEquals(2024, decoded.year)
    },
    DtoFixture("BrowseRequest", BrowseRequest.serializer()) { decoded ->
        assertEquals("library", decoded.scope.kind)
        assertEquals("library-1", decoded.scope.id)
        assertEquals(listOf("title_asc"), decoded.sorts)
        assertEquals("opaque-cursor", decoded.cursor)
        assertEquals(10L, decoded.offset)
        assertEquals(20L, decoded.limit)
        val filter = decoded.filter?.jsonObject
        assertEquals("group", filter?.getValue("kind")?.jsonPrimitive?.content)
        assertEquals("and", filter?.getValue("conjunction")?.jsonPrimitive?.content)
        assertEquals(2, filter?.getValue("children")?.jsonArray?.size)
    },
    DtoFixture("BrowseScope", BrowseScope.serializer()) { decoded ->
        assertEquals("library", decoded.kind)
        assertEquals("library-1", decoded.id)
    },
    DtoFixture("CastMember", CastMember.serializer()) { decoded ->
        assertEquals("cast-1", decoded.id)
        assertEquals("person-1", decoded.personId)
        assertEquals("Jordan Actor", decoded.name)
        assertEquals("Captain", decoded.characterName)
        assertEquals("/api/v1/people/person-1/images/headshot", decoded.headshotUrl)
        assertEquals(1L, decoded.billingOrder)
    },
    DtoFixture("Company", Company.serializer()) { decoded ->
        assertEquals("company-1", decoded.id)
        assertEquals("Mariner Pictures", decoded.name)
        assertEquals("mariner-pictures", decoded.slug)
    },
    DtoFixture("CrewMember", CrewMember.serializer()) { decoded ->
        assertEquals("crew-1", decoded.id)
        assertEquals("person-2", decoded.personId)
        assertEquals("Sam Director", decoded.name)
        assertEquals("Director", decoded.job)
        assertEquals("/api/v1/people/person-2/images/headshot", decoded.headshotUrl)
    },
    DtoFixture("Genre", Genre.serializer()) { decoded ->
        assertEquals("genre-1", decoded.id)
        assertEquals("science_fiction", decoded.key)
        assertEquals("Science Fiction", decoded.name)
    },
    DtoFixture("WatchedDetailResponse", WatchedDetailResponse.serializer()) { decoded ->
        assertTrue(decoded.eligible)
        assertEquals(4L, decoded.snapshot?.revision)
        assertNull(decoded.snapshot?.launchId)
    },
    DtoFixture("ItemDetail", ItemDetail.serializer()) { decoded ->
        assertEquals(WatchedDetailResponse(false, null), decoded.watched)
        assertEquals("item-1", decoded.id)
        assertEquals("library-1", decoded.libraryId)
        assertEquals("Sample Movie", decoded.title)
        assertEquals(2024L, decoded.year)
        assertEquals(120L, decoded.runtime)
        assertEquals(true, decoded.artChainResolved)
        assertEquals(false, decoded.needsReview)
        assertEquals(7.8, decoded.voteAverage ?: 0.0, 0.0)
        assertEquals(1234L, decoded.voteCount)
        assertEquals("PG-13", decoded.contentRating)
        assertEquals(50_000_000L, decoded.budget)
        assertEquals(120_000_000L, decoded.revenue)
        assertEquals("season-1", decoded.seasonId)
        assertEquals(3L, decoded.episodeNumber)
        assertEquals("album-1", decoded.albumId)
        assertEquals(2L, decoded.trackNumber)
        assertEquals(1_704_067_500L, decoded.missingSince)
        assertTrue(decoded.hasOverrides)
        assertTrue(decoded.favorited)
        assertEquals(1, decoded.trailers.size)
        assertTrue(decoded.trailers.single().isOfficial)
        assertEquals(1, decoded.companies.size)
        assertEquals(1, decoded.genres.size)
        assertEquals(1, decoded.cast.size)
        assertEquals(1, decoded.crew.size)
    },
    DtoFixture("PaginatedLibraryEntries", PaginatedLibraryEntries.serializer()) { decoded ->
        assertEquals(1, decoded.items.size)
        assertEquals("movie", decoded.items.single().kind)
        assertEquals("Sample Movie", decoded.items.single().item?.title)
        assertEquals(1L, decoded.total)
        assertEquals(0L, decoded.offset)
        assertEquals(20L, decoded.limit)
        assertEquals("next-cursor", decoded.nextCursor)
    },
    DtoFixture("PaginatedMediaItems", PaginatedMediaItems.serializer()) { decoded ->
        assertEquals(1, decoded.items.size)
        assertEquals("item-1", decoded.items.single().id)
        assertEquals(1L, decoded.total)
        assertEquals(0L, decoded.offset)
        assertEquals(20L, decoded.limit)
        assertEquals("next-cursor", decoded.nextCursor)
    },
    DtoFixture("PersonResponse", PersonResponse.serializer()) { decoded ->
        assertEquals("person-1", decoded.id)
        assertEquals("Jordan Actor", decoded.name)
        assertEquals("tmdb-1", decoded.providerId)
        assertEquals("/api/v1/people/person-1/images/headshot", decoded.headshotUrl)
        assertEquals(12L, decoded.creditCount)
        assertEquals(1_704_067_200L, decoded.createdAt)
        assertEquals(1_704_067_200L, decoded.updatedAt)
        val aliased: Person = decoded
        assertEquals("person-1", aliased.id)
    },
    DtoFixture("AddCollectionItemRequest", AddCollectionItemRequest.serializer()) { decoded ->
        assertEquals("item-1", decoded.mediaItemId)
        assertNull(decoded.showId)
    },
    DtoFixture("CollectionRequest", CollectionRequest.serializer()) { decoded ->
        assertEquals("Favorites 2026", decoded.name)
    },
    DtoFixture("CollectionResponse", CollectionResponse.serializer()) { decoded ->
        assertEquals("collection-1", decoded.id)
        assertEquals("Favorites 2026", decoded.name)
        assertEquals(2L, decoded.itemCount)
        assertTrue(decoded.containsTarget == true)
        assertEquals(1_704_067_200L, decoded.createdAt)
        assertEquals(1_704_067_300L, decoded.updatedAt)
    },
    DtoFixture("GenreResponse", GenreResponse.serializer()) { decoded ->
        assertEquals("genre-1", decoded.id)
        assertEquals("science_fiction", decoded.key)
        assertEquals("Science Fiction", decoded.name)
        assertEquals(12L, decoded.itemCount)
        assertEquals("/api/v1/items/item-1/images/poster", decoded.imageUrl)
        assertEquals(1_704_067_200L, decoded.createdAt)
        assertEquals(1_704_067_200L, decoded.updatedAt)
    },
    DtoFixture("PaginatedPeopleResponse", PaginatedPeopleResponse.serializer()) { decoded ->
        assertEquals(1, decoded.people.size)
        assertEquals("person-1", decoded.people.single().id)
        assertEquals(1L, decoded.total)
        assertEquals(0L, decoded.offset)
        assertEquals(20L, decoded.limit)
    },
    DtoFixture("SmartPlaylistRequest", SmartPlaylistRequest.serializer()) { decoded ->
        assertEquals("Recently Added", decoded.name)
        assertEquals(listOf("added_desc", "title_asc"), decoded.sorts)
        assertEquals(
            "group",
            decoded.rules?.jsonObject?.getValue("kind")?.jsonPrimitive?.content
        )
    },
    DtoFixture("SmartPlaylistResponse", SmartPlaylistResponse.serializer()) { decoded ->
        assertEquals("playlist-1", decoded.id)
        assertEquals("Recently Added", decoded.name)
        assertEquals("added_desc,title_asc", decoded.sorts)
        assertEquals(
            "group",
            decoded.rules?.jsonObject?.getValue("kind")?.jsonPrimitive?.content
        )
        assertEquals(1_704_067_200L, decoded.createdAt)
        assertEquals(1_704_067_300L, decoded.updatedAt)
    },
    DtoFixture("SearchResponse", SearchResponse.serializer()) { decoded ->
        assertEquals(1, decoded.items.size)
        assertEquals("Sample Movie", decoded.items.single().item?.title)
        assertEquals(1, decoded.people.size)
        assertEquals("Jordan Actor", decoded.people.single().name)
        assertEquals("Sample Movie", decoded.suggestion)
        assertEquals(1L, decoded.total)
        assertEquals(0L, decoded.offset)
        assertEquals(20L, decoded.limit)
    },
    DtoFixture("Season", Season.serializer()) { decoded ->
        assertEquals("season-1", decoded.id)
        assertEquals("show-1", decoded.showId)
        assertEquals(1L, decoded.seasonNumber)
        assertEquals("Season 1", decoded.name)
        assertEquals(2024L, decoded.year)
        assertEquals(1_704_067_200L, decoded.airDate)
        assertEquals(false, decoded.needsReview)
    },
    DtoFixture("SeasonDetail", SeasonDetail.serializer()) { decoded ->
        assertEquals("season-1", decoded.season.id)
        assertEquals("show-1", decoded.show.id)
        assertEquals("Sample Show", decoded.show.title)
        assertEquals(1, decoded.cast.size)
        assertEquals(1, decoded.crew.size)
        assertEquals(1, decoded.trailers.size)
        assertEquals(1, decoded.genres.size)
    },
    DtoFixture("ShowDetail", ShowDetail.serializer()) { decoded ->
        assertEquals("show-1", decoded.show.id)
        assertEquals("Sample Show", decoded.show.title)
        assertEquals(1, decoded.seasons.size)
        assertEquals(1L, decoded.seasons.single().seasonNumber)
        assertEquals(1, decoded.cast.size)
        assertEquals(1, decoded.crew.size)
        assertEquals(1, decoded.trailers.size)
        assertEquals(1, decoded.companies.size)
        assertEquals(1, decoded.genres.size)
    },
    DtoFixture("ShowMetadata", ShowMetadata.serializer()) { decoded ->
        assertEquals("show-1", decoded.id)
        assertEquals("library-1", decoded.libraryId)
        assertEquals("Sample Show", decoded.title)
        assertEquals("Mariner Network", decoded.originalNetwork)
        assertEquals(8.4, decoded.score ?: 0.0, 0.0)
        assertEquals(45L, decoded.averageRuntime)
        assertEquals(1_704_067_200L, decoded.firstAired)
        assertEquals(false, decoded.needsReview)
    },
    DtoFixture("ShowReference", ShowReference.serializer()) { decoded ->
        assertEquals("show-1", decoded.id)
        assertEquals("Sample Show", decoded.title)
    },
    DtoFixture("Trailer", Trailer.serializer()) { decoded ->
        assertEquals("Official Trailer", decoded.name)
        assertEquals("https://www.youtube.com/watch?v=abc123", decoded.url)
        assertEquals("YouTube", decoded.site)
        assertEquals("Trailer", decoded.kind)
        assertTrue(decoded.isOfficial)
    }
)
