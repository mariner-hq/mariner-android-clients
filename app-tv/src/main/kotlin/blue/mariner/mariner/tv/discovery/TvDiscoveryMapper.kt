package blue.mariner.mariner.tv.discovery

import android.content.Context
import blue.mariner.mariner.core.api.CastMember
import blue.mariner.mariner.core.api.CrewMember
import blue.mariner.mariner.core.api.ItemDetail
import blue.mariner.mariner.core.api.LibraryEntry
import blue.mariner.mariner.core.api.MediaItem
import blue.mariner.mariner.core.api.Person
import blue.mariner.mariner.core.api.Season
import blue.mariner.mariner.core.api.SeasonDetail
import blue.mariner.mariner.core.api.Show
import blue.mariner.mariner.core.api.ShowDetail
import blue.mariner.mariner.core.api.ShowMetadata
import blue.mariner.mariner.tv.R
import blue.mariner.mariner.tv.gateway.TvServerIds
import dagger.hilt.android.qualifiers.ApplicationContext
import java.text.NumberFormat
import java.util.Locale
import javax.inject.Inject

/** Maps discovered server entries and metadata into localized immutable TV UI models. */
class TvDiscoveryMapper @Inject constructor(@ApplicationContext private val context: Context) {
    private val genreLabels = TvGenreLabels(context)

    fun libraryTitle(name: String?): String =
        name.cleaned() ?: context.getString(R.string.tvCommon_unknownLibrary)

    fun libraryTypeLabel(type: String): String = context.getString(TvLibraryKind.from(type).label)

    fun genreLabel(genre: blue.mariner.mariner.core.api.Genre): String = genreLabels.label(genre)

    fun libraryEntry(entry: LibraryEntry): TvEntryUi? {
        val kind = entry.kind.trim().lowercase(Locale.ROOT)
        val isShow = kind == "tv" || kind == "show" || kind == "series"
        val candidate = if (isShow) {
            entry.show?.let { showEntry(it, entry.episodeCount) }
                ?: entry.item?.let(::itemEntry)
        } else {
            entry.item?.let(::itemEntry)
                ?: entry.show?.let { showEntry(it, entry.episodeCount) }
        }
        return candidate?.takeIf { TvServerIds.isValid(it.id) }
    }

    fun mediaItemEntry(item: MediaItem): TvEntryUi? = itemEntry(item)

    fun person(person: Person): TvPersonUi? {
        if (!TvServerIds.isValid(person.id)) return null
        return TvPersonUi(
            id = person.id,
            name = person.name.cleaned() ?: context.getString(R.string.tvCommon_unknownPerson),
            subtitle = person.creditCount.takeIf { it > 0 }?.let {
                context.getString(R.string.tvSearch_creditCount, it)
            },
            headshotPath = person.headshotUrl.path()
        )
    }

    fun itemDetail(detail: ItemDetail, showRatingText: Boolean = true): TvItemDetailUi =
        TvItemDetailUi(
            id = detail.id,
            title = detail.title.cleaned() ?: context.getString(R.string.tvCommon_untitled),
            overview = detail.overview.cleaned(),
            hasArtwork = hasArtwork(detail.posterUrl, detail.backdropUrl),
            metadata = buildList {
                detail.year?.let { add(metadata(R.string.tvDetail_year, it.toString())) }
                detail.runtime?.let {
                    add(
                        metadata(
                            R.string.tvDetail_runtime,
                            context.getString(R.string.tvDetail_runtimeMinutes, it)
                        )
                    )
                }
                if (showRatingText) {
                    detail.contentRating.cleaned()?.let {
                        add(metadata(R.string.tvDetail_contentRating, it))
                    }
                }
                detail.releaseDate.cleaned()?.let {
                    add(metadata(R.string.tvDetail_releaseDate, it))
                }
                detail.voteAverage?.let(::formatScore)?.let {
                    add(metadata(R.string.tvDetail_voteAverage, it))
                }
                detail.marinerScore?.let(::formatScore)?.let {
                    add(metadata(R.string.tvDetail_marinerScore, it))
                }
                detail.status.cleaned()?.let { add(metadata(R.string.tvDetail_status, it)) }
                detail.originalLanguage.cleaned()?.let {
                    add(metadata(R.string.tvDetail_language, languageName(it)))
                }
                detail.originalCountry.cleaned()?.let {
                    add(metadata(R.string.tvDetail_country, countryName(it)))
                }
            },
            heroMetadata = buildList {
                detail.year?.let { add(it.toString()) }
                detail.runtime?.let {
                    add(context.getString(R.string.tvDetail_runtimeMinutes, it))
                }
                if (showRatingText) {
                    detail.contentRating.cleaned()?.let(::add)
                }
            },
            genres = detail.genres.map(::genreLabel).distinct(),
            cast = detail.cast.credits(CastMember::personId, ::castCredit),
            crew = detail.crew.credits(CrewMember::personId, ::crewCredit),
            missing = detail.missingSince != null,
            episodeNumber = detail.episodeNumber,
            posterPath = detail.posterUrl.path(),
            backdropPath = detail.backdropUrl.path()
        )

