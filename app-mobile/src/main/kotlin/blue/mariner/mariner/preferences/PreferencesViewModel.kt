package blue.mariner.mariner.preferences

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive

/** Owns Preferences screen state and forwards intents to the shared store. */
@HiltViewModel
class PreferencesViewModel @Inject constructor(
    private val store: PreferencesStore,
    private val mapper: PreferencesUiMapper
) : ViewModel() {
    private val mutableState = MutableStateFlow(PreferencesUiState(loading = true))
    val uiState: StateFlow<PreferencesUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            store.state.collect { publish(it) }
        }
    }

    fun onVisible() {
        store.ensureLoaded()
    }

    fun retry() {
        store.refresh()
    }

    fun onLocaleChanged() {
        publish(store.state.value)
    }

    fun submitBoolean(key: String, value: Boolean) {
        store.submit(key, JsonPrimitive(value))
    }

    fun submitNumber(key: String, value: Long) {
        store.submit(key, JsonPrimitive(value))
    }

    fun submitString(key: String, value: String) {
        if (key == PreferenceKeys.INTERFACE_LANGUAGE && value.isBlank()) {
            store.reset(key)
        } else {
            store.submit(key, JsonPrimitive(value))
        }
    }

    fun reset(key: String) {
        store.reset(key)
    }

    private fun publish(state: PreferencesState) {
        mutableState.value = mapper.map(state)
    }
}
