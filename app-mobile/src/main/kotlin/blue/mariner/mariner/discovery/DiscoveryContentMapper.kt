package blue.mariner.mariner.discovery

import android.content.Context
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.CastMember
import blue.mariner.mariner.core.api.Company
import blue.mariner.mariner.core.api.CrewMember
import blue.mariner.mariner.core.api.Genre
import blue.mariner.mariner.core.api.ItemDetail
import blue.mariner.mariner.core.api.LibraryEntry
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.Person
import blue.mariner.mariner.core.api.Season
import blue.mariner.mariner.core.api.SeasonDetail
import blue.mariner.mariner.core.api.Show
import blue.mariner.mariner.core.api.ShowDetail
import blue.mariner.mariner.core.api.ShowMetadata
import blue.mariner.mariner.core.api.Trailer
import dagger.hilt.android.qualifiers.ApplicationContext
import java.text.NumberFormat
import java.util.Locale
import javax.inject.Inject

/** Maps discovered server entries and metadata into localized immutable UI models. */
class DiscoveryContentMapper @Inject constructor(@ApplicationContext private val context: Context) {
    private val genreLabels = GenreLabels(context)

    fun libraryTitle(name: String?): String =
        name.cleaned() ?: context.getString(R.string.common_unknownLibrary)

    fun libraryTypeLabel(type: String): String = when (type.trim().lowercase()) {
        "movie" -> context.getString(R.string.home_libraryTypeMovie)
        "tv", "show", "series" -> context.getString(R.string.home_libraryTypeTv)
        "music", "audio" -> context.getString(R.string.home_libraryTypeMusic)
        else -> context.getString(R.string.home_libraryTypeOther)
    }

    fun genreLabel(genre: Genre): String = genreLabels.label(genre)

    fun libraryEntry(entry: LibraryEntry): DiscoveryEntryUi? {
        val kind = entry.kind.trim().lowercase()
        val isShow = kind == "tv" || kind == "show" || kind == "series"
        return if (isShow) {
            entry.show?.let { showEntry(it, entry.episodeCount) }
                ?: entry.item?.let(::itemEntry)
        } else {
            entry.item?.let(::itemEntry)
                ?: entry.show?.let { showEntry(it, entry.episodeCount) }
        }
    }

    fun person(person: Person): PersonUi = PersonUi(
        id = person.id,
        name = person.name.cleaned() ?: context.getString(R.string.detail_unknownPerson),
        subtitle = person.creditCount.takeIf { it > 0 }?.let {
            context.getString(R.string.search_creditCount, it)
        },
        headshotPath = person.headshotUrl.path()
    )

    fun itemDetail(detail: ItemDetail, showRatingText: Boolean = true): ItemDetailUi = ItemDetailUi(
        id = detail.id,
        title = detail.title.cleaned() ?: detail.episodeLabel()
            ?: context.getString(R.string.detail_untitled),
        episodeLabel = detail.title.cleaned()?.let { title ->
            detail.episodeLabel()?.takeUnless { it == title }
        },
        overview = detail.overview.cleaned(),
        hasArtwork = hasArtwork(detail.posterUrl, detail.backdropUrl),
        posterPath = detail.posterUrl.path(),
        backdropPath = detail.backdropUrl.path(),
        metadata = buildList {
            detail.year?.let { add(metadata(R.string.detail_year, it.toString(), isHero = true)) }
            detail.runtime?.let {
                add(
                    metadata(
                        R.string.detail_runtime,
                        context.getString(R.string.detail_runtimeMinutes, it),
                        isHero = true
                    )
                )
            }
            if (showRatingText) {
                detail.contentRating.cleaned()?.let {
                    add(
                        DetailMetadataUi(
                            label = context.getString(R.string.detail_contentRating),
                            value = it,
                            isRating = true,
                            isHero = true
                        )
                    )
                }
            }
            detail.releaseDate.cleaned()?.let {
                add(metadata(R.string.detail_releaseDate, it))
            }
            detail.voteAverage?.let(::formatScore)?.let {
                add(metadata(R.string.detail_voteAverage, it))
            }
            detail.marinerScore?.let(::formatScore)?.let {
                add(metadata(R.string.detail_marinerScore, it))
            }
            detail.status.cleaned()?.let { add(metadata(R.string.detail_status, it)) }
            detail.originalLanguage.cleaned()?.let {
                add(metadata(R.string.detail_language, languageName(it)))
            }
            detail.originalCountry.cleaned()?.let {
                add(metadata(R.string.detail_country, countryName(it)))
            }
        },
        genres = detail.genres.map(::genreLabel).distinct(),
        cast = detail.cast.map(::castCredit),
        crew = detail.crew.map(::crewCredit),
        companies = detail.companies.mapNotNull(::companyName),
        trailers = detail.trailers.mapNotNull(::trailer),
        canStartParty = detail.missingSince == null && detail.albumId == null,
        favorited = detail.favorited
    )

    private fun ItemDetail.episodeLabel(): String? = episodeNumber?.let {
        context.getString(R.string.detail_episodeNumber, it)
    }