    fun showDetail(detail: ShowDetail, showRatingText: Boolean = true): TvShowDetailUi =
        TvShowDetailUi(
            id = detail.show.id,
            title = detail.show.title.cleaned() ?: context.getString(R.string.tvCommon_untitled),
            overview = detail.show.overview.cleaned(),
            hasArtwork = hasArtwork(detail.show.posterUrl, detail.show.backdropUrl),
            metadata = showMetadata(detail.show, showRatingText),
            heroMetadata = buildList {
                detail.show.year?.let { add(it.toString()) }
                detail.show.averageRuntime?.let {
                    add(context.getString(R.string.tvDetail_runtimeMinutes, it))
                }
                if (showRatingText) {
                    detail.show.contentRating.cleaned()?.let(::add)
                }
            },
            genres = detail.genres.map(::genreLabel).distinct(),
            cast = detail.cast.credits(CastMember::personId, ::castCredit),
            crew = detail.crew.credits(CrewMember::personId, ::crewCredit),
            seasons = detail.seasons
                .filter { TvServerIds.isValid(it.id) && it.showId == detail.show.id }
                .sortedBy { it.seasonNumber }
                .map { season ->
                    val row = season(season)
                    if (row.artworkPath != null) {
                        row
                    } else {
                        row.copy(
                            posterPath = detail.show.posterUrl.path(),
                            backdropPath = detail.show.backdropUrl.path()
                        )
                    }
                },
            posterPath = detail.show.posterUrl.path(),
            backdropPath = detail.show.backdropUrl.path()
        )

    fun seasonDetail(detail: SeasonDetail): TvSeasonDetailUi {
        val heading = seasonHeading(detail.season)
        return TvSeasonDetailUi(
            id = detail.season.id,
            title = heading.title,
            overview = detail.season.overview.cleaned(),
            showTitle = detail.show.title.cleaned(),
            hasArtwork = hasArtwork(detail.season.posterUrl, detail.season.backdropUrl),
            metadata = buildList {
                detail.show.title.cleaned()?.let { add(metadata(R.string.tvDetail_show, it)) }
                add(metadata(R.string.tvDetail_season, detail.season.seasonNumber.toString()))
                detail.season.year?.let { add(metadata(R.string.tvDetail_year, it.toString())) }
            },
            heroMetadata = buildList {
                if (heading.isCustomName) add(heading.numberLabel)
                detail.season.year?.let { add(it.toString()) }
            },
            genres = detail.genres.map(::genreLabel).distinct(),
            cast = detail.cast.credits(CastMember::personId, ::castCredit),
            crew = detail.crew.credits(CrewMember::personId, ::crewCredit),
            posterPath = detail.season.posterUrl.path(),
            backdropPath = detail.season.backdropUrl.path()
        )
    }

    fun episode(item: MediaItem): TvEpisodeUi {
        val number = item.episodeNumber?.toLong()
        val fallback = number?.let { context.getString(R.string.tvDetail_episodeNumber, it) }
            ?: context.getString(R.string.tvCommon_untitled)
        return TvEpisodeUi(
            id = item.id,
            title = item.title.cleaned() ?: item.showTitle.cleaned() ?: fallback,
            subtitle = item.overview.cleaned(),
            episodeNumber = number,
            posterPath = item.posterUrl.path(),
            backdropPath = item.backdropUrl.path(),
            missing = item.missingSince != null
        )
    }

    private fun itemEntry(item: MediaItem): TvEntryUi? {
        if (!TvServerIds.isValid(item.id)) return null
        val title = item.title.cleaned()
            ?: item.showTitle.cleaned()
            ?: context.getString(R.string.tvCommon_untitled)
        val showTitle = item.showTitle.cleaned()
        val subtitle = showTitle?.takeIf { it != title } ?: item.year?.toString()
        val metadata = when {
            item.seasonNumber != null && item.episodeNumber != null -> context.getString(
                R.string.tvHome_seasonEpisode,
                item.seasonNumber,
                item.episodeNumber
            )
            item.episodeNumber != null -> context.getString(
                R.string.tvHome_episode,
                item.episodeNumber
            )
            item.seasonNumber != null -> context.getString(
                R.string.tvHome_season,
                item.seasonNumber
            )
            else -> null
        }
        return TvEntryUi(
            id = item.id,
            kind = TvEntryKind.Item,
            title = title,
            subtitle = subtitle,
            metadata = metadata,
            hasArtwork = hasArtwork(item.posterUrl, item.backdropUrl),
            posterPath = item.posterUrl.path(),
            backdropPath = item.backdropUrl.path()
        )
    }

