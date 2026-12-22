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
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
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
                it[stringPreferencesKey("encrypted_session")] = "not-valid-ciphertext"
            }

            assertNull(persistence.read())
            assertNull(preferences.data.first()[stringPreferencesKey("encrypted_session")])
        }
    }

    @Test
    fun `clear removes the persisted session`() = runTest {
        withPersistence { persistence, preferences ->
            persistence.write(session)
            persistence.clear()

            assertNull(persistence.read())
            assertNull(preferences.data.first()[stringPreferencesKey("encrypted_session")])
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
            assertNotNull(afterFailure[stringPreferencesKey("encrypted_session")])

            assertNull(persistence.read())
            val afterRetry = dataStore.data.first()
            assertNull(afterRetry[PENDING_CLEAR_KEY])
            assertNull(afterRetry[stringPreferencesKey("encrypted_session")])
            assertNull(persistence.read())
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
            assertNull(afterRetry[stringPreferencesKey("encrypted_session")])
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
            assertNull(afterClear[stringPreferencesKey("encrypted_session")])
            assertNull(afterClear[PENDING_CLEAR_KEY])
            assertNull(persistence.read())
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
                it[stringPreferencesKey("encrypted_session")] =
                    Base64.encodeToString(encrypted, Base64.NO_WRAP)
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
        val delegate = FakeCipher()
        val cipher = object : SessionCipher {
            override fun encrypt(plaintext: ByteArray): ByteArray {
                cipherThreads += Thread.currentThread().name
                return delegate.encrypt(plaintext)
            }

            override fun decrypt(ciphertext: ByteArray): ByteArray {
                cipherThreads += Thread.currentThread().name
                return delegate.decrypt(ciphertext)
            }
        }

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
    fun `cipher and lazy key work use the injected worker dispatcher`() = runTest {
        val callerThread = Thread.currentThread().name
        val key = SecretKeySpec(ByteArray(32) { (it * 7 + 3).toByte() }, "AES")
        val keyThreads = CopyOnWriteArrayList<String>()
        val cipherThreads = CopyOnWriteArrayList<String>()
        val aes = AesGcmSessionCipher {
            keyThreads += Thread.currentThread().name
            key
        }
        val cipher = object : SessionCipher {
            override fun encrypt(plaintext: ByteArray): ByteArray {
                cipherThreads += Thread.currentThread().name
                return aes.encrypt(plaintext)
            }

            override fun decrypt(ciphertext: ByteArray): ByteArray {
                cipherThreads += Thread.currentThread().name
                return aes.decrypt(ciphertext)
            }
        }

        withWorkerDispatcher { worker ->
            withPersistence(cipher = cipher, workerDispatcher = worker) { persistence, _ ->
                persistence.write(session)
                assertEquals(session, persistence.read())
            }
        }

        assertEquals(listOf(WORKER_THREAD_NAME, WORKER_THREAD_NAME), cipherThreads.toList())
        assertEquals(listOf(WORKER_THREAD_NAME, WORKER_THREAD_NAME), keyThreads.toList())
        assertTrue(callerThread != WORKER_THREAD_NAME)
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
                assertNull(persistence.read())
                assertTrue(preferences.data.first().asMap().isEmpty())
            }
        }

        assertEquals(listOf("encrypt", "encrypt", "decrypt"), cipher.calls.toList())
    }

    @Test
    fun `cipher failure on read clears the corrupt record`() = runTest {
        var failDecrypt = false
        val delegate = FakeCipher()
        val cipher = object : SessionCipher {
            override fun encrypt(plaintext: ByteArray): ByteArray = delegate.encrypt(plaintext)

            override fun decrypt(ciphertext: ByteArray): ByteArray {
                if (failDecrypt) {
                    throw SessionCipherException(IllegalStateException("cannot decrypt"))
                }
                return delegate.decrypt(ciphertext)
            }
        }

        withPersistence(cipher = cipher) { persistence, preferences ->
            persistence.write(session)
            failDecrypt = true

            assertNull(persistence.read())
            assertNull(preferences.data.first()[stringPreferencesKey("encrypted_session")])
        }
    }

    @Test
    fun `invalid decrypted payload clears the corrupt record`() = runTest {
        withPersistence { persistence, preferences ->
            val encrypted = FakeCipher().encrypt("{not-json".encodeToByteArray())
            preferences.edit {
                it[stringPreferencesKey("encrypted_session")] =
                    Base64.encodeToString(encrypted, Base64.NO_WRAP)
            }

            assertNull(persistence.read())
            assertNull(preferences.data.first()[stringPreferencesKey("encrypted_session")])
        }
    }

    @Test
    fun `cipher failure on write propagates without replacing stored session`() = runTest {
        var failEncrypt = false
        val delegate = FakeCipher()
        val cipher = object : SessionCipher {
            override fun encrypt(plaintext: ByteArray): ByteArray {
                if (failEncrypt) {
                    throw SessionCipherException(IllegalStateException("cannot encrypt"))
                }
                return delegate.encrypt(plaintext)
            }

            override fun decrypt(ciphertext: ByteArray): ByteArray = delegate.decrypt(ciphertext)
        }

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
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val blockEncrypt = AtomicBoolean(false)
        val delegate = FakeCipher()
        val cipher = object : SessionCipher {
            override fun encrypt(plaintext: ByteArray): ByteArray {
                if (blockEncrypt.get()) {
                    started.complete(Unit)
                    check(release.await(5, TimeUnit.SECONDS))
                }
                return delegate.encrypt(plaintext)
            }

            override fun decrypt(ciphertext: ByteArray): ByteArray = delegate.decrypt(ciphertext)
        }

        withWorkerDispatcher { worker ->
            withPersistence(cipher = cipher, workerDispatcher = worker) { persistence, _ ->
                persistence.write(session)
                val replacement = session.copy(
                    sessionToken = "replacement-token",
                    deviceToken = "replacement-device"
                )
                blockEncrypt.set(true)
                val writer = launch(Dispatchers.Default) { persistence.write(replacement) }
                try {
                    withContext(Dispatchers.IO) {
                        withTimeout(5_000) { started.await() }
                    }
                } finally {
                    writer.cancel()
                    release.countDown()
                }
                withContext(Dispatchers.IO) { withTimeout(5_000) { writer.join() } }
                blockEncrypt.set(false)

                assertTrue(writer.isCancelled)
                assertEquals(session, persistence.read())
            }
        }
    }

    @Test
    fun `cancellation during worker decryption keeps stored session readable`() = runTest {
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val blockDecrypt = AtomicBoolean(false)
        val delegate = FakeCipher()
        val cipher = object : SessionCipher {
            override fun encrypt(plaintext: ByteArray): ByteArray = delegate.encrypt(plaintext)

            override fun decrypt(ciphertext: ByteArray): ByteArray {
                if (blockDecrypt.get()) {
                    started.complete(Unit)
                    check(release.await(5, TimeUnit.SECONDS))
                }
                return delegate.decrypt(ciphertext)
            }
        }

        withWorkerDispatcher { worker ->
            withPersistence(cipher = cipher, workerDispatcher = worker) { persistence, _ ->
                persistence.write(session)
                blockDecrypt.set(true)
                val reader = launch(Dispatchers.Default) { persistence.read() }
                try {
                    withContext(Dispatchers.IO) {
                        withTimeout(5_000) { started.await() }
                    }
                } finally {
                    reader.cancel()
                    release.countDown()
                }
                withContext(Dispatchers.IO) { withTimeout(5_000) { reader.join() } }
                blockDecrypt.set(false)

                assertTrue(reader.isCancelled)
                assertEquals(session, persistence.read())
            }
        }
    }

    @Test
    fun `successful write is not discarded when caller is cancelled after commit`() = runTest {
        val directory = Files.createTempDirectory("mariner-session-cancel-commit").toFile()
        val file = File(directory, "session.preferences_pb")
        val preferences = PreferenceDataStoreFactory.create(produceFile = { file })
        val dataStore = CancellingAfterCommitDataStore(preferences)
        try {
            withWorkerDispatcher { worker ->
                val persistence = EncryptedSessionPersistence(
                    dataStore,
                    FakeCipher(),
                    workerDispatcher = worker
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
        } finally {
            directory.deleteRecursively()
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
        val directory = Files.createTempDirectory("mariner-session-test").toFile()
        val file = File(directory, "session.preferences_pb")
        val preferences = PreferenceDataStoreFactory.create(produceFile = { file })
        val persistence = if (workerDispatcher == null) {
            EncryptedSessionPersistence(preferences, cipher)
        } else {
            EncryptedSessionPersistence(
                preferences,
                cipher,
                workerDispatcher = workerDispatcher
            )
        }
        try {
            block(persistence, preferences)
        } finally {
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
        val directory = Files.createTempDirectory("mariner-session-fail-test").toFile()
        val file = File(directory, "session.preferences_pb")
        val preferences = PreferenceDataStoreFactory.create(produceFile = { file })
        val dataStore = FailingUpdateDataStore(preferences)
        try {
            block(EncryptedSessionPersistence(dataStore, FakeCipher()), dataStore)
        } finally {
            directory.deleteRecursively()
        }
    }

    private class CancellingAfterCommitDataStore<T>(private val delegate: DataStore<T>) :
        DataStore<T> {
        var cancelAfterUpdate: Boolean = false

        override val data: Flow<T>
            get() = delegate.data

        override suspend fun updateData(transform: suspend (t: T) -> T): T {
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

        override suspend fun updateData(transform: suspend (t: T) -> T): T {
            updateCount += 1
            if (failUpdates || failOnUpdate == updateCount) {
                throw IOException("Simulated DataStore write failure")
            }
            return delegate.updateData(transform)
        }
    }

    private companion object {
        const val WORKER_THREAD_NAME = "session-cipher-worker"
        val PENDING_CLEAR_KEY = booleanPreferencesKey("pending_session_clear")
    }

    private class RecordingCipher : SessionCipher {
        private val delegate = FakeCipher()
        val calls = CopyOnWriteArrayList<String>()

        override fun encrypt(plaintext: ByteArray): ByteArray {
            calls += "encrypt"
            return delegate.encrypt(plaintext)
        }

        override fun decrypt(ciphertext: ByteArray): ByteArray {
            calls += "decrypt"
            return delegate.decrypt(ciphertext)
        }
    }

    private class FakeCipher : SessionCipher {
        override fun encrypt(plaintext: ByteArray): ByteArray =
            plaintext.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()

        override fun decrypt(ciphertext: ByteArray): ByteArray {
            if (ciphertext.isEmpty()) throw SessionCipherException(IllegalArgumentException())
            return ciphertext.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
        }
    }
}
