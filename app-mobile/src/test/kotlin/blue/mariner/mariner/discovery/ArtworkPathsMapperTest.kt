package blue.mariner.mariner.discovery

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.GenreResponse
import blue.mariner.mariner.core.api.HomeResponse
import blue.mariner.mariner.core.api.ItemDetail
import blue.mariner.mariner.core.api.LibraryEntry
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.PartyDetailResponse
import blue.mariner.mariner.core.api.PartyMemberDto
import blue.mariner.mariner.core.api.PartySeatDto
import blue.mariner.mariner.core.api.PartySummaryResponse
import blue.mariner.mariner.core.api.PersonResponse
import blue.mariner.mariner.core.api.Season
import blue.mariner.mariner.core.api.SeasonDetail
import blue.mariner.mariner.core.api.Show
import blue.mariner.mariner.core.api.ShowDetail
import blue.mariner.mariner.core.api.ShowMetadata
import blue.mariner.mariner.core.api.ShowReference
import blue.mariner.mariner.home.HomeContentMapper
import blue.mariner.mariner.party.PartyMappers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ArtworkPathsMapperTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val mapper = DiscoveryContentMapper(context)
    private val breadthMapper = DiscoveryBreadthMapper(context, mapper, GenreLabels(context))

    @Test
    fun `home cards carry trimmed verified poster and backdrop paths`() {
        val content = HomeContentMapper(context).map(
            HomeResponse(
                continueWatching = listOf(
                    MediaItem(
                        id = "m1",
                        title = "Movie",
                        posterUrl = "  /api/v1/items/m1/images/poster  ",
                        backdropUrl = "/api/v1/items/m1/images/backdrop"
                    )
                ),
                recentlyAdded = listOf(
                    blue.mariner.mariner.core.api.HomeLibraryRow(
                        library = blue.mariner.mariner.core.api.MediaLibrary(
                            id = "lib-1",
                            name = "Shows",
                            type = "tv",
                            itemCount = 1
                        ),
                        recentlyAdded = listOf(
                            LibraryEntry(
                                kind = "tv",
                                show = Show(
                                    id = "s1",
                                    title = "Show",
                                    posterUrl = "/show-poster.webp",
                                    backdropUrl = "   "
                                )
                            )
                        )
                    )
                )
            )
        )
        val card = content.continueWatching.single()
        assertEquals("/api/v1/items/m1/images/poster", card.posterPath)
        assertEquals("/api/v1/items/m1/images/backdrop", card.backdropPath)
        assertEquals("/api/v1/items/m1/images/poster", card.posterPath)
        val showCard = content.recentlyAdded.single().entries.single()
        assertEquals("/show-poster.webp", showCard.posterPath)
        assertNull(showCard.backdropPath)
        assertTrue(showCard.hasArtwork)
    }

    @Test
    fun `item show season detail person and entries expose verified artwork paths`() {
        val detail = mapper.itemDetail(
            ItemDetail(
                id = "m1",
                libraryId = "lib-1",
                title = "Movie",
                posterUrl = " /poster.webp ",
                backdropUrl = "/backdrop.webp",
                contentRating = "PG-13"
            )
        )
        assertEquals("/poster.webp", detail.posterPath)
        assertEquals("/backdrop.webp", detail.backdropPath)
        assertTrue(detail.hasArtwork)
        val rating = detail.metadata.first {
            it.label ==
                context.getString(R.string.detail_contentRating)
        }
        assertTrue(rating.isRating)
        val hiddenRating = mapper.itemDetail(
            ItemDetail(
                id = "m1",
                libraryId = "lib-1",
                title = "Movie",
                contentRating = "R"
            ),
            showRatingText = false
        )
        assertTrue(
            hiddenRating.metadata.none {
                it.label == context.getString(R.string.detail_contentRating)
            }
        )

        val showDetail = mapper.showDetail(
            ShowDetail(
                show = ShowMetadata(
                    id = "s1",
                    libraryId = "lib-1",
                    title = "Show",
                    posterUrl = "/show-poster.webp",
                    backdropUrl = "/show-backdrop.webp",
                    contentRating = "TV-14"
                )
            )
        )
        assertEquals("/show-poster.webp", showDetail.posterPath)
        assertEquals("/show-backdrop.webp", showDetail.backdropPath)
        assertTrue(
            showDetail.metadata.first {
                it.label == context.getString(R.string.detail_contentRating)
            }.isRating
        )
        val showWithSeasons = mapper.showDetail(
            ShowDetail(
                show = ShowMetadata(id = "s1", libraryId = "lib-1", title = "Show"),
                seasons = listOf(
                    Season(
                        id = "season-1",
                        showId = "s1",
                        seasonNumber = 1,
                        name = "Season One",
                        posterUrl = " /season-row-poster.webp ",
                        backdropUrl = "/season-row-backdrop.webp"
                    )
                )
            )
        )
        val seasonRow = showWithSeasons.seasons.single()
        assertEquals("/season-row-poster.webp", seasonRow.posterPath)
        assertEquals("/season-row-backdrop.webp", seasonRow.backdropPath)
        assertEquals("/season-row-poster.webp", seasonRow.artworkPath)

        val seasonDetail = mapper.seasonDetail(
            SeasonDetail(
                season = Season(
                    id = "season-1",
                    showId = "s1",
                    seasonNumber = 1,
                    posterUrl = "/season-poster.webp",
                    backdropUrl = "/season-backdrop.webp"
                ),
                show = ShowReference(id = "s1", title = "Show")
            )
        )
        assertEquals("/season-poster.webp", seasonDetail.posterPath)
        assertEquals("/season-backdrop.webp", seasonDetail.backdropPath)

        val personSearch = mapper.person(
            PersonResponse(
                id = "p1",
                name = "Jane Doe",
                headshotUrl = " /people/p1/images/headshot "
            )
        )
        assertEquals("/people/p1/images/headshot", personSearch.headshotPath)

        val showEntry = mapper.libraryEntry(
            LibraryEntry(
                kind = "tv",
                show = Show(
                    id = "s1",
                    title = "Show",
                    posterUrl = "/show-entry.webp",
                    backdropUrl = "/show-entry-backdrop.webp"
                )
            )
        )
        assertEquals("/show-entry.webp", showEntry?.posterPath)
        assertEquals("/show-entry-backdrop.webp", showEntry?.backdropPath)

        val itemEntry = mapper.libraryEntry(
            LibraryEntry(
                kind = "movie",
                item = MediaItem(
                    id = "m1",
                    title = "Movie",
                    backdropUrl = "/item-entry-backdrop.webp"
                )
            )
        )
        assertEquals("/item-entry-backdrop.webp", itemEntry?.backdropPath)
        assertEquals("null", itemEntry?.posterPath ?: "null")
        assertNull(itemEntry?.posterPath)
        assertTrue(itemEntry?.artworkPath == "/item-entry-backdrop.webp")
    }

    @Test
    fun `breadth mapper carries genre image and person headshot paths`() {
        val genre = breadthMapper.genre(
            GenreResponse(
                id = "g1",
                key = "drama",
                name = "Drama",
                itemCount = 3,
                imageUrl = " /genre.webp ",
                createdAt = 0,
                updatedAt = 0
            )
        )
        assertEquals("/genre.webp", genre.imagePath)
        assertTrue(genre.hasArtwork)

        val person = breadthMapper.person(
            PersonResponse(
                id = "p1",
                name = "Jane Doe",
                headshotUrl = "/headshot.webp",
                creditCount = 2
            )
        )
        assertEquals("/headshot.webp", person.headshotPath)
        assertEquals("JD", person.initials)
    }

    @Test
    fun `party mappers preserve poster url and avatar keys`() {
        val summary = PartyMappers.summary(
            PartySummaryResponse(
                id = "party-1",
                itemId = "m1",
                itemTitle = "Movie",
                posterUrl = "/party-poster.webp",
                state = "lobby",
                seatCount = 1,
                createdByName = "Alex",
                createdByAvatarKey = "38"
            )
        )
        assertEquals("/party-poster.webp", summary?.posterUrl)
        assertEquals("38", summary?.createdByAvatarKey)

        val detail = PartyMappers.detail(
            PartyDetailResponse(
                id = "party-1",
                itemId = "m1",
                itemTitle = "Movie",
                posterUrl = "/lobby-poster.webp",
                state = "live",
                createdBy = PartyMemberDto(
                    userId = "u1",
                    displayName = "Alex",
                    avatarKey = "39"
                ),
                seats = listOf(
                    PartySeatDto(
                        userId = "u1",
                        displayName = "Alex",
                        ready = true,
                        connected = true,
                        avatarKey = "1-1"
                    )
                ),
                durationSeconds = 100.0,
                recentChat = emptyList()
            )
        )
        assertEquals("/lobby-poster.webp", detail.posterUrl)
        assertEquals("39", detail.createdBy.avatarKey)
        assertEquals("1-1", detail.seats.single().avatarKey)
        assertFalse(
            PartyMappers.summary(
                PartySummaryResponse(
                    id = "",
                    itemId = "m1",
                    itemTitle = "Movie",
                    posterUrl = "/x",
                    state = "lobby",
                    seatCount = 0,
                    createdByName = "A"
                )
            ) != null
        )
    }
}