    private fun showEntry(show: Show, episodeCount: Int?): TvEntryUi? {
        if (!TvServerIds.isValid(show.id)) return null
        return TvEntryUi(
            id = show.id,
            kind = TvEntryKind.Show,
            title = show.title.cleaned() ?: context.getString(R.string.tvCommon_untitled),
            subtitle = show.year?.toString(),
            metadata = episodeCount?.takeIf { it > 0 }?.let {
                context.getString(R.string.tvHome_episodeCount, it)
            },
            hasArtwork = hasArtwork(show.posterUrl, show.backdropUrl),
            posterPath = show.posterUrl.path(),
            backdropPath = show.backdropUrl.path()
        )
    }

    private fun showMetadata(show: ShowMetadata, showRatingText: Boolean): List<TvMetadataUi> =
        buildList {
            show.year?.let { add(metadata(R.string.tvDetail_year, it.toString())) }
            if (showRatingText) {
                show.contentRating.cleaned()?.let {
                    add(metadata(R.string.tvDetail_contentRating, it))
                }
            }
            show.status.cleaned()?.let { add(metadata(R.string.tvDetail_status, it)) }
            show.originalLanguage.cleaned()?.let {
                add(metadata(R.string.tvDetail_language, languageName(it)))
            }
            show.originalCountry.cleaned()?.let {
                add(metadata(R.string.tvDetail_country, countryName(it)))
            }
            show.originalNetwork.cleaned()?.let { add(metadata(R.string.tvDetail_network, it)) }
            show.score?.let(::formatScore)?.let { add(metadata(R.string.tvDetail_score, it)) }
            show.marinerScore?.let(::formatScore)?.let {
                add(metadata(R.string.tvDetail_marinerScore, it))
            }
            show.averageRuntime?.let {
                add(
                    metadata(
                        R.string.tvDetail_averageRuntime,
                        context.getString(R.string.tvDetail_runtimeMinutes, it)
                    )
                )
            }
        }

    private fun season(season: Season): TvSeasonUi {
        val heading = seasonHeading(season)
        val separator = context.getString(R.string.tvCommon_listSeparator)
        val subtitleParts = buildList {
            if (heading.isCustomName) add(heading.numberLabel)
            season.year?.let { add(it.toString()) }
        }
        return TvSeasonUi(
            id = season.id,
            title = heading.title,
            subtitle = subtitleParts.takeIf { it.isNotEmpty() }?.joinToString(separator),
            overview = season.overview.cleaned(),
            posterPath = season.posterUrl.path(),
            backdropPath = season.backdropUrl.path()
        )
    }

    private fun seasonHeading(season: Season): SeasonHeading {
        val numberLabel = context.getString(R.string.tvDetail_seasonNumber, season.seasonNumber)
        val customName = season.name.cleaned()?.takeIf {
            !it.equals(numberLabel, ignoreCase = true)
        }
        return SeasonHeading(
            title = customName ?: numberLabel,
            numberLabel = numberLabel,
            isCustomName = customName != null
        )
    }

    private data class SeasonHeading(
        val title: String,
        val numberLabel: String,
        val isCustomName: Boolean
    )

    /** Preserve billing order and keep unidentified contributors separate, even for namesakes. */
    private fun <T> List<T>.credits(
        personId: (T) -> String,
        credit: (T) -> TvCreditUi
    ): List<TvCreditUi> {
        val groups = linkedMapOf<String, MutableList<TvCreditUi>>()
        forEachIndexed { index, member ->
            val row = credit(member)
            if (!TvServerIds.isValid(row.id)) return@forEachIndexed
            val person = personId(member)
            val key = if (TvServerIds.isValid(person)) "person:$person" else "row:$index"
            groups.getOrPut(key) { mutableListOf() }.add(row)
        }
        val separator = context.getString(R.string.tvCommon_listSeparator)
        return groups.values.map { rows ->
            val first = rows.first()
            if (rows.size == 1) return@map first
            val roles = rows.mapNotNull { it.role }.distinct()
            first.copy(
                role = roles.takeIf { it.isNotEmpty() }?.joinToString(separator),
                headshotPath = rows.firstNotNullOfOrNull { it.headshotPath }
            )
        }
    }

    private fun castCredit(member: CastMember): TvCreditUi = TvCreditUi(
        id = member.id,
        name = member.name.cleaned() ?: context.getString(R.string.tvCommon_unknownPerson),
        role = member.characterName.cleaned(),
        headshotPath = member.headshotUrl.path()
    )

    private fun crewCredit(member: CrewMember): TvCreditUi = TvCreditUi(
        id = member.id,
        name = member.name.cleaned() ?: context.getString(R.string.tvCommon_unknownPerson),
        role = member.job.cleaned(),
        headshotPath = member.headshotUrl.path()
    )

    private fun metadata(labelRes: Int, value: String): TvMetadataUi =
        TvMetadataUi(label = context.getString(labelRes), value = value)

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
