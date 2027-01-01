package blue.mariner.mariner.tv.discovery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.offsetPage
import blue.mariner.mariner.tv.browse.TvEntriesState
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.gateway.TvGateway
import blue.mariner.mariner.tv.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

internal sealed interface TvPersonDetailState {
    data object Loading : TvPersonDetailState
    data class Error(val message: String) : TvPersonDetailState
    data class Loaded(
        val person: TvPersonUi,
        val credits: TvEntriesState = TvEntriesState.Loading
    ) : TvPersonDetailState
}

@HiltViewModel
internal class TvPersonDetailViewModel @Inject constructor(
    private val gateway: TvGateway,
    session: SessionGateway,
    private val mapper: TvDiscoveryMapper,
    messages: TvErrorMessages
) : ViewModel() {
    private val loader = TvDetailLoader<TvPersonDetailState>(
        scope = viewModelScope,
        session = session,
        messages = messages,
        loading = TvPersonDetailState.Loading,
        error = TvPersonDetailState::Error,
        fetch = { id ->
            val person = gateway.person(id)
            if (person.id == id) {
                mapper.person(person)?.let { TvPersonDetailState.Loaded(it) }
            } else {
                null
            }
        },
        onLoaded = { credits() }
    )
    val uiState = loader.uiState

    fun load(id: String) = loader.load(id, failed = false)

    fun retry() {
        when (val state = uiState.value) {
            is TvPersonDetailState.Error -> loader.retry()
            is TvPersonDetailState.Loaded -> if (state.credits is TvEntriesState.Error) credits()
            TvPersonDetailState.Loading -> Unit
        }
    }

    fun loadMore() {
        val state = uiState.value as? TvPersonDetailState.Loaded ?: return
        val page = state.credits as? TvEntriesState.Loaded ?: return
        if (page.hasMore && !page.isLoadingMore) credits(page)
    }

    private fun credits(previous: TvEntriesState.Loaded? = null) {
        val state = uiState.value as? TvPersonDetailState.Loaded ?: return
        val offset = previous?.nextOffset ?: 0L
        loader.replace(
            pending = state.copy(
                credits = previous?.copy(isLoadingMore = true, loadMoreError = null)
                    ?: TvEntriesState.Loading
            ),
            failure = { message ->
                state.copy(
                    credits = previous?.copy(loadMoreError = message)
                        ?: TvEntriesState.Error(message)
                )
            },
            fetch = { id ->
                val page = gateway.personCredits(id, offset, 24L)
                val window = page.offsetPage(offset.toInt())
                val incoming = page.items.mapNotNull(mapper::libraryEntry)
                state.copy(
                    credits = TvEntriesState.Loaded(
                        entries = previous?.entries.orEmpty().appendDistinctEntries(incoming),
                        total = page.total,
                        nextOffset = window.nextOffset,
                        hasMore = window.hasMore &&
                            window.nextOffset > offset &&
                            window.nextOffset <= Int.MAX_VALUE
                    )
                )
            }
        )
    }
}
