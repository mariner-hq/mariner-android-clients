package blue.mariner.mariner.smartplaylists

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.SmartPlaylistRequest
import blue.mariner.mariner.discovery.DiscoveryBreadthGateway
import blue.mariner.mariner.discovery.DiscoveryGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

internal data class SmartPlaylistPersonSearchResult(
    val results: List<SmartPlaylistChoiceUi> = emptyList(),
    val errorMessage: String? = null,
    val unauthorized: Boolean = false
)

/** Debounced person lookup used by the editor's Person rule control. */
internal suspend fun searchSmartPlaylistPeople(
    discoveryGateway: DiscoveryGateway,
    mapper: SmartPlaylistUiMapper,
    query: String,
    debounceMillis: Long,
    failureMessage: String,
    isCurrent: () -> Boolean
): SmartPlaylistPersonSearchResult? {
    try {
        delay(debounceMillis)
        if (!isCurrent()) return null
        val response = discoveryGateway.search(
            query = query,
            type = null,
            offset = 0,
            limit = PERSON_SEARCH_LIMIT
        )
        if (!isCurrent()) return null
        return SmartPlaylistPersonSearchResult(
            results = response.people.map(mapper::personChoice)
        )
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: MarinerError) {
        if (!isCurrent()) return null
        return if (error is MarinerError.Unauthorized) {
            SmartPlaylistPersonSearchResult(unauthorized = true)
        } else {
            SmartPlaylistPersonSearchResult(errorMessage = failureMessage)
        }
    }
}

internal sealed interface SmartPlaylistSaveOutcome {
    data object Saved : SmartPlaylistSaveOutcome

    data object Unauthorized : SmartPlaylistSaveOutcome

    data class Failed(val message: String) : SmartPlaylistSaveOutcome
}

/** Creates or updates a saved playlist with the draft's rules and sort tokens. */
internal suspend fun saveSmartPlaylistDraft(
    breadthGateway: DiscoveryBreadthGateway,
    playlistId: String?,
    draft: SmartPlaylistDraft,
    name: String,
    invalidMessage: String,
    fallbackMessage: String,
    networkMessage: (MarinerError.Network) -> String
): SmartPlaylistSaveOutcome {
    val request = SmartPlaylistRequest(
        name = name,
        rules = draft.requestRules(),
        sorts = draft.sorts
    )
    return try {
        if (playlistId != null) {
            breadthGateway.updateSmartPlaylist(playlistId, request)
        } else {
            breadthGateway.createSmartPlaylist(request)
        }
        SmartPlaylistSaveOutcome.Saved
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: MarinerError) {
        when {
            error is MarinerError.Unauthorized -> SmartPlaylistSaveOutcome.Unauthorized
            error is MarinerError.Server && error.statusCode == 422 ->
                SmartPlaylistSaveOutcome.Failed(invalidMessage)
            error is MarinerError.Network ->
                SmartPlaylistSaveOutcome.Failed(networkMessage(error))
            else -> SmartPlaylistSaveOutcome.Failed(fallbackMessage)
        }
    }
}

private const val PERSON_SEARCH_LIMIT = 8

internal data class SmartPlaylistEditorLookupResult(
    val genreChoices: List<SmartPlaylistChoiceUi>? = null,
    val libraryChoices: List<SmartPlaylistChoiceUi>? = null,
    val unauthorized: Boolean = false
)

/** Loads genre and library choices for the editor with independent failures. */
internal suspend fun loadSmartPlaylistEditorLookups(
    breadthGateway: DiscoveryBreadthGateway,
    mapper: SmartPlaylistUiMapper,
    isCurrent: () -> Boolean
): SmartPlaylistEditorLookupResult? {
    var genreChoices: List<SmartPlaylistChoiceUi>? = null
    try {
        val genres = breadthGateway.genres()
        if (!isCurrent()) return null
        genreChoices = mapper.genreChoices(genres)
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: MarinerError) {
        if (!isCurrent()) return null
        if (error is MarinerError.Unauthorized) {
            return SmartPlaylistEditorLookupResult(unauthorized = true)
        }
    }
    var libraryChoices: List<SmartPlaylistChoiceUi>? = null
    try {
        val libraries = breadthGateway.libraries()
        if (!isCurrent()) return null
        libraryChoices = mapper.libraryChoices(libraries)
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: MarinerError) {
        if (!isCurrent()) return null
        if (error is MarinerError.Unauthorized) {
            return SmartPlaylistEditorLookupResult(
                genreChoices = genreChoices,
                unauthorized = true
            )
        }
    }
    if (!isCurrent()) return null
    return SmartPlaylistEditorLookupResult(
        genreChoices = genreChoices,
        libraryChoices = libraryChoices
    )
}