    fun showDetail(detail: ShowDetail, showRatingText: Boolean = true): ShowDetailUi {
        val show = detail.show
        return ShowDetailUi(
            id = show.id,
            title = show.title.cleaned() ?: context.getString(R.string.detail_untitled),
            overview = show.overview.cleaned(),
            hasArtwork = hasArtwork(show.posterUrl, show.backdropUrl),
            posterPath = show.posterUrl.path(),
            backdropPath = show.backdropUrl.path(),
            metadata = showMetadata(show, showRatingText),
            genres = detail.genres.map(::genreLabel).distinct(),
            cast = detail.cast.map(::castCredit),
            crew = detail.crew.map(::crewCredit),
            companies = detail.companies.mapNotNull(::companyName),
            trailers = detail.trailers.mapNotNull(::trailer),
            seasons = detail.seasons.sortedBy { it.seasonNumber }.map(::season)
        )
    }

    fun seasonDetail(detail: SeasonDetail): SeasonDetailUi = SeasonDetailUi(
        id = detail.season.id,
        title = seasonTitle(detail.season),
        overview = detail.season.overview.cleaned(),
        hasArtwork = hasArtwork(detail.season.posterUrl, detail.season.backdropUrl),
        posterPath = detail.season.posterUrl.path(),
        backdropPath = detail.season.backdropUrl.path(),
        showTitle = detail.show.title.cleaned(),
        seasonNumber = detail.season.seasonNumber,
        year = detail.season.year,
        metadata = buildList {
            detail.show.title.cleaned()?.let { add(metadata(R.string.detail_show, it)) }
            add(metadata(R.string.detail_season, detail.season.seasonNumber.toString()))
            detail.season.year?.let { add(metadata(R.string.detail_year, it.toString())) }
        },
        genres = detail.genres.map(::genreLabel).distinct(),
        cast = detail.cast.map(::castCredit),
        crew = detail.crew.map(::crewCredit),
        trailers = detail.trailers.mapNotNull(::trailer)
    )

    fun mediaItemEntry(item: MediaItem): DiscoveryEntryUi = itemEntry(item)

    fun episode(item: MediaItem): EpisodeUi {
        val number = item.episodeNumber?.toLong()
        val fallback = number?.let { context.getString(R.string.detail_episodeNumber, it) }
            ?: context.getString(R.string.detail_untitled)
        return EpisodeUi(
            id = item.id,
            title = item.title.cleaned() ?: item.showTitle.cleaned() ?: fallback,
            subtitle = item.overview.cleaned(),
            episodeNumber = number,
            metadata = listOfNotNull(item.year?.toString()),
            hasArtwork = hasArtwork(item.posterUrl, item.backdropUrl),
            posterPath = item.posterUrl.path(),
            backdropPath = item.backdropUrl.path()
        )
    }

    private fun itemEntry(item: MediaItem): DiscoveryEntryUi {
        val title = item.title.cleaned()
            ?: item.showTitle.cleaned()
            ?: context.getString(R.string.detail_untitled)
        val showTitle = item.showTitle.cleaned()
        val subtitle = showTitle?.takeIf { it != title } ?: item.year?.toString()
        val metadata = when {
            item.seasonNumber != null && item.episodeNumber != null -> context.getString(
                R.string.home_seasonEpisode,
                item.seasonNumber,
                item.episodeNumber
            )
            item.episodeNumber != null -> context.getString(
                R.string.home_episode,
                item.episodeNumber
            )
            item.seasonNumber != null -> context.getString(R.string.home_season, item.seasonNumber)
            else -> null
        }
        return DiscoveryEntryUi(
            id = item.id,
            kind = DiscoveryEntryKind.Item,
            title = title,
            subtitle = subtitle,
            metadata = metadata,
            hasArtwork = hasArtwork(item.posterUrl, item.backdropUrl),
            posterPath = item.posterUrl.path(),
            backdropPath = item.backdropUrl.path()
        )
    }

    private fun showEntry(show: Show, episodeCount: Int?): DiscoveryEntryUi = DiscoveryEntryUi(
        id = show.id,
        kind = DiscoveryEntryKind.Show,
        title = show.title.cleaned() ?: context.getString(R.string.detail_untitled),
        subtitle = show.year?.toString(),
        metadata = episodeCount?.takeIf { it > 0 }?.let {
            context.getString(R.string.home_episodeCount, it)
        },
        hasArtwork = hasArtwork(show.posterUrl, show.backdropUrl),
        posterPath = show.posterUrl.path(),
        backdropPath = show.backdropUrl.path()
    )

