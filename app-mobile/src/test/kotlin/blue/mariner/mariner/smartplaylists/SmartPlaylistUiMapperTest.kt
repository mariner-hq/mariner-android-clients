package blue.mariner.mariner.smartplaylists

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.discovery.DiscoveryContentMapper
import blue.mariner.mariner.discovery.GenreLabels
import blue.mariner.mariner.discovery.sampleGenre
import blue.mariner.mariner.discovery.samplePerson
import blue.mariner.mariner.discovery.sampleSmartPlaylist
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SmartPlaylistUiMapperTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val mapper = SmartPlaylistUiMapper(
        context,
        DiscoveryContentMapper(context),
        GenreLabels(context)
    )

    @Test
    fun `labels cover every field operator sort provider and metric`() {
        val labels = mapper.labels()
        assertEquals(SmartPlaylistRuleField.entries.toSet(), labels.fieldLabels.keys)
        assertEquals(SmartPlaylistFilterOperator.entries.toSet(), labels.operatorLabels.keys)
        assertEquals(SmartPlaylistSortField.entries.toSet(), labels.sortLabels.keys)
        assertEquals("TMDB", labels.providerLabels["tmdb"])
        assertEquals("TVDB", labels.providerLabels["tvdb"])
        assertEquals("User rating", labels.metricLabels["user_rating"])
        assertEquals("Popularity", labels.metricLabels["popularity"])
        assertEquals("Critic rating", labels.metricLabels["critic_rating"])
        assertEquals(
            context.getString(R.string.smartPlaylists_ruleUnknownValue),
            labels.unknownValue
        )
        assertTrue(labels.fieldLabels.values.all { it.isNotBlank() })
        assertTrue(labels.operatorLabels.values.all { it.isNotBlank() })
        assertTrue(labels.sortLabels.values.all { it.isNotBlank() })
    }

    @Test
    fun `maps playlist response summary with lookups and fallback ids`() {
        val rules = Json.parseToJsonElement(
            """{"kind":"clause","field":"genre","operator":"in","value":{"type":"text_list","value":["g1","missing"]}}"""
        )
        val response = sampleSmartPlaylist(name = "Dramas", rules = rules)
        val unresolved = mapper.smartPlaylist(response)
        assertEquals("Dramas", unresolved.name)
        assertTrue(unresolved.autoUpdating)
        assertTrue(unresolved.summary.contains("Genre is one of"))
        assertTrue(unresolved.summary.contains("Unknown value"))
        assertTrue(!unresolved.summary.contains("g1"))
        assertTrue(!unresolved.summary.contains("missing"))
        val resolved = mapper.smartPlaylist(
            response,
            SmartPlaylistLookupNames(genreNames = mapOf("g1" to "Drama"))
        )
        assertTrue(resolved.summary.contains("Drama, Unknown value"))
        assertTrue(!resolved.summary.contains("g1"))
        val header = mapper.header(
            response,
            SmartPlaylistLookupNames(genreNames = mapOf("g1" to "Drama"))
        )
        assertEquals("Dramas", header.name)
        assertTrue(header.summary.contains("Drama, Unknown value"))
        assertTrue(!header.summary.contains("missing"))
        assertEquals(
            context.getString(R.string.smartPlaylists_autoUpdatingNote),
            header.autoUpdatingNote
        )
    }

    @Test
    fun `maps lookup choices and editor vocabularies`() {
        val genres = mapper.genreChoices(
            listOf(sampleGenre(key = "science_fiction", name = "Sci-Fi"))
        )
        assertEquals(context.getString(R.string.genres_scienceFiction), genres.single().label)
        val libraries = mapper.libraryChoices(
            listOf(
                blue.mariner.mariner.core.api.MediaLibrary(
                    id = "lib-1",
                    name = "Cinema",
                    type = "movie",
                    itemCount = 5
                )
            )
        )
        assertEquals(SmartPlaylistChoiceUi("lib-1", "Cinema"), libraries.single())
        val person = mapper.personChoice(samplePerson(name = "Jane Doe"))
        assertEquals(SmartPlaylistChoiceUi("person-1", "Jane Doe"), person)
        assertEquals(
            listOf("movie", "tv", "music", "other"),
            mapper.kindChoices().map { it.id }
        )
        assertTrue(mapper.contentRatingChoices().any { it.id == "PG-13" })
        assertEquals(listOf("tmdb", "tvdb", "rt"), mapper.providerChoices("rt").map { it.id })
        assertEquals(
            listOf("user_rating"),
            mapper.metricChoices("tmdb", "user_rating").map { it.id }
        )
        assertEquals(
            listOf("popularity"),
            mapper.metricChoices("tvdb", "popularity").map { it.id }
        )
        assertEquals(
            listOf("popularity", "critic_rating"),
            mapper.metricChoices("tvdb", "critic_rating").map { it.id }
        )
        assertEquals(
            context.getString(R.string.smartPlaylists_ruleMetricCriticRating),
            mapper.metricChoices("tvdb", "critic_rating").last().label
        )
        assertEquals(
            listOf("legacy"),
            mapper.metricChoices("unknown", "legacy").map { it.id }
        )
        assertTrue(mapper.sortFieldChoices().any { it.id == "release_date" })
        assertTrue(mapper.fieldChoices().any { it.id == "provider_score" })
        assertTrue(
            mapper.libraryEntry(blue.mariner.mariner.core.api.LibraryEntry(kind = "movie")) == null
        )
    }

    @Test
    fun `draft reads rules and response sorts string`() {
        val rules = Json.parseToJsonElement(
            """{"kind":"clause","field":"title","operator":"contains","value":{"type":"text","value":"x"}}"""
        )
        val draft = mapper.draft(
            sampleSmartPlaylist(rules = rules, sorts = "rating_desc,unknown_asc")
        )
        assertEquals(rules, draft.requestRules())
        assertEquals(listOf("rating_desc", "unknown_asc"), draft.sorts)
    }
}
