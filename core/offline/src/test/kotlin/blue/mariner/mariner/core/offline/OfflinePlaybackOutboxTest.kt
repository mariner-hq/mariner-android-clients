package blue.mariner.mariner.core.offline

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class OfflinePlaybackOutboxTest : OfflineRepositoryFixture() {
    private val outbox get() = repository.playbackOutbox

    private suspend fun publish(
        server: String = "s",
        account: String = "a"
    ): OfflinePlaybackWriter {
        publishReady(server, account, "i", "d", byteArrayOf(1))
        return requireNotNull(outbox.open(server, account, "i"))
    }

    @Test
    fun `accepted receipt corrects local completion only for the latest sample`() = runTest {
        val writer = requireNotNull(outbox.discover(publish(), 0, false))
        outbox.save(writer, 96.0, 100.0)
        val first = requireNotNull(outbox.freeze(writer))
        assertTrue(outbox.acknowledge(first, OfflineProgressResult.APPLIED, 1, false))
        assertFalse(requireNotNull(repository.readLocalResume("s", "a", "i")).completed)
        outbox.save(writer, 80.0, 100.0)
        val second = requireNotNull(outbox.freeze(writer))
        assertTrue(outbox.acknowledge(second, OfflineProgressResult.DUPLICATE, 2, true))
        assertTrue(requireNotNull(repository.readLocalResume("s", "a", "i")).completed)
    }

    @Test
    fun `restart retries exact progress and duplicate advances only the queued finish`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "offline-playback-restart.db"
        fun reopen() {
            database.close()
            database = OfflineDatabase.open(context, name)
            repository = OfflineDownloadRepository(database, fileStore, clock = { now })
        }
        context.deleteDatabase(name)
        try {
            reopen()
            val writer = requireNotNull(outbox.discover(publish(), 7, false))
            outbox.save(writer, 21.75, 120.5)
            val sent = requireNotNull(outbox.freeze(writer))
            assertEquals(7L, sent.baseRevision)
            assertEquals(21.75, sent.positionSeconds, 0.0)
            outbox.save(writer, 45.0, 120.5)
            outbox.save(writer, 120.5, 120.5, completed = true)
            reopen()
            assertEquals(listOf(writer), outbox.pending("s", "a"))
            assertNull(outbox.discover(writer, 8, false))
            assertEquals(sent, outbox.freeze(writer))
            assertFalse(outbox.acknowledge(sent, OfflineProgressResult.APPLIED, 9, false))
            assertTrue(outbox.acknowledge(sent, OfflineProgressResult.DUPLICATE, 8, false))
            val finish = requireNotNull(outbox.freeze(writer))
            assertNotEquals(sent.mutationId, finish.mutationId)
            assertEquals(8L, finish.baseRevision)
            assertEquals(120.5, finish.positionSeconds, 0.0)
            assertFalse(outbox.acknowledge(sent, OfflineProgressResult.DUPLICATE, 8, false))
            assertEquals(finish, outbox.freeze(writer))
            assertTrue(outbox.acknowledge(finish, OfflineProgressResult.APPLIED, 9, true))
            assertTrue(requireNotNull(repository.readLocalResume("s", "a", "i")).completed)
            outbox.save(writer, 15.0, 120.5)
            assertTrue(outbox.pending("s", "a").isEmpty())
        } finally {
            database.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun `unknown baseline accepts zero only and newer revision retires stale writer`() = runTest {
        val writer = publish()
        repository.saveLocalPlaybackState("s", "a", "i", 30.0, 100.0)
        assertEquals(listOf(writer), outbox.pending("s", "a"))
        assertNull(outbox.freeze(writer))
        val fresh = requireNotNull(outbox.discover(writer, 5, false))
        assertNotEquals(writer, fresh)
        assertNull(outbox.save(writer, 80.0, 100.0))
        assertNull(outbox.freeze(fresh))
        assertEquals(30.0, repository.readLocalResume("s", "a", "i")?.positionSeconds)
        outbox.save(fresh, 42.0, 100.0)
        assertNull(outbox.discover(fresh, 4, false))
        val newer = requireNotNull(outbox.discover(fresh, 6, false))
        assertNull(outbox.freeze(newer))
        assertNull(outbox.save(fresh, 99.0, 100.0))
        assertTrue(outbox.pending("s", "a").isEmpty())
    }

    @Test
    fun `below floor preserves base and conflict retires active and queued writes`() = runTest {
        val writer = publish()
        outbox.save(writer, 0.0, 100.0)
        assertEquals(writer, outbox.discover(writer, 0, false))
        val first = requireNotNull(outbox.freeze(writer))
        outbox.save(writer, 30.0, 100.0)
        assertTrue(outbox.acknowledge(first, OfflineProgressResult.BELOW_FLOOR, 0, false))
        val next = requireNotNull(outbox.freeze(writer))
        assertEquals(0L, next.baseRevision)
        outbox.save(writer, 100.0, 100.0)
        assertTrue(outbox.acknowledge(next, OfflineProgressResult.CONFLICT, 1, true))
        assertNull(outbox.save(writer, 70.0, 100.0))
        assertFalse(outbox.acknowledge(next, OfflineProgressResult.APPLIED, 1, false))
        assertTrue(outbox.pending("s", "a").isEmpty())
    }

    @Test
    fun `delete and purge invalidate even identical replacement copies and isolate viewers`() =
        runTest {
            val writer = publish()
            val other = publish(account = "b")
            val elsewhere = publish(server = "t")
            for (owner in listOf(writer, other, elsewhere)) {
                outbox.discover(owner, 0, false)
                outbox.save(owner, 35.0, 100.0)
            }
            val sent = requireNotNull(outbox.freeze(writer))
            assertTrue(repository.deleteDownload("s", "a", "i").deleted)
            assertNull(database.playbackHistory().find("s", "a", "i"))
            val replacement = publish()
            assertNull(outbox.save(writer, 50.0, 100.0))
            assertFalse(outbox.acknowledge(sent, OfflineProgressResult.APPLIED, 1, false))
            outbox.discover(replacement, 0, false)
            outbox.save(replacement, 90.0, 100.0)
            val active = requireNotNull(outbox.freeze(replacement))
            database.purgeRequests().upsert(OfflinePurgeEntity("s", "a", now))
            assertTrue(outbox.pending("s", "a").isEmpty())
            assertNull(outbox.freeze(replacement))
            assertNull(outbox.save(replacement, 100.0, 100.0))
            assertFalse(outbox.acknowledge(active, OfflineProgressResult.APPLIED, 1, false))
            assertTrue(repository.purgeAccount("s", "a").complete)
            assertNull(database.playbackHistory().find("s", "a", "i"))
            assertEquals(listOf(other), outbox.pending("s", "b"))
            assertEquals(listOf(elsewhere), outbox.pending("t", "a"))
        }

    @Test
    fun `failed queue write rolls back resume and finish survives a trailing pause`() = runTest {
        val writer = publish()
        outbox.discover(writer, 0, false)
        outbox.save(writer, 95.0, 100.0)
        val sqlite = database.openHelper.writableDatabase
        sqlite.execSQL(
            "CREATE TRIGGER reject_update BEFORE UPDATE ON offline_playback_history " +
                "BEGIN SELECT RAISE(ABORT, 'rejected'); END"
        )
        try {
            outbox.save(writer, 99.0, 100.0)
            fail("Expected the queue write to fail")
        } catch (_: SQLiteConstraintException) {
            assertEquals(95.0, repository.readLocalResume("s", "a", "i")?.positionSeconds)
        } finally {
            sqlite.execSQL("DROP TRIGGER reject_update")
        }
        outbox.save(writer, 10.0, 100.0)
        assertEquals(95.0, outbox.freeze(writer)?.positionSeconds)
    }

    @Test
    fun `invalid samples and missing files cannot schedule progress`() = runTest {
        val writer = publish()
        assertNull(outbox.save(writer, Double.NaN, 100.0))
        outbox.save(writer, 10.0, null)
        outbox.save(writer, 10.0, 31_536_001.0)
        assertTrue(outbox.pending("s", "a").isEmpty())
        val file = requireNotNull(repository.lookupLocalCopy("s", "a", "i")).file
        assertTrue(file.delete())
        assertNull(outbox.save(writer, 20.0, 100.0))
        assertTrue(outbox.pending("s", "a").isEmpty())
    }
}
