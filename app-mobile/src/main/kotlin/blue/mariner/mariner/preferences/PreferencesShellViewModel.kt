package blue.mariner.mariner.preferences

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** Shell-scoped foreground gate for the app-wide preference repository. */
@HiltViewModel
class PreferencesShellViewModel @Inject constructor(private val store: PreferencesStore) :
    ViewModel() {
    fun onForeground() {
        store.onForeground()
    }

    fun onBackground() {
        store.onBackground()
    }
}
