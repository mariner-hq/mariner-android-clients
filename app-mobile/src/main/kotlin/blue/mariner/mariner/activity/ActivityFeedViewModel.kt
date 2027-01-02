package blue.mariner.mariner.activity

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.MarinerError
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class ActivityFeedState(
    val rows: List<ActivityRow> = emptyList(),
    val nextPage: Long? = 0,
    val loading: Boolean = false,
    val failed: Boolean = false
)

@HiltViewModel
internal class ActivityFeedViewModel @Inject constructor(
    private val repository: ActivityFeedRepository
) : ViewModel() {
    // The destination owner is discarded on any sign-in generation change.
    private val viewer = repository.currentViewer()
    private val state = MutableStateFlow(ActivityFeedState())
    val uiState = state.asStateFlow()

    init {
        viewModelScope.launch {
            repository.viewers.collect {
                if (viewer != it) state.value = ActivityFeedState(nextPage = null)
            }
        }
        loadNext()
    }

    fun refresh() {
        if (state.value.loading) return
        state.value = ActivityFeedState()
        loadNext()
    }

    fun loadNext() {
        val previous = state.value
        val page = previous.nextPage ?: return
        if (previous.loading || viewer == null || viewer != repository.currentViewer()) return
        state.value = previous.copy(loading = true, failed = false)
        viewModelScope.launch {
            val result = try {
                val response = repository.load(viewer, page)
                val rows = (previous.rows + response.items.map(::activityRow)).distinctBy { it.id }
                val hasMore = response.items.isNotEmpty() &&
                    (page + 1) * ActivityFeedRepository.PAGE_SIZE < response.total
                ActivityFeedState(rows, (page + 1).takeIf { hasMore })
            } catch (_: MarinerError) {
                previous.copy(failed = true)
            }
            if (viewer == repository.currentViewer()) state.value = result
        }
    }
}
