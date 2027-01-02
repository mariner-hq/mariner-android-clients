package blue.mariner.mariner.preferences

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import blue.mariner.mariner.core.offline.OfflineStoragePaths
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.playback.PlaybackProfile
import blue.mariner.mariner.core.session.SessionSignOutFence
import java.io.IOException
import kotlinx.coroutines.flow.first

private val Context.playbackProfileStore by preferencesDataStore(name = "playback_profile")

/** Last confirmed player settings for cold offline starts. Never supplies editable rows. */
class PlaybackProfileCache(context: Context) {
    private val store = context.applicationContext.playbackProfileStore
    private val owner = stringPreferencesKey("owner")
    private val save = intPreferencesKey(PlaybackProfile.SAVE)
    private val completion = intPreferencesKey(PlaybackProfile.COMPLETION)
    private val audio = stringPreferencesKey(PlaybackProfile.AUDIO)

    private fun SessionSignOutFence.key() = OfflineStoragePaths.hashedKey("$serverUrl\u0000$userId")

    suspend fun read(viewer: SessionSignOutFence): PlaybackProfile? {
        val saved = try {
            store.data.first()
        } catch (_: IOException) {
            return null
        }
        if (saved[owner] != viewer.key()) return null
        return PlaybackProfile(
            saved[save]?.takeIf { it in PlaybackProfile.SAVE_RANGE }
                ?: PlaybackProfile.DEFAULT_SAVE,
            saved[completion]?.takeIf { it in PlaybackProfile.COMPLETION_RANGE }
                ?: PlaybackProfile.DEFAULT_COMPLETION,
            PlaybackPreferences.sanitizeLanguageCode(saved[audio])
        )
    }

    suspend fun write(viewer: SessionSignOutFence, profile: PlaybackProfile): Boolean = try {
        store.edit {
            it[owner] = viewer.key()
            it[save] = profile.savePercent
            it[completion] = profile.completionPercent
            it[audio] = profile.preferredAudioLanguage
        }
        true
    } catch (_: IOException) {
        false
    }
}
