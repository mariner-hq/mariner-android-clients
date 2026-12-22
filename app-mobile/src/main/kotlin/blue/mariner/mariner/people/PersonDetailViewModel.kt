package blue.mariner.mariner.people

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PaginatedLibraryEntries
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.discovery.DiscoveryBreadthGateway
import blue.mariner.mariner.discovery.DiscoveryBreadthMapper
import blue.mariner.mariner.discovery.appendDistinctEntries
import blue.mariner.mariner.discovery.firstDistinctEntries
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.AccountIdentity
import blue.mariner.mariner.session.SessionGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Loads a person record and paginated credits independently with route-name resilience. */
@HiltViewModel
class PersonDetailViewModel @Inject constructor(
    private val breadthGateway: DiscoveryBreadthGateway,
    private val sessionGateway: SessionGateway,
    private val mapper: DiscoveryBreadthMapper,
    private val errorMessages: MarinerErrorMessages,
    @ApplicationContext private val context: Context
) : ViewModel() {
    private val mutableState = MutableStateFlow(PersonDetailUiState())
    val uiState: StateFlow<PersonDetailUiState> = mutableState.asStateFlow()

    private var observedAccount: AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)
    private var personGeneration: Long = 0L
    private var creditsGeneration: Long = 0L
    private var currentId: String? = null
    private var personJob: Job? = null
    private var creditsJob: Job? = null
    private var loadMoreJob: Job? = null
    private var unauthorizedHandled = false

    init {
        viewModelScope.launch {
            sessionGateway.session.collect { session ->
                val account = session?.let(AccountIdentity::from)
                if (account != observedAccount) {
                    observedAccount = account
                    resetForSessionChange()
                }
            }
        }
    }

    fun load(personId: String, name: String) {
        if (personId.isBlank()) return
        if (personId == currentId &&
            mutableState.value.presentation != PersonDetailPresentation.Failed
        ) {
            return
        }
        currentId = personId
        personGeneration += 1
        creditsGeneration += 1
        personJob?.cancel()
        creditsJob?.cancel()
        loadMoreJob?.cancel()
        loadMoreJob = null
        mutableState.value = PersonDetailUiState(
            personId = personId,
            routeName = name,
            person = PersonRecordState.Loading,
            credits = PersonCreditsState.Loading
        )
        startPerson(personId, personGeneration)
        startCredits(personId, creditsGeneration)
    }

    fun retryPerson() {
        val personId = currentId ?: return
        personGeneration += 1
        startPerson(personId, personGeneration)
    }

    fun retryCredits() {
        val personId = currentId ?: return
        creditsGeneration += 1
        creditsJob?.cancel()
        loadMoreJob?.cancel()
        loadMoreJob = null
        startCredits(personId, creditsGeneration)
    }

    fun loadMoreCredits() {
        val personId = currentId ?: return
        val loaded = mutableState.value.credits as? PersonCreditsState.Loaded ?: return
        if (!loaded.hasMore || loaded.isLoadingMore) return
        val operation = creditsGeneration
        val requestedOffset = loaded.nextOffset
        loadMoreJob?.cancel()
        mutableState.update { state ->
            val credits = state.credits as? PersonCreditsState.Loaded ?: return@update state
            state.copy(
                credits = credits.copy(isLoadingMore = true, loadMoreError = null)
            )
        }
        loadMoreJob = viewModelScope.launch {
            try {
                val page = breadthGateway.personCredits(
                    id = personId,
                    offset = requestedOffset.toLong(),
                    limit = PAGE_SIZE
                )
                if (operation != creditsGeneration) return@launch
                val current = mutableState.value.credits as? PersonCreditsState.Loaded
                    ?: return@launch
                val pageResult = pageState(page, requestedOffset)
                mutableState.update { state ->
                    val latest = state.credits as? PersonCreditsState.Loaded
                        ?: return@update state
                    state.copy(
                        credits = latest.copy(
                            entries = current.entries.appendDistinctEntries(
                                page.items.mapNotNull(mapper::libraryEntry)
                            ),
                            total = page.total,
                            nextOffset = pageResult.nextOffset,
                            hasMore = pageResult.hasMore,
                            isLoadingMore = false,
                            loadMoreError = null
                        )
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (operation != creditsGeneration) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorizedOnce()
                } else {
                    val latest = mutableState.value.credits as? PersonCreditsState.Loaded
                        ?: return@launch
                    mutableState.update { state ->
                        state.copy(
                            credits = latest.copy(
                                isLoadingMore = false,
                                loadMoreError = context.getString(
                                    R.string.people_detailCreditsLoadMoreFailed
                                )
                            )
                        )
                    }
                }
            }
        }
    }

    private fun startPerson(personId: String, operation: Long) {
        val account = currentAccount()
        personJob?.cancel()
        mutableState.update { state ->
            state.copy(person = PersonRecordState.Loading)
        }
        personJob = viewModelScope.launch {
            try {
                val person = breadthGateway.person(personId)
                if (!isCurrentPerson(operation, personId, account)) return@launch
                mutableState.update { state ->
                    state.copy(person = PersonRecordState.Loaded(mapper.person(person)))
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrentPerson(operation, personId, account)) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorizedOnce()
                    mutableState.update { it.copy(person = PersonRecordState.Loading) }
                } else {
                    mutableState.update { state ->
                        state.copy(
                            person = PersonRecordState.Error(
                                errorMessages.discoveryMessage(error)
                            )
                        )
                    }
                }
            }
        }
    }

    private fun startCredits(personId: String, operation: Long) {
        val account = currentAccount()
        creditsJob?.cancel()
        mutableState.update { state ->
            state.copy(credits = PersonCreditsState.Loading)
        }
        creditsJob = viewModelScope.launch {
            try {
                val page = breadthGateway.personCredits(
                    id = personId,
                    offset = 0L,
                    limit = PAGE_SIZE
                )
                if (!isCurrentCredits(operation, personId, account)) return@launch
                val pageResult = pageState(page, requestedOffset = 0)
                mutableState.update { state ->
                    state.copy(
                        credits = PersonCreditsState.Loaded(
                            entries = page.items.mapNotNull(mapper::libraryEntry)
                                .firstDistinctEntries(),
                            total = page.total,
                            nextOffset = pageResult.nextOffset,
                            hasMore = pageResult.hasMore
                        )
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (!isCurrentCredits(operation, personId, account)) return@launch
                if (error is MarinerError.Unauthorized) {
                    handleUnauthorizedOnce()
                    mutableState.update { it.copy(credits = PersonCreditsState.Loading) }
                } else {
                    mutableState.update { state ->
                        state.copy(
                            credits = PersonCreditsState.Error(
                                errorMessages.discoveryMessage(error)
                            )
                        )
                    }
                }
            }
        }
    }

    private fun pageState(page: PaginatedLibraryEntries, requestedOffset: Int): PageState {
        val returnedOffset = if (page.offset != 0L || requestedOffset == 0) {
            page.offset
        } else {
            requestedOffset.toLong()
        }
        val nextOffsetLong = returnedOffset + page.items.size.toLong()
        val nextOffset = nextOffsetLong.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        val hasMore = page.items.isNotEmpty() && nextOffsetLong < page.total
        return PageState(nextOffset = nextOffset, hasMore = hasMore)
    }

    private fun currentAccount(): AccountIdentity? =
        sessionGateway.session.value?.let(AccountIdentity::from)

    private fun isCurrentPerson(
        operation: Long,
        personId: String,
        account: AccountIdentity?
    ): Boolean = operation == personGeneration &&
        currentId == personId &&
        currentAccount() == account

    private fun isCurrentCredits(
        operation: Long,
        personId: String,
        account: AccountIdentity?
    ): Boolean = operation == creditsGeneration &&
        currentId == personId &&
        currentAccount() == account

    private fun resetForSessionChange() {
        personGeneration += 1
        creditsGeneration += 1
        personJob?.cancel()
        creditsJob?.cancel()
        loadMoreJob?.cancel()
        personJob = null
        creditsJob = null
        loadMoreJob = null
        currentId = null
        unauthorizedHandled = false
        mutableState.value = PersonDetailUiState()
    }

    private fun handleUnauthorizedOnce() {
        if (unauthorizedHandled) return
        unauthorizedHandled = true
        viewModelScope.launch {
            try {
                sessionGateway.handleUnauthorized()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: SessionStorageException) {
                // The session gateway has already exposed the expiry notice.
            }
        }
    }

    private data class PageState(val nextOffset: Int, val hasMore: Boolean)

    private companion object {
        const val PAGE_SIZE = 20L
    }
}
