package blue.mariner.mariner.discovery

import android.content.Context
import blue.mariner.mariner.R
import blue.mariner.mariner.collections.CollectionUi
import blue.mariner.mariner.core.api.CollectionResponse
import blue.mariner.mariner.core.api.GenreResponse
import blue.mariner.mariner.core.api.LibraryEntry
import blue.mariner.mariner.core.api.PersonResponse
import blue.mariner.mariner.genres.GenreUi
import blue.mariner.mariner.people.PeopleItemUi
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Maps M7 discovery-breadth DTOs into immutable localized UI models. */
class DiscoveryBreadthMapper @Inject constructor(
    @ApplicationContext private val context: Context,
    private val contentMapper: DiscoveryContentMapper,
    private val genreLabels: GenreLabels
) {
    fun collection(response: CollectionResponse): CollectionUi = CollectionUi(
        id = response.id,
        name = response.name.cleaned() ?: context.getString(R.string.collections_title),
        itemCount = response.itemCount.coerceAtLeast(0),
        containsTarget = response.containsTarget,
        itemCountLabel = context.getString(
            R.string.common_itemCount,
            response.itemCount.coerceAtLeast(0)
        )
    )

    fun genre(response: GenreResponse): GenreUi {
        val label = genreLabels.label(response)
        val itemCount = response.itemCount.coerceAtLeast(0)
        return GenreUi(
            id = response.id,
            label = label,
            itemCount = itemCount,
            itemCountLabel = context.getString(R.string.genres_itemCount, itemCount),
            hasArtwork = !response.imageUrl.isNullOrBlank(),
            imagePath = response.imageUrl.cleaned()
        )
    }

    fun person(person: PersonResponse): PeopleItemUi {
        val name = person.name.cleaned() ?: context.getString(R.string.detail_unknownPerson)
        val credits = person.creditCount.coerceAtLeast(0)
        return PeopleItemUi(
            id = person.id,
            name = name,
            initials = initialsFor(name),
            creditCount = credits,
            creditCountLabel = context.getString(R.string.people_creditCount, credits),
            headshotPath = person.headshotUrl.cleaned()
        )
    }

    fun libraryEntry(entry: LibraryEntry): DiscoveryEntryUi? = contentMapper.libraryEntry(entry)

    private fun String?.cleaned(): String? = this?.trim()?.takeIf(String::isNotEmpty)
}

/** Initials avatar text built from a display name without remote artwork. */
internal fun initialsFor(name: String): String {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.take(2)
    val letters = parts.mapNotNull { it.firstOrNull()?.uppercaseChar() }.joinToString("")
    return letters.ifEmpty { "?" }
}
