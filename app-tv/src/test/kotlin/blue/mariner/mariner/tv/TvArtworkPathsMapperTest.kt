package blue.mariner.mariner.tv

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.CastMember
import blue.mariner.mariner.core.api.CrewMember
import blue.mariner.mariner.core.api.HomeLibraryRow
import blue.mariner.mariner.core.api.HomeResponse
import blue.mariner.mariner.core.api.ItemDetail
import blue.mariner.mariner.core.api.LibraryEntry
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.MediaLibrary
import blue.mariner.mariner.core.api.Person
import blue.mariner.mariner.core.api.Season
import blue.mariner.mariner.core.api.SeasonDetail
import blue.mariner.mariner.core.api.Show
import blue.mariner.mariner.core.api.ShowDetail
import blue.mariner.mariner.core.api.ShowMetadata
import blue.mariner.mariner.core.api.ShowReference
import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.tv.account.TvAvatarCatalog
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.home.TvHomeMapper
import blue.mariner.mariner.tv.theme.shouldShowTvRatingText
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TvArtworkPathsMapperTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val mapper = TvDiscoveryMapper(context)

    @After
    fun tearDown() {
        MarinerThemeRuntime.reset()
    }

    @Test
    fun `home cards carry trimmed verified poster and backdrop paths`() {
        val content = TvHomeMapper(context, mapper).map(
            HomeResponse(
                continueWatching = listOf(
                    MediaItem(
                        id = "m1",
                        title = "Movie",
                        posterUrl = "  /api/v1/items/m1/images/poster  ",
                        backdropUrl = "/api/v1/items/m1/images/backdrop"
                    ),
                    MediaItem(
                        id = "m2",
                        title = "Backdrop Only",
                        posterUrl = "   ",
                        backdropUrl = "/backdrop-only.webp"
                    )
                ),
                recentlyAdded = listOf(
                    HomeLibraryRow(
                        library = MediaLibrary(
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
        val continueRow = content.rows.first { it.key == "continue" }
        val movie = continueRow.cards.first { it.id == "m1" }
        assertEquals("/api/v1/items/m1/images/poster", movie.posterPath)
        assertEquals("/api/v1/items/m1/images/backdrop", movie.backdropPath)
        assertEquals("/api/v1/items/m1/images/poster", movie.artworkPath)
        assertTrue(movie.hasArtwork)
        val backdropOnly = continueRow.cards.first { it.id == "m2" }
        assertNull(backdropOnly.posterPath)
        assertEquals("/backdrop-only.webp", backdropOnly.backdropPath)
        assertEquals("/backdrop-only.webp", backdropOnly.artworkPath)
        val showCard = content.rows.first { it.key.startsWith("recent-") }
            .cards.single()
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
                contentRating = "PG-13",
                cast = listOf(
                    CastMember(
                        id = "c1",
                        personId = "p1",
                        name = "Amy Adams",
                        characterName = "Louise",
                        headshotUrl = " /people/p1/headshot.webp "
                    )
                ),
                crew = listOf(
                    CrewMember(
                        id = "cr1",
                        personId = "p2",
                        name = "Denis Villeneuve",
                        job = "Director",
                        headshotUrl = "/people/p2/headshot.webp"
                    )
                )
            )
        )
        assertEquals("/poster.webp", detail.posterPath)
        assertEquals("/backdrop.webp", detail.backdropPath)
        assertTrue(detail.hasArtwork)
        assertEquals("/people/p1/headshot.webp", detail.cast.single().headshotPath)
        assertEquals("/people/p2/headshot.webp", detail.crew.single().headshotPath)
        assertTrue(
            detail.metadata.any {
                it.label == context.getString(R.string.tvDetail_contentRating)
            }
        )
        val hiddenRating = mapper.itemDetail(
            ItemDetail(
                id = "m1",
                libraryId = "lib-1",
                title = "Movie",
                contentRating = "R"
            ),
            showRatingText = false
        )
        assertFalse(
            hiddenRating.metadata.any {
                it.label == context.getString(R.string.tvDetail_contentRating)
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
            showDetail.metadata.any {
                it.label == context.getString(R.string.tvDetail_contentRating)
            }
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
        val hiddenShowRating = mapper.showDetail(
            ShowDetail(
                show = ShowMetadata(
                    id = "s1",
                    libraryId = "lib-1",
                    title = "Show",
                    contentRating = "TV-MA"
                )
            ),
            showRatingText = false
        )
        assertFalse(
            hiddenShowRating.metadata.any {
                it.label == context.getString(R.string.tvDetail_contentRating)
            }
        )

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

        val person = mapper.person(
            Person(
                id = "p1",
                name = "Jane Doe",
                headshotUrl = " /people/p1/images/headshot "
            )
        )
        assertEquals("/people/p1/images/headshot", person?.headshotPath)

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
        assertEquals("/show-entry.webp", showEntry?.artworkPath)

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
        assertNull(itemEntry?.posterPath)
        assertEquals("/item-entry-backdrop.webp", itemEntry?.backdropPath)
        assertEquals("/item-entry-backdrop.webp", itemEntry?.artworkPath)
    }

    @Test
    fun `rating capability and kid profile hide rating metadata`() {
        assertTrue(shouldShowTvRatingText("standard"))
        assertFalse(shouldShowTvRatingText("kid"))
        MarinerThemeRuntime.apply(
            sampleTvThemePayload(sampleTvTheme(showRatingText = false)).theme
        )
        assertFalse(shouldShowTvRatingText("standard"))
        MarinerThemeRuntime.reset()
        assertTrue(shouldShowTvRatingText("standard"))
    }

    @Test
    fun `avatar catalog paths match server keys and unknown keys fall back`() {
        assertEquals("/avatars/38.webp", TvAvatarCatalog.pathFor("38"))
        assertEquals("/avatars/39.webp", TvAvatarCatalog.pathFor("39"))
        assertEquals("/avatars/1-1.webp", TvAvatarCatalog.pathFor("1-1"))
        assertNull(TvAvatarCatalog.pathFor("unknown"))
        assertNull(TvAvatarCatalog.pathFor(" "))
        assertEquals("AR", TvAvatarCatalog.initialsFor("Alex Rivera"))
        assertEquals("A", TvAvatarCatalog.initialsFor("Alex"))
    }
}
