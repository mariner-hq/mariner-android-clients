package blue.mariner.mariner.core.session

import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.KeyStoreException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class EncryptedSessionPersistenceTest {
    private val session = Session(
        serverUrl = "https://media.example.com/mariner",
        sessionToken = "session-token",
        deviceToken = "device-token",
        userId = "user-1",
        username = "viewer",
        displayName = "Viewer",
        isAdmin = false,
        profileKind = "standard",
        profileId = "profile-1",
        avatarKey = "12-1",
        maxContentRating = "PG-13",
        themeId = "theme-2"
    )

    private val testJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun `writes encrypted bytes and round trips the session`() = runTest {
        withPersistence { persistence, preferences ->
            persistence.write(session)

            val stored = preferences.data.first()
                .asMap()
                .values
                .single() as String
            assertFalse(stored.contains("session-token"))
            assertEquals(session, persistence.read())
        }
    }

    @Test
    fun `clears corrupt encrypted records and returns null`() = runTest {
        withPersistence { persistence, preferences ->
            preferences.edit {
                it[SESSION_KEY] = "%%% not-valid-ciphertext %%%"
            }

            assertNull(persistence.read())
            assertNull(preferences.data.first()[SESSION_KEY])
        }
    }

    @Test
    fun `clear removes the persisted session`() = runTest {
        withPersistence { persistence, preferences ->
            persistence.write(session)
            persistence.clear()

            assertNull(persistence.read())
            assertNull(preferences.data.first()[SESSION_KEY])
        }
    }

    @Test
    fun `failed clear keeps pending marker and old session never restores`() = runTest {
        withFailingPersistence { persistence, dataStore ->
            persistence.write(session)
            dataStore.failOnUpdate = dataStore.updateCount + 2

            val clearError = runCatching { persistence.clear() }.exceptionOrNull()

            assertTrue(clearError is IOException)
            val afterFailure = dataStore.data.first()
            assertEquals(true, afterFailure[PENDING_CLEAR_KEY])
            assertNotNull(afterFailure[SESSION_KEY])

            assertNull(persistence.read())
            val afterRetry = dataStore.data.first()
            assertNull(afterRetry[PENDING_CLEAR_KEY])
            assertNull(afterRetry[SESSION_KEY])
        }
    }

    @Test
    fun `pending clear retries on read after a transient read-clear failure`() = runTest {
        withFailingPersistence { persistence, dataStore ->
            persistence.write(session)
            dataStore.failOnUpdate = dataStore.updateCount + 2
            assertTrue(runCatching { persistence.clear() }.isFailure)

            dataStore.failUpdates = true
            val readError = runCatching { persistence.read() }.exceptionOrNull()
            assertTrue(readError is IOException)
            assertEquals(true, dataStore.data.first()[PENDING_CLEAR_KEY])

            dataStore.failUpdates = false
            assertNull(persistence.read())
            val afterRetry = dataStore.data.first()
            assertNull(afterRetry[PENDING_CLEAR_KEY])
            assertNull(afterRetry[SESSION_KEY])
        }
    }

    @Test
    fun `clear still removes the session when writing the marker fails once`() = runTest {
        withFailingPersistence { persistence, dataStore ->
            persistence.write(session)
            dataStore.failOnUpdate = dataStore.updateCount + 1

            val clearError = runCatching { persistence.clear() }.exceptionOrNull()

            assertTrue(clearError is IOException)
            val afterClear = dataStore.data.first()
            assertNull(afterClear[SESSION_KEY])
            assertNull(afterClear[PENDING_CLEAR_KEY])
        }
    }

    @Test
    fun `successful write clears the pending clear marker`() = runTest {
        withFailingPersistence { persistence, dataStore ->
            persistence.write(session)
            dataStore.failOnUpdate = dataStore.updateCount + 2
            assertTrue(runCatching { persistence.clear() }.isFailure)
            assertEquals(true, dataStore.data.first()[PENDING_CLEAR_KEY])

            val replacement = session.copy(
                sessionToken = "replacement-token",
                deviceToken = "replacement-device",
                userId = "user-2",
                username = "other"
            )
            persistence.write(replacement)

            assertNull(dataStore.data.first()[PENDING_CLEAR_KEY])
            assertEquals(replacement, persistence.read())
        }
    }

    @Test
    fun `legacy stored sessions decode with additive identity defaults`() = runTest {
        withPersistence { persistence, preferences ->
            val legacy = """
                {
                  "serverUrl": "https://media.example.com/mariner",
                  "sessionToken": "legacy-token",
                  "deviceToken": "legacy-device",
                  "username": "viewer",
                  "isAdmin": false
                }
            """.trimIndent()
            val encrypted = FakeCipher().encrypt(legacy.encodeToByteArray())
            preferences.edit {
                it[SESSION_KEY] = Base64.encodeToString(encrypted, Base64.NO_WRAP)
            }

            val restored = persistence.read()

            assertEquals("https://media.example.com/mariner", restored?.serverUrl)
            assertEquals("legacy-token", restored?.sessionToken)
            assertEquals("legacy-device", restored?.deviceToken)
            assertEquals("", restored?.userId)
            assertEquals("viewer", restored?.username)
            assertNull(restored?.displayName)
            assertEquals("viewer", restored?.effectiveDisplayName)
            assertEquals("", restored?.profileKind)
            assertEquals("", restored?.profileId)
            assertNull(restored?.avatarKey)
            assertNull(restored?.maxContentRating)
            assertNull(restored?.themeId)
        }
    }

    @Test
    fun `cipher work runs off the caller thread by default`() = runTest {
        val callerThread = Thread.currentThread().name
        val cipherThreads = CopyOnWriteArrayList<String>()
        val cipher = RecordingCipher(
            onEncrypt = {
                cipherThreads += Thread.currentThread().name
                xorBytes(it)
            },
            onDecrypt = {
                cipherThreads += Thread.currentThread().name
                xorBytes(it)
            }
        )

        withPersistence(cipher = cipher) { persistence, _ ->
            persistence.write(session)
            assertEquals(session, persistence.read())
        }

        assertEquals(2, cipherThreads.size)
        assertTrue(
            "cipher work must not run on caller thread $callerThread: ${cipherThreads.toList()}",
            cipherThreads.none { it == callerThread }
        )
    }

    @Test
    fun `cipher and key work use the injected worker dispatcher`() = runTest {
        val key = SecretKeySpec(ByteArray(32) { (it * 7 + 3).toByte() }, "AES")
        val keyThreads = CopyOnWriteArrayList<String>()
        val cipherThreads = CopyOnWriteArrayList<String>()
        val aes = AesGcmSessionCipher {
            keyThreads += Thread.currentThread().name
            key
        }
        val cipher = RecordingCipher(
            onEncrypt = {
                cipherThreads += Thread.currentThread().name
                aes.encrypt(it)
            },
            onDecrypt = {
                cipherThreads += Thread.currentThread().name
                aes.decrypt(it)
            }
        )

        withWorkerDispatcher { worker ->
            withPersistence(cipher = cipher, workerDispatcher = worker) { persistence, _ ->
                persistence.write(session)
                assertEquals(session, persistence.read())
            }
        }

        assertEquals(listOf(WORKER_THREAD_NAME, WORKER_THREAD_NAME), cipherThreads.toList())
        assertEquals(listOf(WORKER_THREAD_NAME, WORKER_THREAD_NAME), keyThreads.toList())
    }

    @Test
    fun `worker dispatcher preserves write read and clear ordering`() = runTest {
        val cipher = RecordingCipher()
        val first = session.copy(sessionToken = "first-token", deviceToken = "first-device")
        val second = session.copy(sessionToken = "second-token", deviceToken = "second-device")

        withWorkerDispatcher { worker ->
            withPersistence(
                cipher = cipher,
                workerDispatcher = worker
            ) { persistence, preferences ->
                persistence.write(first)
                persistence.write(second)
                assertEquals(second, persistence.read())
                persistence.clear()
                assertTrue(preferences.data.first().asMap().isEmpty())
            }
        }

        assertEquals(listOf("encrypt", "encrypt", "decrypt"), cipher.calls.toList())
    }

    @Test
    fun `cipher failure on read clears the corrupt record`() = runTest {
        var failDecrypt = false
        val cipher = FakeCipher(
            onDecrypt = {
                if (failDecrypt) {
                    throw CorruptSessionCiphertextException(
                        IllegalStateException("authentication failed")
                    )
                }
                xorBytes(it)
            }
        )

        withPersistence(cipher = cipher) { persistence, preferences ->
            persistence.write(session)
            failDecrypt = true

            assertNull(persistence.read())
            assertNull(preferences.data.first()[SESSION_KEY])
        }
    }

    @Test
    fun `temporary keystore failure preserves record and retry restores session`() = runTest {
        val key = SecretKeySpec(ByteArray(32) { (it * 3 + 1).toByte() }, "AES")
        var keyError: Exception? = null
        val cipher = AesGcmSessionCipher {
            keyError?.let { throw it }
            key
        }

        withPersistence(cipher = cipher) { persistence, preferences ->
            persistence.write(session)
            val stored = preferences.data.first()[SESSION_KEY]
            assertNotNull(stored)
            keyError = KeyStoreException("keystore temporarily unavailable")

            val readError = runCatching { persistence.read() }.exceptionOrNull()

            assertTrue(readError is SessionCipherException)
            assertEquals(stored, preferences.data.first()[SESSION_KEY])
            assertNull(preferences.data.first()[PENDING_CLEAR_KEY])

            keyError = null
            assertEquals(session, persistence.read())
        }
    }

    @Test
    fun `invalid decrypted payload clears the corrupt record`() = runTest {
        withPersistence { persistence, preferences ->
            val encrypted = FakeCipher().encrypt("{not-json".encodeToByteArray())
            preferences.edit {
                it[SESSION_KEY] = Base64.encodeToString(encrypted, Base64.NO_WRAP)
            }

            assertNull(persistence.read())
            assertNull(preferences.data.first()[SESSION_KEY])
        }
    }

    @Test
    fun `cipher failure on write propagates without replacing stored session`() = runTest {
        var failEncrypt = false
        val cipher = FakeCipher(
            onEncrypt = {
                if (failEncrypt) {
                    throw SessionCipherException(IllegalStateException("cannot encrypt"))
                }
                xorBytes(it)
            }
        )

        withPersistence(cipher = cipher) { persistence, _ ->
            persistence.write(session)
            failEncrypt = true
            val replacement = session.copy(
                sessionToken = "replacement-token",
                deviceToken = "replacement-device"
            )

            val error = runCatching { persistence.write(replacement) }.exceptionOrNull()

            assertTrue(error is SessionCipherException)
            failEncrypt = false
            assertEquals(session, persistence.read())
        }
    }

    @Test
    fun `cancellation during worker encryption leaves stored session unchanged`() = runTest {
        val gate = Gate()
        val cipher = FakeCipher(
            onEncrypt = {
                gate.pass()
                xorBytes(it)
            }
        )

        withWorkerDispatcher { worker ->
            withPersistence(cipher = cipher, workerDispatcher = worker) { persistence, _ ->
                persistence.write(session)
                val replacement = session.copy(
                    sessionToken = "replacement-token",
                    deviceToken = "replacement-device"
                )
                val writer = cancelWhenBlocked(gate) { persistence.write(replacement) }

                assertTrue(writer.isCancelled)
                assertEquals(session, persistence.read())
            }
        }
    }

    @Test
    fun `cancellation during worker decryption keeps stored session readable`() = runTest {
        val gate = Gate()
        val cipher = FakeCipher(
            onDecrypt = {
                gate.pass()
                xorBytes(it)
            }
        )

        withWorkerDispatcher { worker ->
            withPersistence(cipher = cipher, workerDispatcher = worker) { persistence, _ ->
                persistence.write(session)
                val reader = cancelWhenBlocked(gate) { persistence.read() }

                assertTrue(reader.isCancelled)
                assertEquals(session, persistence.read())
            }
        }
    }

    @Test
    fun `successful write is not discarded when caller is cancelled after commit`() = runTest {
        withPreferences { preferences ->
            val dataStore = CancellingAfterCommitDataStore(preferences)
            withWorkerDispatcher { worker ->
                val persistence = EncryptedSessionPersistence(
                    dataStore,
                    FakeCipher(),
                    testJson,
                    worker
                )
                persistence.write(session)
                dataStore.cancelAfterUpdate = true
                val replacement = session.copy(
                    sessionToken = "replacement-token",
                    deviceToken = "replacement-device"
                )
                val outcome = CompletableDeferred<Result<Unit>>()
                val writer = launch(Dispatchers.Default) {
                    outcome.complete(runCatching { persistence.write(replacement) })
                }

                val result = withContext(Dispatchers.IO) {
                    withTimeout(5_000) { outcome.await() }
                }
                withContext(Dispatchers.IO) { withTimeout(5_000) { writer.join() } }

                assertTrue(
                    "write should complete successfully, but failed with " +
                        result.exceptionOrNull(),
                    result.isSuccess
                )
                assertEquals(replacement, persistence.read())
            }
        }
    }

    @Test
    fun `delayed corrupt decode preserves a replacement written meanwhile`() = runTest {
        val gate = Gate()
        var failDecode = true
        val cipher = FakeCipher(
            onDecrypt = {
                if (failDecode) {
                    gate.pass()
                    throw CorruptSessionCiphertextException(
                        IllegalStateException("corrupt record")
                    )
                }
                xorBytes(it)
            }
        )

        withPersistence(cipher = cipher) { persistence, preferences ->
            preferences.edit {
                it[SESSION_KEY] = Base64.encodeToString(
                    FakeCipher().encrypt("{corrupt".encodeToByteArray()),
                    Base64.NO_WRAP
                )
            }
            val replacement = session.copy(
                sessionToken = "replacement-token",
                deviceToken = "replacement-device"
            )
            gate.enabled = true
            val result = CompletableDeferred<Session?>()
            val reader = launch(Dispatchers.Default) { result.complete(persistence.read()) }
            try {
                gate.awaitStarted()
                persistence.write(replacement)
                failDecode = false
            } finally {
                gate.release()
            }
            withContext(Dispatchers.IO) { withTimeout(5_000) { reader.join() } }

            assertNull(result.await())
            assertEquals(replacement, persistence.read())
        }
    }

    @Test
    fun `stale pending clear read preserves a replacement written meanwhile`() = runTest {
        withPreferences { preferences ->
            val old = FakeCipher().encrypt("old-session".encodeToByteArray())
            preferences.edit {
                it[SESSION_KEY] = Base64.encodeToString(old, Base64.NO_WRAP)
                it[PENDING_CLEAR_KEY] = true
            }
            val dataStore = PausingUpdateDataStore(preferences)
            val persistence = EncryptedSessionPersistence(dataStore, FakeCipher())
            val replacement = session.copy(
                sessionToken = "replacement-token",
                deviceToken = "replacement-device"
            )
            dataStore.pauseNextUpdate = true
            val result = CompletableDeferred<Session?>()
            val reader = launch(Dispatchers.Default) { result.complete(persistence.read()) }
            try {
                dataStore.awaitPaused()
                persistence.write(replacement)
            } finally {
                dataStore.resume()
            }
            withContext(Dispatchers.IO) { withTimeout(5_000) { reader.join() } }

            assertNull(result.await())
            assertEquals(replacement, persistence.read())
        }
    }

    @Test
    fun `cancelled clear still removes session and next restore stays signed out`() = runTest {
        withPreferences { preferences ->
            val dataStore = PausingUpdateDataStore(preferences)
            val persistence = EncryptedSessionPersistence(dataStore, FakeCipher())
            persistence.write(session)
            dataStore.pauseNextUpdate = true
            val outcome = CompletableDeferred<Result<Unit>>()
            val clearer = launch(Dispatchers.Default) {
                outcome.complete(runCatching { persistence.clear() })
            }
            try {
                dataStore.awaitPaused()
                clearer.cancel()
            } finally {
                dataStore.resume()
            }
            withContext(Dispatchers.IO) { withTimeout(5_000) { clearer.join() } }

            assertTrue(outcome.await().exceptionOrNull() is CancellationException)
            assertTrue(preferences.data.first().asMap().isEmpty())
            val store = SessionStore(persistence, InMemoryServerAddressPreferences())
            store.restore()
            assertNull(store.session.value)
            assertNull(store.current())
            assertNull(store.authenticatedClient())
            assertNull(store.notice.value)
        }
    }

    private suspend fun withPersistence(
        cipher: SessionCipher = FakeCipher(),
        workerDispatcher: CoroutineDispatcher? = null,
        block: suspend (
            EncryptedSessionPersistence,
            DataStore<Preferences>
        ) -> Unit
    ) {
        withPreferences { preferences ->
            val persistence = if (workerDispatcher == null) {
                EncryptedSessionPersistence(preferences, cipher)
            } else {
                EncryptedSessionPersistence(preferences, cipher, testJson, workerDispatcher)
            }
            block(persistence, preferences)
        }
    }

    private suspend fun withPreferences(block: suspend (DataStore<Preferences>) -> Unit) {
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

    private suspend fun withWorkerDispatcher(block: suspend (CoroutineDispatcher) -> Unit) {
        val executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, WORKER_THREAD_NAME).apply { isDaemon = true }
        }
        val dispatcher = executor.asCoroutineDispatcher()
        try {
            block(dispatcher)
        } finally {
            dispatcher.close()
        }
    }

    private suspend fun withFailingPersistence(
        block: suspend (
            EncryptedSessionPersistence,
            FailingUpdateDataStore<Preferences>
        ) -> Unit
    ) {
        withPreferences { preferences ->
            val dataStore = FailingUpdateDataStore(preferences)
            block(EncryptedSessionPersistence(dataStore, FakeCipher()), dataStore)
        }
    }

    private suspend fun CoroutineScope.cancelWhenBlocked(
        gate: Gate,
        action: suspend () -> Unit
    ): Job {
        gate.enabled = true
        val job = launch(Dispatchers.Default) { action() }
        try {
            gate.awaitStarted()
        } finally {
            job.cancel()
            gate.release()
        }
        withContext(Dispatchers.IO) { withTimeout(5_000) { job.join() } }
        gate.enabled = false
        return job
    }

    private class Gate {
        private val started = CompletableDeferred<Unit>()
        private val release = CountDownLatch(1)

        @Volatile
        var enabled: Boolean = false

        fun pass() {
            if (enabled) {
                started.complete(Unit)
                check(release.await(5, TimeUnit.SECONDS))
            }
        }

        suspend fun awaitStarted() {
            withContext(Dispatchers.IO) { withTimeout(5_000) { started.await() } }
        }

        fun release() {
            release.countDown()
        }
    }

    private class CancellingAfterCommitDataStore<T>(private val delegate: DataStore<T>) :
        DataStore<T> {
        var cancelAfterUpdate: Boolean = false

        override val data: Flow<T>
            get() = delegate.data

        override suspend fun updateData(transform: suspend (T) -> T): T {
            val result = delegate.updateData(transform)
            if (cancelAfterUpdate) {
                currentCoroutineContext().job.cancel()
            }
            return result
        }
    }

    private class FailingUpdateDataStore<T>(private val delegate: DataStore<T>) : DataStore<T> {
        var updateCount: Int = 0
        var failOnUpdate: Int? = null
        var failUpdates: Boolean = false

        override val data: Flow<T>
            get() = delegate.data

        override suspend fun updateData(transform: suspend (T) -> T): T {
            updateCount += 1
            if (failUpdates || failOnUpdate == updateCount) {
                throw IOException("Simulated DataStore write failure")
            }
            return delegate.updateData(transform)
        }
    }

    private class PausingUpdateDataStore<T>(private val delegate: DataStore<T>) : DataStore<T> {
        private val started = CompletableDeferred<Unit>()
        private val release = CompletableDeferred<Unit>()

        @Volatile
        var pauseNextUpdate: Boolean = false

        override val data: Flow<T>
            get() = delegate.data

        override suspend fun updateData(transform: suspend (T) -> T): T {
            if (pauseNextUpdate) {
                pauseNextUpdate = false
                started.complete(Unit)
                release.await()
            }
            return delegate.updateData(transform)
        }

        suspend fun awaitPaused() {
            withContext(Dispatchers.IO) { withTimeout(5_000) { started.await() } }
        }

        fun resume() {
            release.complete(Unit)
        }
    }

    private class RecordingCipher(
        private val onEncrypt: (ByteArray) -> ByteArray = ::xorBytes,
        private val onDecrypt: (ByteArray) -> ByteArray = ::xorBytes
    ) : SessionCipher {
        val calls = CopyOnWriteArrayList<String>()

        override fun encrypt(plaintext: ByteArray): ByteArray {
            calls += "encrypt"
            return onEncrypt(plaintext)
        }

        override fun decrypt(ciphertext: ByteArray): ByteArray {
            calls += "decrypt"
            return onDecrypt(ciphertext)
        }
    }

    private class FakeCipher(
        private val onEncrypt: (ByteArray) -> ByteArray = ::xorBytes,
        private val onDecrypt: (ByteArray) -> ByteArray = ::xorBytes
    ) : SessionCipher {
        override fun encrypt(plaintext: ByteArray): ByteArray = onEncrypt(plaintext)

        override fun decrypt(ciphertext: ByteArray): ByteArray = onDecrypt(ciphertext)
    }

    private companion object {
        const val WORKER_THREAD_NAME = "session-cipher-worker"
        val SESSION_KEY = stringPreferencesKey("encrypted_session")
        val PENDING_CLEAR_KEY = booleanPreferencesKey("pending_session_clear")

        fun xorBytes(bytes: ByteArray): ByteArray =
            bytes.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
    }
}
