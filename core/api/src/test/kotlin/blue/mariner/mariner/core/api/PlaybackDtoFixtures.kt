package blue.mariner.mariner.core.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

internal val playbackDtoFixtures = listOf(
    DtoFixture("PlaybackSnapshotsRequest", PlaybackSnapshotsRequest.serializer()) { decoded ->
        assertEquals(2, decoded.itemIds.size)
    },
    DtoFixture("PlaybackSnapshotItem", PlaybackSnapshotItem.serializer()) { decoded ->
        assertNull(decoded.snapshot)
    },
    DtoFixture("PlaybackSnapshotsResponse", PlaybackSnapshotsResponse.serializer()) { decoded ->
        assertEquals(1, decoded.version)
        assertNull(decoded.items.first().snapshot)
        assertNull(checkNotNull(decoded.items.last().snapshot).state)
    },
    DtoFixture("PlaybackSyncResponse", PlaybackSyncResponse.serializer()) { decoded ->
        assertEquals(1, decoded.version)
        assertTrue(decoded.transportReadOnly)
        assertEquals("current", decoded.outcome)
        assertNotNull(decoded.launchId)
        assertNull(decoded.state)
    },
    DtoFixture("PlaybackSyncRequest", PlaybackSyncRequest.serializer()) { decoded ->
        assertEquals("progress", decoded.intent)
        assertEquals(4L, decoded.baseRevision)
        assertNotNull(decoded.expectedViewer)
    },
    DtoFixture("MarkerDto", MarkerDto.serializer()) { decoded ->
        assertEquals("marker-1", decoded.id)
        assertEquals("intro", decoded.kind)
        assertEquals(5.0, decoded.startSeconds, 0.0)
        assertEquals(95.0, decoded.endSeconds ?: 0.0, 0.0)
        assertEquals("Opening", decoded.title)
        assertEquals("manual", decoded.source)
        assertEquals(0.9, decoded.confidence ?: 0.0, 0.0)
    },
    DtoFixture("MarkersResponse", MarkersResponse.serializer()) { decoded ->
        assertEquals("completed", decoded.analysisStatus)
        assertEquals(1, decoded.markers.size)
        assertEquals("marker-1", decoded.markers.single().id)
        assertEquals("intro", decoded.markers.single().kind)
        assertEquals("manual", decoded.markers.single().source)
    },
    DtoFixture("DownloadCodecResponse", DownloadCodecResponse.serializer()) { decoded ->
        assertEquals("h264", decoded.videoCodec)
        assertEquals("mp4", decoded.container)
        assertEquals("H.264", decoded.label)
        assertTrue(decoded.hardware)
    },
    DtoFixture("DownloadOptionsResponse", DownloadOptionsResponse.serializer()) { decoded ->
        assertEquals(1, decoded.tiers.size)
        assertEquals("720p", decoded.tiers.single().name)
        assertEquals(1, decoded.codecs.size)
        assertEquals("h264", decoded.codecs.single().videoCodec)
        assertTrue(decoded.hdrAvailable)
        val original = decoded.original
        assertNotNull(original)
        assertEquals("Sample.Movie.mkv", original?.filename)
        assertEquals(123_456_789L, original?.sizeBytes)
        assertEquals("video/x-matroska", original?.contentType)
        assertEquals("matroska", original?.container)
        assertEquals("hevc", original?.videoCodec)
        assertEquals("aac", original?.audioCodec)
        assertEquals(7200.0, original?.durationSeconds ?: 0.0, 0.0)
    },
    DtoFixture("DownloadOriginalResponse", DownloadOriginalResponse.serializer()) { decoded ->
        assertEquals("Sample.Movie.mkv", decoded.filename)
        assertEquals(123_456_789L, decoded.sizeBytes)
        assertEquals("video/x-matroska", decoded.contentType)
        assertEquals("matroska", decoded.container)
        assertEquals("hevc", decoded.videoCodec)
        assertEquals("aac", decoded.audioCodec)
        assertEquals(7200.0, decoded.durationSeconds ?: 0.0, 0.0)
    },
    DtoFixture("DownloadProgressResponse", DownloadProgressResponse.serializer()) { decoded ->
        assertEquals(120_000L, decoded.done)
        assertEquals(240_000L, decoded.total)
        assertEquals("bytes", decoded.unit)
        assertEquals(50.0, decoded.percent ?: 0.0, 0.0)
        assertEquals(240.5, decoded.rate ?: 0.0, 0.0)
    },
    DtoFixture("DownloadRequest", DownloadRequest.serializer()) { decoded ->
        assertEquals("1080p", decoded.tier)
        assertEquals("hevc", decoded.videoCodec)
        assertEquals("subtitle-1", decoded.subtitleTrackId)
        assertTrue(decoded.hdr)
    },
    DtoFixture("DownloadPage", DownloadPage.serializer()) { decoded ->
        assertEquals("download-1", decoded.items.single().id)
        assertEquals(0L, decoded.offset)
        assertEquals(1L, decoded.limit)
        assertTrue(decoded.hasMore)
    },
    DtoFixture("DownloadResponse", DownloadResponse.serializer()) { decoded ->
        assertEquals("download-1", decoded.id)
        assertEquals("user-1", decoded.userId)
        assertEquals("item-1", decoded.mediaItemId)
        assertEquals("Sample Movie", decoded.title)
        assertEquals("Pixel 9", decoded.deviceLabel)
        assertEquals("ready", decoded.status)
        assertEquals("job-1", decoded.jobId)
        assertNotNull(decoded.progress)
        assertEquals(120_000L, decoded.progress?.done)
        assertEquals("bytes", decoded.progress?.unit)
        assertNull(decoded.waitingReason)
        assertEquals("1080p", decoded.tierName)
        assertEquals("mp4", decoded.container)
        assertEquals("hevc", decoded.videoCodec)
        assertEquals("aac", decoded.audioCodec)
        assertEquals("subtitle-1", decoded.subtitleTrackId)
        assertTrue(decoded.hdr)
        assertEquals("hdr10", decoded.deliveredMode)
        assertEquals(14_800_000L, decoded.fileSize)
        assertEquals(15_000_000L, decoded.estimatedBytes)
        assertEquals(1_704_067_200L, decoded.createdAt)
        assertEquals(1_704_067_320L, decoded.readyAt)
        assertEquals(1_704_153_600L, decoded.expiresAt)
        assertNull(decoded.error)
    },
    DtoFixture("DownloadTierResponse", DownloadTierResponse.serializer()) { decoded ->
        assertEquals("720p", decoded.name)
        assertEquals(1280L, decoded.width)
        assertEquals(720L, decoded.height)
        assertEquals(2800L, decoded.videoBitrateKbps)
    },
    DtoFixture("TrickplayFrame", TrickplayFrame.serializer()) { decoded ->
        assertEquals(0.0, decoded.timestamp, 0.0)
        assertEquals(0L, decoded.x)
        assertEquals(0L, decoded.y)
    },
    DtoFixture("TrickplayManifestResponse", TrickplayManifestResponse.serializer()) { decoded ->
        assertEquals(
            "/api/v1/items/item-1/trickplay/sprite.jpg",
            decoded.spriteUrl
        )
        assertEquals(320L, decoded.thumbWidth)
        assertEquals(180L, decoded.thumbHeight)
        assertEquals(5L, decoded.tileColumns)
        assertEquals(2L, decoded.tileRows)
        assertEquals(10L, decoded.intervalSeconds)
        assertEquals(2L, decoded.frameCount)
        assertEquals(2, decoded.frames.size)
        assertEquals(0.0, decoded.frames[0].timestamp, 0.0)
        assertEquals(320L, decoded.frames[1].x)
        assertEquals(0L, decoded.frames[1].y)
    },
    DtoFixture("AudioTrackResponse", AudioTrackResponse.serializer()) { decoded ->
        assertEquals("Director", decoded.title)
        assertTrue(decoded.commentary)
        assertTrue(decoded.visualImpaired)
        assertTrue(decoded.isDefault)
        assertEquals(1L, decoded.trackIndex)
        assertEquals("aac", decoded.codec)
        assertEquals("eng", decoded.language)
        assertEquals(6L, decoded.channels)
    },
    DtoFixture("SubtitleCandidateResponse", SubtitleCandidateResponse.serializer()) { decoded ->
        assertEquals("opensubtitles", decoded.provider)
        assertEquals("file-1", decoded.providerFileId)
        assertEquals("eng", decoded.language)
        assertEquals("srt", decoded.format)
        assertEquals("English", decoded.title)
        assertEquals("Sample.Movie.2024.1080p", decoded.releaseName)
        assertFalse(decoded.hearingImpaired)
        assertFalse(decoded.forced)
        assertEquals(1200L, decoded.downloads)
        assertEquals(23.976, decoded.fps ?: 0.0, 0.0)
        assertEquals("uploader-1", decoded.uploader)
        assertEquals(2024L, decoded.year)
    },
    DtoFixture("SubtitleDownloadRequest", SubtitleDownloadRequest.serializer()) { decoded ->
        assertEquals("opensubtitles", decoded.provider)
        assertEquals("file-1", decoded.providerFileId)
        assertEquals("eng", decoded.language)
        assertEquals("English", decoded.title)
        assertEquals("Sample.Movie.2024.1080p", decoded.releaseName)
        assertFalse(decoded.forced)
        assertFalse(decoded.hearingImpaired)
    },
    DtoFixture("SubtitleResponse", SubtitleResponse.serializer()) { decoded ->
        assertEquals("subtitle-1", decoded.id)
        assertEquals("item-1", decoded.mediaItemId)
        assertEquals("eng", decoded.language)
        assertEquals("English", decoded.title)
        assertEquals("vtt", decoded.format)
        assertEquals("embedded", decoded.source)
        assertTrue(decoded.servable)
        assertFalse(decoded.burnable)
        assertFalse(decoded.forced)
        assertTrue(decoded.isDefault)
        assertFalse(decoded.hearingImpaired)
        assertEquals(2L, decoded.trackIndex)
        assertEquals(1_704_067_200L, decoded.createdAt)
        assertEquals(1_704_067_200L, decoded.updatedAt)
    },
    DtoFixture("SubtitleTrackResponse", SubtitleTrackResponse.serializer()) { decoded ->
        assertEquals(2L, decoded.trackIndex)
        assertEquals("vtt", decoded.format)
        assertEquals("eng", decoded.language)
        assertEquals("English", decoded.title)
        assertFalse(decoded.forced)
        assertTrue(decoded.isDefault)
        assertFalse(decoded.hearingImpaired)
    },
    DtoFixture("TechnicalInfoResponse", TechnicalInfoResponse.serializer()) { decoded ->
        assertEquals(1L, decoded.preferredAudioIndex)
        assertTrue(decoded.hlsAudioSelection)
        assertTrue(decoded.audioTracks.single().isDefault)
        assertEquals("ok", decoded.probeState)
        assertEquals(0L, decoded.probeAttempts)
        assertTrue(decoded.sourceHdr)
        assertTrue(decoded.highBitDepth)
        assertTrue(decoded.hdrOutputAvailable)
        assertEquals("hevc", decoded.hdrOutputCodec)
        assertNull(decoded.probeError)
        assertNotNull(decoded.summary)
        assertEquals(1, decoded.audioTracks.size)
        assertEquals(1, decoded.subtitleTracks.size)
        assertEquals("matroska", decoded.summary?.container)
    },
    DtoFixture("TechnicalSummaryResponse", TechnicalSummaryResponse.serializer()) { decoded ->
        assertEquals("matroska", decoded.container)
        assertEquals("hevc", decoded.videoCodec)
        assertEquals("Main 10", decoded.videoProfile)
        assertEquals("yuv420p10le", decoded.videoPixFmt)
        assertEquals("smpte2084", decoded.colorTransfer)
        assertEquals("bt2020", decoded.colorPrimaries)
        assertEquals("bt2020nc", decoded.colorSpace)
        assertEquals("tv", decoded.colorRange)
        assertEquals("1000,400", decoded.masteringDisplay)
        assertEquals(1000L, decoded.maxContentLightLevel)
        assertEquals(400L, decoded.maxFrameAverageLightLevel)
        assertEquals(8L, decoded.dolbyVisionProfile)
        assertEquals(6L, decoded.dolbyVisionLevel)
        assertEquals("aac", decoded.audioCodec)
        assertEquals(6L, decoded.audioChannels)
        assertEquals(48000L, decoded.audioSampleRate)
        assertEquals(3840L, decoded.resolutionWidth)
        assertEquals(2160L, decoded.resolutionHeight)
        assertEquals(23.976, decoded.videoFrameRate ?: 0.0, 0.0)
        assertEquals(7200.0, decoded.durationSeconds ?: 0.0, 0.0)
        assertEquals(1_704_067_200L, decoded.createdAt)
        assertEquals(1_704_067_200L, decoded.updatedAt)
    },
    DtoFixture("PlaybackStateResponse", PlaybackStateResponse.serializer()) { decoded ->
        assertEquals("item-1", decoded.mediaItemId)
        assertEquals(50.0, decoded.positionSeconds, 0.0)
        assertEquals(100.0, decoded.durationSeconds, 0.0)
        assertFalse(decoded.completed)
        assertEquals(1_704_067_200L, decoded.updatedAt)
    },
    DtoFixture("PlaybackUpdateRequest", PlaybackUpdateRequest.serializer()) { decoded ->
        assertEquals(50.0, decoded.positionSeconds, 0.0)
        assertEquals(100.0, decoded.durationSeconds, 0.0)
    },
    DtoFixture("HlsSessionResponse", HlsSessionResponse.serializer()) { decoded ->
        assertEquals("session-1", decoded.sessionId)
        assertEquals("/api/v1/hls/session-1/master.m3u8", decoded.masterPlaylistUrl)
        assertEquals(listOf("720p", "1080p"), decoded.activeTiers)
        assertEquals(7200.0, decoded.durationSeconds, 0.0)
        assertEquals(120.5, decoded.startSeconds, 0.0)
        assertEquals("sdr_tone_mapped", decoded.deliveredMode)
    }
)
