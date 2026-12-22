package blue.mariner.mariner.smartplaylists

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.discovery.DiscoveryBreadthGateway
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonElement

/**
 * Resolves genre, library and person display names for one or more saved rule
 * trees. Callers supply their own generation/account fence so stale work or a
 * stale 401 can never touch a newer account.
 */
internal suspend fun resolveSmartPlaylistLookupNames(
    breadthGateway: DiscoveryBreadthGateway,
    mapper: SmartPlaylistUiMapper,
    rules: List<JsonElement?>,
    existing: SmartPlaylistLookupNames,
    isCurrent: () -> Boolean,
    onUnauthorized: () -> Unit
): SmartPlaylistLookupNames? {
    var genreNames = existing.genreNames
    try {
        val genres = breadthGateway.genres()
        if (!isCurrent()) return null
        genreNames = mapper.genreChoices(genres).associate { it.id to it.label }
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: MarinerError) {
        if (!isCurrent()) return null
        if (error is MarinerError.Unauthorized) {
            onUnauthorized()
            return existing
        }
    }

    var libraryNames = existing.libraryNames
    try {
        val libraries = breadthGateway.libraries()
        if (!isCurrent()) return null
        libraryNames = mapper.libraryChoices(libraries).associate { it.id to it.label }
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: MarinerError) {
        if (!isCurrent()) return null
        if (error is MarinerError.Unauthorized) {
            onUnauthorized()
            return SmartPlaylistLookupNames(
                genreNames = genreNames,
                libraryNames = libraryNames,
                personNames = existing.personNames
            )
        }
    }

    val personNames = existing.personNames.toMutableMap()
    val personIds = rules.flatMap { SmartPlaylistRuleSummary.personIds(it) }.distinct()
    for (id in personIds) {
        if (personNames.containsKey(id)) continue
        if (!isCurrent()) return null
        try {
            val person = breadthGateway.person(id)
            if (!isCurrent()) return null
            personNames[id] = mapper.personChoice(person).label
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            if (!isCurrent()) return null
            if (error is MarinerError.Unauthorized) {
                onUnauthorized()
                return SmartPlaylistLookupNames(
                    genreNames = genreNames,
                    libraryNames = libraryNames,
                    personNames = personNames
                )
            }
        }
    }
    if (!isCurrent()) return null
    return SmartPlaylistLookupNames(
        genreNames = genreNames,
        libraryNames = libraryNames,
        personNames = personNames
    )
}
