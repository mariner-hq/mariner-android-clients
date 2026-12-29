package blue.mariner.mariner.core.session

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job

internal val SESSION_KEY = stringPreferencesKey("encrypted_session")
internal val PENDING_CLEAR_KEY = booleanPreferencesKey("pending_session_clear")

internal suspend fun withSessionDataStore(block: suspend (DataStore<Preferences>) -> Unit) {
    val directory = Files.createTempDirectory("mariner-session-test").toFile()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    try {
        val preferences = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(directory, "session.preferences_pb") }
        )
        block(preferences)
    } finally {
        scope.coroutineContext.job.cancelAndJoin()
        directory.deleteRecursively()
    }
}

internal class CancellingAfterCommitDataStore<T>(private val delegate: DataStore<T>) :
    DataStore<T> by delegate {
    var cancelAfterUpdate: Boolean = false

    override suspend fun updateData(transform: suspend (T) -> T): T {
        val result = delegate.updateData(transform)
        if (cancelAfterUpdate) {
            currentCoroutineContext().job.cancel()
        }
        return result
    }
}

internal class FailingUpdateDataStore<T>(private val delegate: DataStore<T>) :
    DataStore<T> by delegate {
    var updateCount: Int = 0
    var failOnUpdate: Int? = null
    var failUpdates: Boolean = false

    override suspend fun updateData(transform: suspend (T) -> T): T {
        updateCount += 1
        if (failUpdates || failOnUpdate == updateCount) {
            throw IOException("Simulated DataStore write failure")
        }
        return delegate.updateData(transform)
    }
}
