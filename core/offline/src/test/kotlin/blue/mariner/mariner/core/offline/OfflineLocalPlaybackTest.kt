package blue.mariner.mariner.core.offline

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class OfflineLocalPlaybackTest : OfflineRepositoryFixture() {
    @Test
    fun `save read clear clamps completion and rejects invalid playback state`() = runTest {
        publishReady("server-a", "account-1", "item-1", "download-1", byteArrayOf(1, 2))
        publishReady("server-a", "account-2", "item-1", "download-2", byteArrayOf(3, 4))

        val saved = requireNotNull(
            repository.saveLocalPlaybackState(
                "server-a",
                "account-1",
                "item-1",
                positionSeconds = 12.5,
                durationSeconds = 100.0
            )
        )
        assertEquals(12.5, saved.positionSeconds, 0.0)
        assertEquals(100.0, saved.durationSeconds ?: 0.0, 0.0)
        assertFalse(saved.completed)
        assertEquals(now, saved.updatedAt)
        val read = repository.readLocalPlaybackState("server-a", "account-1", "item-1")
        assertEquals(saved, read)
        assertEquals(
            saved,
            repository.readLocalResume("server-a", "account-1", "item-1")
        )
        assertEquals(
            saved,
            repository.lookupLocalCopy("server-a", "account-1", "item-1")?.resume
        )
        assertNull(repository.readLocalPlaybackState("server-a", "account-2", "item-1"))
        assertNull(repository.readLocalPlaybackState("server-b", "account-1", "item-1"))
        repository.saveLocalPlaybackState(
            "server-a",
            "account-2",
            "item-1",
            positionSeconds = 4.0,
            durationSeconds = 10.0
        )
        assertEquals(1, repository.clearAccountPlaybackState("server-a", "account-1"))
        assertNull(repository.readLocalPlaybackState("server-a", "account-1", "item-1"))
        assertNotNull(repository.readLocalPlaybackState("server-a", "account-2", "item-1"))
        repository.saveLocalPlaybackState(
            "server-a",
            "account-1",
            "item-1",
            positionSeconds = 12.5,
            durationSeconds = 100.0
        )

        val clamped = requireNotNull(
            repository.saveLocalPlaybackState(
                "server-a",
                "account-1",
                "item-1",
                positionSeconds = 150.0,
                durationSeconds = 100.0
            )
        )
        assertEquals(100.0, clamped.positionSeconds, 0.0)
        assertTrue(clamped.completed)

        val belowThreshold = requireNotNull(
            repository.saveLocalPlaybackState(
                "server-a",
                "account-1",
                "item-1",
                positionSeconds = 94.0,
                durationSeconds = 100.0
            )
        )
        assertFalse(belowThreshold.completed)
        val atThreshold = requireNotNull(
            repository.saveLocalPlaybackState(
                "server-a",
                "account-1",
                "item-1",
                positionSeconds = 95.0,
                durationSeconds = 100.0
            )
        )
        assertTrue(atThreshold.completed)
        val explicitCompletion = requireNotNull(
            repository.saveLocalPlaybackState(
                "server-a",
                "account-1",
                "item-1",
                positionSeconds = 10.0,
                durationSeconds = 100.0,
                completed = true
            )
        )
        assertTrue(explicitCompletion.completed)

        assertNull(
            repository.saveLocalPlaybackState(
                "server-a",
                "account-1",
                "item-1",
                positionSeconds = Double.NaN,
                durationSeconds = 100.0
            )
        )
        assertNull(
            repository.saveLocalPlaybackState(
                "server-a",
                "account-1",
                "item-1",
                positionSeconds = Double.POSITIVE_INFINITY,
                durationSeconds = 100.0
            )
        )
        assertNull(
            repository.saveLocalPlaybackState(
                "server-a",
                "account-1",
                "item-1",
                positionSeconds = -1.0,
                durationSeconds = 100.0
            )
        )
        assertNull(
            repository.saveLocalPlaybackState(
                "server-a",
                "account-1",
                "item-1",
                positionSeconds = 5.0,
                durationSeconds = -10.0
            )
        )
        assertNull(
            repository.saveLocalPlaybackState(
                "server-a",
                "account-1",
                "item-1",
                positionSeconds = 5.0,
                durationSeconds = Double.NaN
            )
        )
        assertEquals(
            explicitCompletion,
            repository.readLocalPlaybackState("server-a", "account-1", "item-1")
        )

        val unknownDuration = requireNotNull(
            repository.saveLocalPlaybackState(
                "server-a",
                "account-1",
                "item-1",
                positionSeconds = 30.0,
                durationSeconds = null,
                completed = true
            )
        )
        assertNull(unknownDuration.durationSeconds)
        assertTrue(unknownDuration.completed)

        assertTrue(repository.clearLocalPlaybackState("server-a", "account-1", "item-1"))
        assertFalse(repository.clearLocalPlaybackState("server-a", "account-1", "item-1"))
        assertNull(repository.readLocalPlaybackState("server-a", "account-1", "item-1"))
        assertNull(
            repository.lookupLocalCopy("server-a", "account-1", "item-1")?.resume
        )
    }

    @Test
    fun `delete purge expiry and missing file cleanup remove resume state`() = runTest {
        publishReady("server-a", "account-1", "item-1", "download-1", byteArrayOf(1))
        repository.saveLocalPlaybackState("server-a", "account-1", "item-1", 20.0, 100.0)
        assertNotNull(repository.readLocalPlaybackState("server-a", "account-1", "item-1"))
        val deleted = repository.deleteDownload("server-a", "account-1", "item-1")
        assertTrue(deleted.deleted)
        assertNull(repository.readLocalPlaybackState("server-a", "account-1", "item-1"))
        assertNull(
            database.playbackState().find("server-a", "account-1", "item-1")
        )

        publishReady("server-a", "account-1", "item-2", "download-2", byteArrayOf(2))
        repository.saveLocalPlaybackState("server-a", "account-1", "item-2", 20.0, 100.0)
        assertTrue(repository.purgeAccount("server-a", "account-1").complete)
        assertNull(repository.readLocalPlaybackState("server-a", "account-1", "item-2"))
        assertNull(
            database.playbackState().find("server-a", "account-1", "item-2")
        )

        now = 100L
        publishReady(
            "server-a",
            "account-1",
            "item-3",
            "download-3",
            byteArrayOf(3),
            expiresAt = 500L
        )
        repository.saveLocalPlaybackState("server-a", "account-1", "item-3", 20.0, 100.0)
        now = 1_000L
        val restoredExpired = repository.restoreLocalCatalogue("server-a", "account-1")
        assertTrue(restoredExpired.ready.isEmpty())
        assertTrue(restoredExpired.removedItemIds.contains("item-3"))
        assertNull(repository.readLocalPlaybackState("server-a", "account-1", "item-3"))
        assertNull(
            database.playbackState().find("server-a", "account-1", "item-3")
        )

        publishReady("server-a", "account-1", "item-4", "download-4", byteArrayOf(4))
        repository.saveLocalPlaybackState("server-a", "account-1", "item-4", 20.0, 100.0)
        val missingFile = requireNotNull(
            repository.lookupLocalCopy("server-a", "account-1", "item-4")?.file
        )
        assertTrue(missingFile.delete())
        assertNull(repository.readLocalResume("server-a", "account-1", "item-4"))
        val restoredMissing = repository.restoreLocalCatalogue("server-a", "account-1")
        assertTrue(restoredMissing.ready.isEmpty())
        assertTrue(restoredMissing.removedItemIds.contains("item-4"))
        assertNull(repository.readLocalPlaybackState("server-a", "account-1", "item-4"))
        assertNull(
            database.playbackState().find("server-a", "account-1", "item-4")
        )
    }
}
