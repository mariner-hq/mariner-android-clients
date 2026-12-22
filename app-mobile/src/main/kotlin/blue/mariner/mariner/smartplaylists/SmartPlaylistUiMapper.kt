package blue.mariner.mariner.smartplaylists

import android.content.Context
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.GenreResponse
import blue.mariner.mariner.core.api.LibraryEntry
import blue.mariner.mariner.core.api.MediaLibrary
import blue.mariner.mariner.core.api.PersonResponse
import blue.mariner.mariner.core.api.SmartPlaylistResponse
import blue.mariner.mariner.discovery.DiscoveryContentMapper
import blue.mariner.mariner.discovery.DiscoveryEntryUi
import blue.mariner.mariner.discovery.GenreLabels
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.serialization.json.JsonElement

/** Maps smart-playlist DTOs and rule vocabularies to localized UI models. */
class SmartPlaylistUiMapper @Inject constructor(
    @ApplicationContext private val context: Context,
    private val contentMapper: DiscoveryContentMapper,
    private val genreLabels: GenreLabels
) {
    fun labels(): SmartPlaylistSummaryLabels = SmartPlaylistSummaryLabels(
        matchesEverything = context.getString(R.string.smartPlaylists_matchesEverything),
        unsupported = context.getString(R.string.smartPlaylists_ruleUnsupported),
        conjunctionAnd = context.getString(R.string.smartPlaylists_ruleConjunctionAnd),
        conjunctionOr = context.getString(R.string.smartPlaylists_ruleConjunctionOr),
        watched = context.getString(R.string.smartPlaylists_ruleWatched),
        notWatched = context.getString(R.string.smartPlaylists_ruleNotWatched),
        watchedYes = context.getString(R.string.smartPlaylists_ruleTrue),
        watchedNo = context.getString(R.string.smartPlaylists_ruleFalse),
        addedFormat = context.getString(R.string.smartPlaylists_ruleAddedWithinDays),
        fieldSummaryFormat = context.getString(R.string.smartPlaylists_ruleFieldSummaryFormat),
        fieldValueFormat = context.getString(R.string.smartPlaylists_ruleFieldValueFormat),
        listSeparator = context.getString(R.string.common_listSeparator),
        fieldLabels = SmartPlaylistRuleField.entries.associateWith { field ->
            context.getString(fieldLabelRes(field))
        },
        operatorLabels = SmartPlaylistFilterOperator.entries.associateWith { operator ->
            context.getString(operatorLabelRes(operator))
        },
        kindLabels = mapOf(
            "movie" to context.getString(R.string.home_libraryTypeMovie),
            "tv" to context.getString(R.string.home_libraryTypeTv),
            "music" to context.getString(R.string.home_libraryTypeMusic),
            "other" to context.getString(R.string.home_libraryTypeOther)
        ),
        providerLabels = mapOf(
            "tmdb" to context.getString(R.string.smartPlaylists_ruleProviderTmdb),
            "tvdb" to context.getString(R.string.smartPlaylists_ruleProviderTvdb)
        ),
        metricLabels = mapOf(
            "user_rating" to context.getString(R.string.smartPlaylists_ruleMetricUserRating),
            "popularity" to context.getString(R.string.smartPlaylists_ruleMetricPopularity),
            "critic_rating" to context.getString(R.string.smartPlaylists_ruleMetricCriticRating)
        ),
        sortLabels = SmartPlaylistSortField.entries.associateWith { field ->
            context.getString(sortLabelRes(field))
        }
    )

    fun summary(
        rules: JsonElement?,
        lookups: SmartPlaylistLookupNames = SmartPlaylistLookupNames()
    ): String = SmartPlaylistRuleSummary.summary(rules, labels(), lookups)

    fun smartPlaylist(response: SmartPlaylistResponse): SmartPlaylistUi = SmartPlaylistUi(
        id = response.id,
        name = response.name.trim().ifEmpty { context.getString(R.string.smartPlaylists_title) },
        summary = summary(response.rules),
        autoUpdating = true
    )

    fun header(
        response: SmartPlaylistResponse,
        lookups: SmartPlaylistLookupNames
    ): SmartPlaylistHeaderUi = SmartPlaylistHeaderUi(
        name = response.name.trim().ifEmpty {
            context.getString(R.string.smartPlaylists_title)
        },
        summary = summary(response.rules, lookups),
        autoUpdatingNote = context.getString(R.string.smartPlaylists_autoUpdatingNote)
    )

    fun draft(response: SmartPlaylistResponse): SmartPlaylistDraft =
        SmartPlaylistDraft(rules = response.rules, sorts = response.sorts)

    fun libraryEntry(entry: LibraryEntry): DiscoveryEntryUi? = contentMapper.libraryEntry(entry)

    fun genreChoices(genres: List<GenreResponse>): List<SmartPlaylistChoiceUi> =
        genres.map { SmartPlaylistChoiceUi(id = it.id, label = genreLabels.label(it)) }

    fun libraryChoices(libraries: List<MediaLibrary>): List<SmartPlaylistChoiceUi> =
        libraries.map { library ->
            SmartPlaylistChoiceUi(
                id = library.id,
                label = contentMapper.libraryTitle(library.name)
            )
        }

    fun personChoice(person: PersonResponse): SmartPlaylistChoiceUi = SmartPlaylistChoiceUi(
        id = person.id,
        label = person.name.trim().ifEmpty {
            context.getString(R.string.detail_unknownPerson)
        }
    )

    fun kindChoices(): List<SmartPlaylistChoiceUi> {
        val kindLabels = labels().kindLabels
        return listOf("movie", "tv", "music", "other").map { value ->
            SmartPlaylistChoiceUi(
                id = value,
                label = kindLabels[value] ?: value
            )
        }
    }

    fun contentRatingChoices(): List<SmartPlaylistChoiceUi> = CONTENT_RATINGS.map { rating ->
        SmartPlaylistChoiceUi(id = rating, label = rating)
    }

    fun providerChoices(current: String?): List<SmartPlaylistChoiceUi> {
        val labels = labels()
        val base = listOf(
            SmartPlaylistChoiceUi("tmdb", labels.providerLabel("tmdb")),
            SmartPlaylistChoiceUi("tvdb", labels.providerLabel("tvdb"))
        )
        val unknown = current?.takeIf { it.isNotBlank() && base.none { item -> item.id == it } }
        return if (unknown != null) {
            base + SmartPlaylistChoiceUi(unknown, labels.providerLabel(unknown))
        } else {
            base
        }
    }

    fun metricChoices(current: String?): List<SmartPlaylistChoiceUi> {
        val labels = labels()
        val base = listOf(
            SmartPlaylistChoiceUi("user_rating", labels.metricLabel("user_rating")),
            SmartPlaylistChoiceUi("critic_rating", labels.metricLabel("critic_rating")),
            SmartPlaylistChoiceUi("popularity", labels.metricLabel("popularity"))
        )
        val unknown = current?.takeIf { it.isNotBlank() && base.none { item -> item.id == it } }
        return if (unknown != null) {
            base + SmartPlaylistChoiceUi(unknown, labels.metricLabel(unknown))
        } else {
            base
        }
    }

    fun sortFieldChoices(): List<SmartPlaylistChoiceUi> {
        val labels = labels()
        return SmartPlaylistSortField.entries.map { field ->
            SmartPlaylistChoiceUi(field.wire, labels.sortLabel(field))
        }
    }

    fun fieldChoices(): List<SmartPlaylistChoiceUi> {
        val labels = labels()
        return SmartPlaylistRuleField.entries.map { field ->
            SmartPlaylistChoiceUi(field.wire, labels.fieldLabel(field))
        }
    }

    fun fieldLabel(field: SmartPlaylistRuleField): String = labels().fieldLabel(field)

    fun operatorLabel(operator: SmartPlaylistFilterOperator): String =
        labels().operatorLabel(operator)

    fun sortLabel(field: SmartPlaylistSortField): String = labels().sortLabel(field)

    fun kindLabel(value: String): String = labels().kindLabel(value)

    fun fieldLabelRes(field: SmartPlaylistRuleField): Int = when (field) {
        SmartPlaylistRuleField.Title -> R.string.smartPlaylists_ruleFieldTitle
        SmartPlaylistRuleField.Kind -> R.string.smartPlaylists_ruleFieldKind
        SmartPlaylistRuleField.Genre -> R.string.smartPlaylists_ruleFieldGenre
        SmartPlaylistRuleField.Year -> R.string.smartPlaylists_ruleFieldYear
        SmartPlaylistRuleField.Rating -> R.string.smartPlaylists_ruleFieldRating
        SmartPlaylistRuleField.MarinerScore -> R.string.smartPlaylists_ruleFieldMarinerScore
        SmartPlaylistRuleField.Runtime -> R.string.smartPlaylists_ruleFieldRuntime
        SmartPlaylistRuleField.Added -> R.string.smartPlaylists_ruleFieldAdded
        SmartPlaylistRuleField.ReleaseDate -> R.string.smartPlaylists_ruleFieldReleaseDate
        SmartPlaylistRuleField.AddedWithinDays ->
            R.string.smartPlaylists_ruleFieldAddedWithinDays
        SmartPlaylistRuleField.ContentRating -> R.string.smartPlaylists_ruleFieldContentRating
        SmartPlaylistRuleField.Library -> R.string.smartPlaylists_ruleFieldLibrary
        SmartPlaylistRuleField.Person -> R.string.smartPlaylists_ruleFieldPerson
        SmartPlaylistRuleField.Company -> R.string.smartPlaylists_ruleFieldCompany
        SmartPlaylistRuleField.Network -> R.string.smartPlaylists_ruleFieldNetwork
        SmartPlaylistRuleField.OriginalLanguage ->
            R.string.smartPlaylists_ruleFieldOriginalLanguage
        SmartPlaylistRuleField.Country -> R.string.smartPlaylists_ruleFieldCountry
        SmartPlaylistRuleField.ProviderScore ->
            R.string.smartPlaylists_ruleFieldProviderScore
        SmartPlaylistRuleField.Watched -> R.string.smartPlaylists_ruleFieldWatched
        SmartPlaylistRuleField.Unmatched -> R.string.smartPlaylists_ruleFieldUnmatched
    }

    fun operatorLabelRes(operator: SmartPlaylistFilterOperator): Int = when (operator) {
        SmartPlaylistFilterOperator.Contains -> R.string.smartPlaylists_operatorContains
        SmartPlaylistFilterOperator.Eq -> R.string.smartPlaylists_operatorEq
        SmartPlaylistFilterOperator.NotEq -> R.string.smartPlaylists_operatorNotEq
        SmartPlaylistFilterOperator.Gt -> R.string.smartPlaylists_operatorGt
        SmartPlaylistFilterOperator.Gte -> R.string.smartPlaylists_operatorGte
        SmartPlaylistFilterOperator.Lt -> R.string.smartPlaylists_operatorLt
        SmartPlaylistFilterOperator.Lte -> R.string.smartPlaylists_operatorLte
        SmartPlaylistFilterOperator.In -> R.string.smartPlaylists_operatorIn
        SmartPlaylistFilterOperator.NotIn -> R.string.smartPlaylists_operatorNotIn
    }

    fun sortLabelRes(field: SmartPlaylistSortField): Int = when (field) {
        SmartPlaylistSortField.Title -> R.string.smartPlaylists_sortTitle
        SmartPlaylistSortField.Added -> R.string.smartPlaylists_sortAdded
        SmartPlaylistSortField.Updated -> R.string.smartPlaylists_sortUpdated
        SmartPlaylistSortField.Year -> R.string.smartPlaylists_sortYear
        SmartPlaylistSortField.ReleaseDate -> R.string.smartPlaylists_sortReleaseDate
        SmartPlaylistSortField.Rating -> R.string.smartPlaylists_sortRating
        SmartPlaylistSortField.Popularity -> R.string.smartPlaylists_sortPopularity
        SmartPlaylistSortField.MarinerScore -> R.string.smartPlaylists_sortMarinerScore
        SmartPlaylistSortField.Runtime -> R.string.smartPlaylists_sortRuntime
        SmartPlaylistSortField.Size -> R.string.smartPlaylists_sortSize
        SmartPlaylistSortField.EpisodeCount -> R.string.smartPlaylists_sortEpisodes
        SmartPlaylistSortField.SeasonCount -> R.string.smartPlaylists_sortSeasons
        SmartPlaylistSortField.NextAirDate -> R.string.smartPlaylists_sortNextAir
    }

    private companion object {
        val CONTENT_RATINGS = listOf(
            "G", "PG", "PG-13", "R", "NC-17",
            "TV-Y", "TV-Y7", "TV-G", "TV-PG", "TV-14", "TV-MA"
        )
    }
}
