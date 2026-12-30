package blue.mariner.mariner.offline

import blue.mariner.mariner.core.api.DownloadProgressResponse
import blue.mariner.mariner.core.api.DownloadResponse
import blue.mariner.mariner.core.offline.DownloadServerStatus
import blue.mariner.mariner.core.offline.OfflineStoragePaths
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OfflineDownloadMetadataMapperTest {
    @Test
    fun `maps verified server download fields preserving sizes progress expiry and codecs`() {
        val session = offlineTestSession(
            serverUrl = "https://media.example.com/mariner/",
            userId = "user-1"
        )
        val key = requireNotNull(OfflineAccountIdentity.from(session))
        val response = DownloadResponse(
            id = "download-1",
            userId = "user-1",
            mediaItemId = "item-1",
            title = "Sample Movie",
            deviceLabel = "Pixel 9",
            status = "preparing",
            jobId = "job-1",
            progress = DownloadProgressResponse(
                done = 120_000L,
                total = 240_000L,
                unit = "bytes",
                percent = 50.0,
                rate = 240.5
            ),
            waitingReason = "playback_active",
            tierName = "1080p",
            container = "mp4",
            videoCodec = "hevc",
            audioCodec = "aac",
            subtitleTrackId = "subtitle-1",
            hdr = true,
            deliveredMode = "hdr10",
            fileSize = 14_800_000L,
            estimatedBytes = 15_000_000L,
            createdAt = 1_704_067_200L,
            readyAt = 1_704_067_320L,
            expiresAt = 1_704_153_600L,
            error = "prepare_failed"
        )

        val metadata = OfflineDownloadMetadataMapper.map(response, key)

        assertEquals(
            OfflineStoragePaths.hashedKey("https://media.example.com/mariner"),
            metadata.serverKey
        )
        assertEquals(key.serverKey, metadata.serverKey)
        assertEquals("user-1", metadata.accountId)
        assertEquals("item-1", metadata.itemId)
        assertEquals("download-1", metadata.downloadId)
        assertEquals("Sample Movie", metadata.title)
        assertEquals("mp4", metadata.container)
        assertEquals("hevc", metadata.videoCodec)
        assertEquals("aac", metadata.audioCodec)
        assertEquals("1080p", metadata.tierName)
        assertEquals(DownloadServerStatus.PREPARING, metadata.serverStatus)
        assertEquals(15_000_000L, metadata.expectedSizeBytes)
        assertEquals(14_800_000L, metadata.finalSizeBytes)
        assertEquals(120_000L, metadata.progress.done)
        assertEquals(240_000L, metadata.progress.total)
        assertEquals(50.0, metadata.progress.percent ?: 0.0, 0.0)
        assertEquals(240.5, metadata.progress.rate ?: 0.0, 0.0)
        assertEquals("bytes", metadata.progress.unit)
        assertEquals("playback_active", metadata.waitingReason)
        assertEquals("prepare_failed", metadata.error)
        assertEquals(1_704_067_320L, metadata.readyAt)
        assertEquals(1_704_153_600_000L, metadata.expiresAt)
        assertEquals("Pixel 9", metadata.deviceLabel)
        assertEquals(1_704_067_200L, metadata.createdAt)
        assertEquals(true, metadata.hdr)
        assertEquals("hdr10", metadata.deliveredMode)
        assertEquals("subtitle-1", metadata.subtitleTrackId)
    }

    @Test
    fun `expiry preserves unlimited downloads and saturates out of range seconds`() {
        val key = requireNotNull(OfflineAccountIdentity.from(offlineTestSession()))
        fun mapped(seconds: Long?): Long? {
            val response = downloadResponse("download", "item", expiresAt = seconds)
            return OfflineDownloadMetadataMapper.map(response, key).expiresAt
        }

        assertNull(mapped(null))
        assertNull(mapped(Long.MAX_VALUE))
        assertEquals(Long.MAX_VALUE, mapped(Long.MAX_VALUE - 1))
        assertEquals(Long.MIN_VALUE, mapped(Long.MIN_VALUE))
        assertEquals(0L, mapped(0L))
    }

    @Test
    fun `missing progress file size and status fall back safely`() {
        val key = requireNotNull(OfflineAccountIdentity.from(offlineTestSession()))
        val response = downloadResponse(
            id = "download-2",
            mediaItemId = "item-2",
            status = "unknown_state",
            estimatedBytes = 42,
            fileSize = null
        )

        val metadata = OfflineDownloadMetadataMapper.map(response, key)

        assertEquals(DownloadServerStatus.QUEUED, metadata.serverStatus)
        assertEquals(0L, metadata.finalSizeBytes)
        assertEquals(42L, metadata.expectedSizeBytes)
        assertEquals(0L, metadata.progress.done)
        assertNull(metadata.progress.total)
        assertNull(metadata.error)
        assertEquals(false, metadata.hdr)
        assertEquals("sdr", metadata.deliveredMode)
        assertNull(metadata.subtitleTrackId)
    }
}
