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
import blue.mariner.mariner.core.testing.sampleTheme
import blue.mariner.mariner.core.testing.sampleThemePayload
import blue.mariner.mariner.tv.account.TvAvatarCatalog
import blue.mariner.mariner.tv.discovery.TvDiscoveryMapper
import blue.mariner.mariner.tv.discovery.TvSeasonDetailUi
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
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class TvArtworkPathsMapperTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val mapper = TvDiscoveryMapper(context)

    @After
    fun tearDown() {
        MarinerThemeRuntime.reset()
    }

    @Test
    fun `credits preserve billing order combine distinct roles and reuse later portraits`() {
        val first = CastMember("a", "actor", "Lee", "Pilot")
        val detail = mapper.itemDetail(
            sampleTvItemDetail().copy(
                cast = listOf(
                    first,
                    CastMember("b", "other", "Lee", "Guard"),
                    first.copy(id = "c", characterName = " Captain ", headshotUrl = " /lee "),
                    first.copy(id = "d"),
                    first.copy(id = "e", personId = ""),
                    first.copy(id = "f", personId = ""),
                    first.copy(id = "../unsafe", characterName = "Removed")
                ),
                crew = listOf(
                    CrewMember("g", "actor", "Lee", "Writer"),
                    CrewMember("h", "actor", "Lee", "Director")
                )
            )
        )
        val separator = context.getString(R.string.tvCommon_listSeparator)
        assertEquals(listOf("a", "b", "e", "f"), detail.cast.map { it.id })
        assertEquals("Pilot${separator}Captain", detail.cast.first().role)
        assertEquals("/lee", detail.cast.first().headshotPath)
        assertEquals("Writer${separator}Director", detail.crew.single().role)
    }

    @Test
    fun `season rows borrow show art only when both season images are absent`() {
        val sample = sampleTvShowDetail()
        val season = Season(id = "one", showId = sample.show.id, seasonNumber = 1)
        val rows = mapper.showDetail(
            sample.copy(
                show = sample.show.copy(posterUrl = " /series ", backdropUrl = "/wide"),
                seasons = listOf(
                    season,
                    season.copy(id = "two", seasonNumber = 2, backdropUrl = "/second")
                )
            )
        ).seasons
        assertEquals(listOf("/series", "/second"), rows.map { it.artworkPath })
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
                        year = 2019,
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
        assertEquals(
            "Season 1${context.getString(R.string.tvCommon_listSeparator)}2019",
            seasonRow.subtitle
        )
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
    fun `season rows and detail keep localized number only for custom names`() {
        val separator = context.getString(R.string.tvCommon_listSeparator)
        val custom = Season(
            id = "custom",
            showId = "show-1",
            seasonNumber = 3,
            name = "The Lantern",
            year = 2021
        )
        val customNoYear = custom.copy(id = "custom-no-year", year = null)
        val defaultName = custom.copy(
            id = "default",
            name = context.getString(R.string.tvDetail_seasonNumber, 3L)
        )
        val blankName = custom.copy(id = "blank", name = "   ")
        val blankNoYear = blankName.copy(id = "blank-no-year", year = null)
        val special = Season(
            id = "special",
            showId = "show-1",
            seasonNumber = 0,
            name = "Specials"
        )
        val specialDefault = Season(
            id = "special-default",
            showId = "show-1",
            seasonNumber = 0,
            year = 2011
        )
        val show = mapper.showDetail(
            ShowDetail(
                show = ShowMetadata(id = "show-1", libraryId = "lib-1", title = "Show"),
                seasons = listOf(
                    special,
                    specialDefault,
                    custom,
                    customNoYear,
                    defaultName,
                    blankName,
                    blankNoYear
                )
            )
        )
        val rows = show.seasons.associateBy { it.id }
        assertEquals("The Lantern", rows.getValue("custom").title)
        assertEquals("Season 3${separator}2021", rows.getValue("custom").subtitle)
        assertEquals("The Lantern", rows.getValue("custom-no-year").title)
        assertEquals("Season 3", rows.getValue("custom-no-year").subtitle)
        assertEquals("Season 3", rows.getValue("default").title)
        assertEquals("2021", rows.getValue("default").subtitle)
        assertEquals("Season 3", rows.getValue("blank").title)
        assertEquals("2021", rows.getValue("blank").subtitle)
        assertEquals("Season 3", rows.getValue("blank-no-year").title)
        assertNull(rows.getValue("blank-no-year").subtitle)
        assertEquals("Specials", rows.getValue("special").title)
        assertEquals("Season 0", rows.getValue("special").subtitle)
        assertEquals("Season 0", rows.getValue("special-default").title)
        assertEquals("2011", rows.getValue("special-default").subtitle)

        fun detailFor(season: Season): TvSeasonDetailUi = mapper.seasonDetail(
            SeasonDetail(
                season = season,
                show = ShowReference(id = "show-1", title = "Show")
            )
        )
        val customDetail = detailFor(custom)
        assertEquals("The Lantern", customDetail.title)
        assertEquals(listOf("Season 3", "2021"), customDetail.heroMetadata)
        assertEquals(listOf("Season 3"), detailFor(customNoYear).heroMetadata)
        assertEquals("Season 3", detailFor(defaultName).title)
        assertEquals(listOf("2021"), detailFor(defaultName).heroMetadata)
        assertEquals(listOf("2021"), detailFor(blankName).heroMetadata)
        assertEquals("Season 3", detailFor(blankNoYear).title)
        assertEquals(emptyList<String>(), detailFor(blankNoYear).heroMetadata)
        assertEquals("Specials", detailFor(special).title)
        assertEquals(listOf("Season 0"), detailFor(special).heroMetadata)
        assertEquals("Season 0", detailFor(specialDefault).title)
        assertEquals(listOf("2011"), detailFor(specialDefault).heroMetadata)
    }

    @Test
    @Config(qualifiers = "de")
    fun `season number follows the active locale for custom and default names`() {
        val separator = context.getString(R.string.tvCommon_listSeparator)
        val label = context.getString(R.string.tvDetail_seasonNumber, 2L)
        assertTrue(label.startsWith("Staffel"))
        val show = mapper.showDetail(
            ShowDetail(
                show = ShowMetadata(id = "show-1", libraryId = "lib-1", title = "Show"),
                seasons = listOf(
                    Season(
                        id = "custom",
                        showId = "show-1",
                        seasonNumber = 2,
                        name = "The Lantern",
                        year = 2020
                    ),
                    Season(
                        id = "default",
                        showId = "show-1",
                        seasonNumber = 2,
                        name = label
                    )
                )
            )
        )
        val rows = show.seasons.associateBy { it.id }
        assertEquals("The Lantern", rows.getValue("custom").title)
        assertEquals("$label${separator}2020", rows.getValue("custom").subtitle)
        assertEquals(label, rows.getValue("default").title)
        assertNull(rows.getValue("default").subtitle)
        val detail = mapper.seasonDetail(
            SeasonDetail(
                season = Season(
                    id = "custom",
                    showId = "show-1",
                    seasonNumber = 2,
                    name = "The Lantern"
                ),
                show = ShowReference(id = "show-1", title = "Show")
            )
        )
        assertEquals(listOf(label), detail.heroMetadata)
    }

    @Test
    fun `detail hero metadata season overview and episode artwork map from contract fields`() {
        val item = mapper.itemDetail(
            ItemDetail(
                id = "item-1",
                libraryId = "lib-1",
                title = "Episode Title",
                year = 2020,
                runtime = 45,
                contentRating = "TV-14",
                episodeNumber = 3,
                posterUrl = "/episode-poster.webp",
                backdropUrl = "/episode-backdrop.webp"
            )
        )
        assertEquals(listOf("2020", "45 min", "TV-14"), item.heroMetadata)
        assertEquals(3L, item.episodeNumber)

        val show = mapper.showDetail(
            ShowDetail(
                show = ShowMetadata(
                    id = "show-1",
                    libraryId = "lib-1",
                    title = "Show",
                    year = 2019,
                    contentRating = "TV-PG",
                    averageRuntime = 50
                ),
                seasons = listOf(
                    Season(
                        id = "season-1",
                        showId = "show-1",
                        seasonNumber = 1,
                        name = "Season One",
                        overview = "The first season overview.",
                        posterUrl = "/season-poster.webp"
                    )
                )
            )
        )
        assertEquals(listOf("2019", "50 min", "TV-PG"), show.heroMetadata)
        assertEquals("The first season overview.", show.seasons.single().overview)

        val season = mapper.seasonDetail(
            SeasonDetail(
                season = Season(
                    id = "season-1",
                    showId = "show-1",
                    seasonNumber = 2,
                    name = "Season Two",
                    overview = "The second season overview.",
                    year = 2021
                ),
                show = ShowReference(id = "show-1", title = "Show")
            )
        )
        assertEquals("Show", season.showTitle)
        assertEquals(listOf("Season 2", "2021"), season.heroMetadata)
        assertEquals("2021", season.metadata.first { it.label == "Year" }.value)

        val episode = mapper.episode(
            MediaItem(
                id = "episode-1",
                title = "The Quiet Signal",
                episodeNumber = 4,
                overview = "A quiet signal arrives.",
                posterUrl = " /episode-poster.webp ",
                backdropUrl = "/episode-backdrop.webp",
                missingSince = 1700000000L
            )
        )
        assertEquals("The Quiet Signal", episode.title)
        assertEquals("A quiet signal arrives.", episode.subtitle)
        assertEquals(4L, episode.episodeNumber)
        assertEquals("/episode-poster.webp", episode.posterPath)
        assertEquals("/episode-backdrop.webp", episode.backdropPath)
        assertEquals("/episode-backdrop.webp", episode.artworkPath)
        assertTrue(episode.missing)

        val backdropOnlyEpisode = mapper.episode(
            MediaItem(id = "episode-2", title = "Backdrop Only", backdropUrl = "/only.webp")
        )
        assertEquals("/only.webp", backdropOnlyEpisode.artworkPath)
        assertFalse(backdropOnlyEpisode.missing)
    }

    @Test
    fun `rating capability and kid profile hide rating metadata`() {
        assertTrue(shouldShowTvRatingText("standard"))
        assertFalse(shouldShowTvRatingText("kid"))
        MarinerThemeRuntime.apply(
            sampleThemePayload(sampleTheme(showRatingText = false)).theme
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