    private fun showMetadata(show: ShowMetadata, showRatingText: Boolean): List<DetailMetadataUi> =
        buildList {
            show.year?.let { add(metadata(R.string.detail_year, it.toString(), isHero = true)) }
            if (showRatingText) {
                show.contentRating.cleaned()?.let {
                    add(
                        DetailMetadataUi(
                            label = context.getString(R.string.detail_contentRating),
                            value = it,
                            isRating = true,
                            isHero = true
                        )
                    )
                }
            }
            show.status.cleaned()?.let { add(metadata(R.string.detail_status, it)) }
            show.originalLanguage.cleaned()?.let {
                add(metadata(R.string.detail_language, languageName(it)))
            }
            show.originalCountry.cleaned()?.let {
                add(metadata(R.string.detail_country, countryName(it)))
            }
            show.originalNetwork.cleaned()?.let { add(metadata(R.string.detail_network, it)) }
            show.score?.let(::formatScore)?.let { add(metadata(R.string.detail_score, it)) }
            show.marinerScore?.let(::formatScore)?.let {
                add(metadata(R.string.detail_marinerScore, it))
            }
            show.averageRuntime?.let {
                add(
                    metadata(
                        R.string.detail_averageRuntime,
                        context.getString(R.string.detail_runtimeMinutes, it),
                        isHero = true
                    )
                )
            }
        }

    private fun season(season: Season): SeasonUi {
        val name = season.name.cleaned()
        val title = name ?: context.getString(R.string.detail_seasonNumber, season.seasonNumber)
        val separator = context.getString(R.string.common_listSeparator)
        val subtitleParts = buildList {
            if (name != null) {
                add(context.getString(R.string.detail_seasonNumber, season.seasonNumber))
            }
            season.year?.let { add(it.toString()) }
        }
        return SeasonUi(
            id = season.id,
            title = title,
            subtitle = subtitleParts.takeIf { it.isNotEmpty() }?.joinToString(separator),
            overview = season.overview.cleaned(),
            posterPath = season.posterUrl.path(),
            backdropPath = season.backdropUrl.path()
        )
    }

    private fun seasonTitle(season: Season): String = season.name.cleaned()
        ?: context.getString(R.string.detail_seasonNumber, season.seasonNumber)

    private fun castCredit(member: CastMember): CreditUi = CreditUi(
        id = member.id,
        personId = member.personId,
        name = member.name.cleaned() ?: context.getString(R.string.detail_unknownPerson),
        role = member.characterName.cleaned(),
        headshotPath = member.headshotUrl.path()
    )

    private fun crewCredit(member: CrewMember): CreditUi = CreditUi(
        id = member.id,
        personId = member.personId,
        name = member.name.cleaned() ?: context.getString(R.string.detail_unknownPerson),
        role = member.job.cleaned(),
        headshotPath = member.headshotUrl.path()
    )

    private fun companyName(company: Company): String? = company.name.cleaned()

    private fun trailer(trailer: Trailer): TrailerUi? {
        val name = trailer.name.cleaned()
        val url = trailer.url.cleaned()
        val site = trailer.site.cleaned()
        val kind = trailer.kind.cleaned()
        val hasMetadata = name != null || site != null || kind != null || trailer.isOfficial
        if (!hasMetadata && url.validHttpUrl() == null) {
            return null
        }
        val separator = context.getString(R.string.common_listSeparator)
        val details = listOfNotNull(kind, site)
            .distinct()
            .joinToString(separator)
            .takeIf { it.isNotEmpty() }
        return TrailerUi(
            name = name ?: site ?: kind ?: context.getString(R.string.detail_trailerFallback),
            details = details,
            isOfficial = trailer.isOfficial,
            url = url
        )
    }

    private fun metadata(labelRes: Int, value: String, isHero: Boolean = false): DetailMetadataUi =
        DetailMetadataUi(
            label = context.getString(labelRes),
            value = value,
            isHero = isHero
        )

    private fun formatScore(value: Double): String? {
        if (!value.isFinite()) return null
        val format = NumberFormat.getNumberInstance(uiLocale()).apply {
            maximumFractionDigits = 1
            minimumFractionDigits = 0
        }
        return format.format(value)
    }

    private fun languageName(code: String): String {
        val tag = code.trim().replace('_', '-')
        val display = Locale.forLanguageTag(tag).getDisplayLanguage(uiLocale()).cleaned()
        return display?.takeIf { !it.equals(tag, ignoreCase = true) } ?: code
    }

    private fun countryName(code: String): String {
        val region = code.trim().uppercase(Locale.ROOT)
        if (!REGION_PATTERN.matches(region)) return code
        val display = Locale.Builder()
            .setRegion(region)
            .build()
            .getDisplayCountry(uiLocale())
            .cleaned()
        return display?.takeIf { !it.equals(region, ignoreCase = true) } ?: code
    }

    private fun uiLocale(): Locale {
        val locales = context.resources.configuration.locales
        return if (locales.size() > 0) locales[0] else Locale.getDefault()
    }

    private fun hasArtwork(posterUrl: String?, backdropUrl: String?): Boolean =
        !posterUrl.isNullOrBlank() || !backdropUrl.isNullOrBlank()

    private fun String?.cleaned(): String? = this?.trim()?.takeIf(String::isNotEmpty)

    private fun String?.path(): String? = cleaned()

    private companion object {
        val REGION_PATTERN = Regex("^[A-Z]{2}$|^[0-9]{3}$")
    }
}
