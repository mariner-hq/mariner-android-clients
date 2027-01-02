package blue.mariner.mariner.discovery

import androidx.core.net.toUri
import kotlin.uuid.Uuid

/** One localized metadata label and value on a detail screen. */
data class DetailMetadataUi(
    val label: String,
    val value: String,
    val isRating: Boolean = false,
    val isHero: Boolean = false
)

/** One localized credit row for cast or crew. */
data class CreditUi(
    val id: String,
    val name: String,
    val role: String?,
    val headshotPath: String? = null,
    val personId: String? = null
) {
    // The server parses PersonId as a UUID. A credit's own id can refer to a different record.
    val destinationId: String? = personId?.let { Uuid.parseOrNull(it)?.toString() }
}

/** Trailer metadata; HTTP(S) URLs may be opened when actionable. */
data class TrailerUi(
    val name: String,
    val details: String?,
    val isOfficial: Boolean,
    val url: String? = null
) {
    val actionableUrl: String?
        get() = url.validHttpUrl()
}

/** Returns a trimmed HTTP(S) URL with a host, or null for non-openable values. */
fun String?.validHttpUrl(): String? {
    val raw = this?.trim()?.takeIf(String::isNotEmpty) ?: return null
    val uri = raw.toUri()
    val scheme = uri.scheme?.lowercase()
    if (scheme != "http" && scheme != "https") return null
    if (uri.host.isNullOrBlank()) return null
    return raw
}

/** Immutable item detail content mapped from the server contract. */
data class ItemDetailUi(
    val id: String,
    val title: String,
    val overview: String? = null,
    val hasArtwork: Boolean = false,
    val metadata: List<DetailMetadataUi> = emptyList(),
    val genres: List<String> = emptyList(),
    val cast: List<CreditUi> = emptyList(),
    val crew: List<CreditUi> = emptyList(),
    val companies: List<String> = emptyList(),
    val trailers: List<TrailerUi> = emptyList(),
    val canStartParty: Boolean = false,
    val favorited: Boolean = false,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val episodeLabel: String? = null
)

/** Item favorite mutation state; only updated on a confirmed server success. */
data class ItemFavoriteUi(val isBusy: Boolean = false, val errorMessage: String? = null)

/** Item-detail party resolution and start/join action state. */
data class ItemDetailPartyUi(
    val existingPartyId: String? = null,
    val isBusy: Boolean = false,
    val errorMessage: String? = null,
    val openPartyId: String? = null
)

/** Loading, loaded or error state for item detail. */
sealed interface ItemDetailState {
    data object Loading : ItemDetailState

    data class Loaded(val detail: ItemDetailUi) : ItemDetailState

    data class Error(val message: String) : ItemDetailState
}

/** Immutable state for the item detail screen. */
data class ItemDetailUiState(
    val state: ItemDetailState = ItemDetailState.Loading,
    val party: ItemDetailPartyUi = ItemDetailPartyUi(),
    val favorite: ItemFavoriteUi = ItemFavoriteUi(),
    val watched: ItemWatched? = null,
    val localAction: DetailPlayAction? = null,
    val restart: Boolean = false
) {
    val playAction: DetailPlayAction
        get() {
            val saved = watched?.snapshot?.state
            val action = localAction ?: playAction(saved?.completed, saved?.positionSeconds)
            if (restart && action == DetailPlayAction.Resume) return DetailPlayAction.Play
            return action
        }
}
