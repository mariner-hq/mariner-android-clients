package blue.mariner.mariner.playback

import blue.mariner.mariner.core.api.ItemDetail
import blue.mariner.mariner.core.api.MarkerDto
import blue.mariner.mariner.core.api.MarkersResponse
import blue.mariner.mariner.core.api.SubtitleCandidateResponse
import blue.mariner.mariner.core.api.SubtitleResponse
import blue.mariner.mariner.core.api.TrickplayFrame
import blue.mariner.mariner.core.api.TrickplayManifestResponse
import blue.mariner.mariner.core.playback.PlaybackMarkerAnalysisState
import blue.mariner.mariner.core.playback.PlaybackMarkerKind
import blue.mariner.mariner.core.playback.PlaybackMarkerSource
import blue.mariner.mariner.core.playback.PlaybackNextUpItem
import blue.mariner.mariner.core.playback.toPlaybackMarkersResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackExtrasMappersTest {
    @Test
    fun `subtitle response maps every core playback field and drops blank ids`() {
        val mapped = SubtitleResponse(
            id = "sub-1",
            mediaItemId = "item-1",
            language = "eng",
            title = "English SDH",
            format = "vtt",
            source = "downloaded",
            servable = true,
            burnable = false,
            forced = true,
            isDefault = true,
            hearingImpaired = true,
            trackIndex = 3L,
            createdAt = 10L,
            updatedAt = 20L
        ).toPlaybackSubtitleTrack()

        assertNotNull(mapped)
        assertEquals("sub-1", mapped?.id)
        assertEquals("item-1", mapped?.mediaItemId)
        assertEquals("eng", mapped?.language)
        assertEquals("English SDH", mapped?.title)
        assertEquals("vtt", mapped?.format)
        assertEquals("downloaded", mapped?.source)
        assertTrue(mapped?.servable == true)
        assertFalse(mapped?.burnable == true)
        assertTrue(mapped?.forced == true)
        assertTrue(mapped?.isDefault == true)
        assertTrue(mapped?.hearingImpaired == true)
        assertEquals(3L, mapped?.trackIndex)
        assertNull(
            SubtitleResponse(
                id = " ",
                mediaItemId = "item-1",
                format = "vtt",
                source = "embedded",
                servable = true,
                forced = false,
                isDefault = false,
                hearingImpaired = false,
                createdAt = 0L,
                updatedAt = 0L
            ).toPlaybackSubtitleTrack()
        )
    }

    @Test
    fun `candidate maps to provider request fields without inventing values`() {
        val candidate = SubtitleCandidateResponse(
            provider = "opensubtitles",
            providerFileId = "file-1",
            language = "eng",
            format = "srt",
            title = "English",
            releaseName = "Movie.2024",
            hearingImpaired = true,
            forced = true,
            downloads = 12L,
            fps = 23.976,
            uploader = "uploader",
            year = 2024L
        ).toPlaybackSubtitleCandidate()

        assertNotNull(candidate)
        assertEquals("opensubtitles", candidate?.provider)
        assertEquals("file-1", candidate?.providerFileId)
        assertEquals(23.976, candidate?.fps ?: 0.0, 0.0)
        assertEquals("uploader", candidate?.uploader)
        val request = candidate?.toDownloadRequest()
        assertEquals("opensubtitles", request?.provider)
        assertEquals("file-1", request?.providerFileId)
        assertEquals("eng", request?.language)
        assertEquals("English", request?.title)
        assertEquals("Movie.2024", request?.releaseName)
        assertTrue(request?.hearingImpaired == true)
        assertTrue(request?.forced == true)
        assertNull(
            SubtitleCandidateResponse(
                provider = "",
                providerFileId = "file-1",
                hearingImpaired = false,
                forced = false
            ).toPlaybackSubtitleCandidate()
        )
    }

    @Test
    fun `markers map known kinds and sources dropping unknown malformed entries`() {
        val response = MarkersResponse(
            markers = listOf(
                MarkerDto("chapter-1", "chapter", 10.0, null, "One", "embedded", null),
                MarkerDto("intro-1", "intro", 5.0, 45.0, "Opening", "manual", 0.9),
                MarkerDto("credits-1", "credits", 90.0, 100.0, null, "detection", 0.5),
                MarkerDto("unknown-kind", "trailer", 1.0, null, null, "embedded", null),
                MarkerDto("unknown-source", "chapter", 2.0, null, null, "import", null),
                MarkerDto(" ", "chapter", 3.0, null, null, "embedded", null)
            ),
            analysisStatus = "pending"
        ).toPlaybackMarkersResponse()

        assertEquals(3, response.markers.size)
        assertEquals(PlaybackMarkerAnalysisState.Pending, response.analysisStatus)
        assertTrue(response.isAnalysisPending)
        assertEquals(
            listOf("intro-1", "credits-1", "chapter-1"),
            response.orderedMarkers.map { it.id }
        )
        assertEquals(PlaybackMarkerKind.Intro, response.markers[1].kind)
        assertEquals(PlaybackMarkerSource.Manual, response.markers[1].source)
        assertEquals(listOf("chapter-1"), response.chapters.map { it.id })
        assertEquals(
            "unknown",
            MarkersResponse(emptyList(), "unrecognized").toPlaybackMarkersResponse()
                .analysisStatus.wireValue
        )
    }

    @Test
    fun `trickplay manifest maps geometry frames and rejects invalid dimensions`() {
        val response = TrickplayManifestResponse(
            spriteUrl = "/api/v1/items/item-1/trickplay/sprite.jpg",
            thumbWidth = 160L,
            thumbHeight = 90L,
            tileColumns = 2L,
            tileRows = 2L,
            intervalSeconds = 10L,
            frameCount = 99L,
            frames = listOf(
                TrickplayFrame(0.0, 0L, 0L),
                TrickplayFrame(10.0, 160L, 0L),
                TrickplayFrame(20.0, -1L, 0L)
            )
        )
        val manifest = response.toPlaybackTrickplayManifest()
        val normalized = manifest.normalized()
        assertNotNull(normalized)
        assertEquals(4, normalized?.frameCount)
        assertEquals(3, normalized?.frames?.size)
        assertNull(manifest.normalized()?.resolve(Double.NaN))
        val bad = response.copy(thumbWidth = 0L).toPlaybackTrickplayManifest()
        assertNull(bad.normalized())
        val huge = response.copy(thumbWidth = Long.MAX_VALUE).toPlaybackTrickplayManifest()
        assertNull(huge.normalized())
    }

    @Test
    fun `next up item maps guarded detail fields including null and non null missing_since`() {
        val item = ItemDetail(
            id = "item-2",
            libraryId = "lib",
            title = "Next Episode",
            albumId = "album-1"
        ).toPlaybackNextUpItem()
        assertEquals(PlaybackNextUpItem("item-2", "Next Episode", "album-1", null), item)
        assertFalse(item.isPlayableCandidate)
        val missing = ItemDetail(
            id = "item-3",
            libraryId = "lib",
            title = "Missing Episode",
            missingSince = 1_720_000_000L
        ).toPlaybackNextUpItem()
        assertEquals(1_720_000_000L, missing.missingSince)
        assertFalse(missing.isPlayableCandidate)
        val playable = ItemDetail(id = "item-4", libraryId = "lib", title = null)
            .toPlaybackNextUpItem()
        assertTrue(playable.isPlayableCandidate)
        assertNull(playable.title)
        assertNull(playable.missingSince)
    }
}
