package blue.mariner.mariner.core.api

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContractDtoDecodingTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `every DTO fixture decodes into its Kotlin model`() {
        val manifest = ContractFixtures.manifest
        val fixtures = ContractFixtures.payloads
        val dtos = manifest.getValue("dtos").jsonObject
        assertEquals(dtos.keys, fixtures.keys)
        assertEquals(dtos.keys, dtoFixtures.keys)

        dtos.keys.forEach { name ->
            val fixtureObject = fixtures.getValue(name).jsonObject
            val fields = dtos.getValue(name).jsonObject.getValue("fields")
                .jsonArray
                .map { it.jsonPrimitive.content }
                .toSet()
            assertEquals("$name fixture fields", fields, fixtureObject.keys)
            dtoFixtures.getValue(name).decodeAndVerify(fixtureObject)
        }
    }

    @Test
    fun `LibraryEntry decodes movie music and tv variants`() {
        val fixtures = ContractFixtures.payloads
        val mediaItem = fixtures.getValue("MediaItem").toString()
        val show = fixtures.getValue("Show").toString()

        val movie = MarinerJson.decodeFromString<LibraryEntry>(
            """{"kind":"movie","item":$mediaItem}"""
        )
        assertEquals("movie", movie.kind)
        assertNotNull(movie.item)
        assertNull(movie.show)
        assertNull(movie.episodeCount)

        val music = MarinerJson.decodeFromString<LibraryEntry>(
            """{"kind":"music","item":$mediaItem}"""
        )
        assertEquals("music", music.kind)
        assertNotNull(music.item)
        assertNull(music.episodeCount)

        val tv = MarinerJson.decodeFromString<LibraryEntry>(
            """{"kind":"tv","show":$show,"episode_count":12}"""
        )
        assertEquals("tv", tv.kind)
        assertNotNull(tv.show)
        assertNull(tv.item)
        assertEquals(12, tv.episodeCount)
    }

    @Test
    fun `pre 0_4_0 technical info and hls payloads decode with additive defaults`() {
        val legacyInfo = MarinerJson.decodeFromString<TechnicalInfoResponse>(
            """{"probe_state":"pending"}"""
        )
        assertNull(legacyInfo.summary)
        assertNull(legacyInfo.preferredAudioIndex)
        assertFalse(legacyInfo.hlsAudioSelection)
        val track = MarinerJson.decodeFromString<AudioTrackResponse>("""{"track_index":1}""")
        assertNull(track.title)
        assertFalse(track.isDefault)
        assertFalse(track.commentary)
        assertFalse(track.visualImpaired)
        assertEquals("pending", legacyInfo.probeState)
        assertFalse(legacyInfo.sourceHdr)
        assertFalse(legacyInfo.highBitDepth)
        assertFalse(legacyInfo.hdrOutputAvailable)
        assertNull(legacyInfo.hdrOutputCodec)
        assertNull(legacyInfo.probeError)
        assertEquals(0L, legacyInfo.probeAttempts)
        assertTrue(legacyInfo.audioTracks.isEmpty())
        assertTrue(legacyInfo.subtitleTracks.isEmpty())

        val legacyOk = MarinerJson.decodeFromString<TechnicalInfoResponse>(
            """{"probe_state":"ok","summary":{"container":"matroska",""" +
                """"created_at":1,"updated_at":2}}"""
        )
        assertEquals("matroska", legacyOk.summary?.container)
        assertEquals(1L, legacyOk.summary?.createdAt)
        assertEquals(2L, legacyOk.summary?.updatedAt)
        assertEquals(0L, legacyOk.probeAttempts)
        assertFalse(legacyOk.sourceHdr)

        val legacyHls = MarinerJson.decodeFromString<HlsSessionResponse>(
            """{"session_id":"session-1","master_playlist_url":""" +
                """"/api/v1/hls/session-1/master.m3u8","duration_seconds":7200.0,""" +
                """"start_seconds":0.0}"""
        )
        assertEquals("session-1", legacyHls.sessionId)
        assertEquals(
            "/api/v1/hls/session-1/master.m3u8",
            legacyHls.masterPlaylistUrl
        )
        assertEquals(7200.0, legacyHls.durationSeconds, 0.0)
        assertTrue(legacyHls.activeTiers.isEmpty())
        assertNull(legacyHls.deliveredMode)
    }

    @Test
    fun `pre 0_4_0 download payloads decode with additive defaults`() {
        val legacyDownload = MarinerJson.decodeFromString<DownloadResponse>(
            """{"id":"download-1","user_id":"user-1","media_item_id":"item-1",""" +
                """"title":"Sample Movie","status":"ready","tier_name":"720p",""" +
                """"container":"mp4","video_codec":"h264","audio_codec":"aac",""" +
                """"estimated_bytes":1000,"created_at":1704067200}"""
        )
        assertEquals("download-1", legacyDownload.id)
        assertEquals("ready", legacyDownload.status)
        assertFalse(legacyDownload.hdr)
        assertEquals("sdr", legacyDownload.deliveredMode)
        assertNull(legacyDownload.deviceLabel)
        assertNull(legacyDownload.jobId)
        assertNull(legacyDownload.progress)
        assertNull(legacyDownload.waitingReason)
        assertNull(legacyDownload.subtitleTrackId)
        assertNull(legacyDownload.fileSize)
        assertNull(legacyDownload.readyAt)
        assertNull(legacyDownload.expiresAt)
        assertNull(legacyDownload.error)

        val legacyOptions = MarinerJson.decodeFromString<DownloadOptionsResponse>(
            """{"tiers":[],"codecs":[]}"""
        )
        assertTrue(legacyOptions.tiers.isEmpty())
        assertTrue(legacyOptions.codecs.isEmpty())
        assertNull(legacyOptions.original)
        assertFalse(legacyOptions.hdrAvailable)

        val legacyRequest = MarinerJson.decodeFromString<DownloadRequest>("{}")
        assertNull(legacyRequest.tier)
        assertNull(legacyRequest.videoCodec)
        assertNull(legacyRequest.subtitleTrackId)
        assertFalse(legacyRequest.hdr)
    }

    @Test
    fun `pre 0_4_0 subtitle payloads decode with additive defaults`() {
        val legacy = MarinerJson.decodeFromString<SubtitleResponse>(
            """{"id":"subtitle-1","media_item_id":"item-1","format":"srt",""" +
                """"source":"external","servable":true,"forced":false,""" +
                """"is_default":false,"hearing_impaired":false,""" +
                """"created_at":1704067200,"updated_at":1704067200}"""
        )
        assertEquals("subtitle-1", legacy.id)
        assertEquals("item-1", legacy.mediaItemId)
        assertEquals("srt", legacy.format)
        assertEquals("external", legacy.source)
        assertTrue(legacy.servable)
        assertFalse(legacy.burnable)
        assertFalse(legacy.forced)
        assertFalse(legacy.isDefault)
        assertFalse(legacy.hearingImpaired)
        assertNull(legacy.language)
        assertNull(legacy.title)
        assertNull(legacy.trackIndex)
        assertEquals(1_704_067_200L, legacy.createdAt)
        assertEquals(1_704_067_200L, legacy.updatedAt)

        val request = MarinerJson.decodeFromString<SubtitleDownloadRequest>(
            """{"provider":"opensubtitles","provider_file_id":"file-1"}"""
        )
        assertNull(request.language)
        assertNull(request.title)
        assertNull(request.releaseName)
        assertFalse(request.forced)
        assertFalse(request.hearingImpaired)
    }

    @Test
    fun `party and stream payloads decode with additive defaults`() {
        val summary = MarinerJson.decodeFromString<PartySummaryResponse>(
            """{"id":"party-1","item_id":"item-1","item_title":"Sample Movie",""" +
                """"poster_url":"/api/v1/items/item-1/images/poster","state":"lobby",""" +
                """"seat_count":1,"created_by_name":"Alex"}"""
        )
        assertNull(summary.createdByAvatarKey)

        val detail = MarinerJson.decodeFromString<PartyDetailResponse>(
            """{"id":"party-1","item_id":"item-1","item_title":"Sample Movie",""" +
                """"poster_url":"/api/v1/items/item-1/images/poster","state":"lobby",""" +
                """"created_by":{"user_id":"user-1","display_name":"Alex"},"seats":[],""" +
                """"duration_seconds":0.0,"recent_chat":[]}"""
        )
        assertNull(detail.transport)
        assertNull(detail.createdBy.avatarKey)

        val seat = MarinerJson.decodeFromString<PartySeatDto>(
            """{"user_id":"user-1","display_name":"Alex","ready":false,"connected":false}"""
        )
        assertNull(seat.avatarKey)

        val chat = MarinerJson.decodeFromString<PartyChatMessageDto>(
            """{"id":0,"kind":"reaction","user_id":"user-1","display_name":"Alex",""" +
                """"body":"fire"}"""
        )
        assertEquals(0L, chat.id)
        assertNull(chat.avatarKey)

        val session = MarinerJson.decodeFromString<PartySessionDto>(
            """{"session_id":"session-1","session_start_seconds":0.0,"tier_names":[]}"""
        )
        assertNull(session.subtitleTrackId)

        val transport = MarinerJson.decodeFromString<PartyTransportDto>(
            """{"playing":false,"position_seconds":0.0}"""
        )
        assertNull(transport.pausedBy)
        assertNull(transport.session)

        val updated = MarinerJson.decodeFromString<PartyUpdatedEvent>(
            """{"event":"party.updated","state":"lobby","seats":[]}"""
        )
        assertNull(updated.transport)

        val transportEvent = MarinerJson.decodeFromString<PartyTransportEvent>(
            """{"event":"party.transport"}"""
        )
        assertNull(transportEvent.transport)

        val live = MarinerJson.decodeFromString<PartyLiveEvent>(
            """{"event":"party.live"}"""
        )
        assertNull(live.transport)

        val control = MarinerJson.decodeFromString<ControlAction>("""{"action":"play"}""")
        assertNull(control.position)
        assertNull(control.trackId)
        assertEquals("seek", ControlAction.seek(12.0).action)
        assertNull(ControlAction.setSubtitle(null).trackId)
    }

    @Test
    fun `item detail decodes missing_since null non-null and absent`() {
        val available = MarinerJson.decodeFromString<ItemDetail>(
            """{"id":"item-1","library_id":"library-1","missing_since":null}"""
        )
        assertNull(available.missingSince)

        val missing = MarinerJson.decodeFromString<ItemDetail>(
            """{"id":"item-2","library_id":"library-1","missing_since":1704067500}"""
        )
        assertEquals(1_704_067_500L, missing.missingSince)

        val legacy = MarinerJson.decodeFromString<ItemDetail>(
            """{"id":"item-3","library_id":"library-1"}"""
        )
        assertNull(legacy.missingSince)
        assertNull(legacy.watched)
    }

    @Test
    fun `trickplay manifests decode frames tolerantly and zero frames`() {
        val manifest = MarinerJson.decodeFromString<TrickplayManifestResponse>(
            """{"sprite_url":"/api/v1/items/item-1/trickplay/sprite.jpg",""" +
                """"thumb_width":320,"thumb_height":180,"tile_columns":5,""" +
                """"tile_rows":2,"interval_seconds":10,"frame_count":4,"frames":[""" +
                """{"t":0.0,"x":0,"y":0},"not-an-object",{"t":"bad","x":1,"y":2},""" +
                """{"t":10.0,"x":"320","y":0},{"t":20.0,"x":640},""" +
                """{"t":30,"x":960,"y":0,"extra":"ignored"}]}"""
        )
        assertEquals(4L, manifest.frameCount)
        assertEquals(2, manifest.frames.size)
        assertEquals(0.0, manifest.frames[0].timestamp, 0.0)
        assertEquals(0L, manifest.frames[0].x)
        assertEquals(0L, manifest.frames[0].y)
        assertEquals(30.0, manifest.frames[1].timestamp, 0.0)
        assertEquals(960L, manifest.frames[1].x)
        assertEquals(0L, manifest.frames[1].y)

        val empty = MarinerJson.decodeFromString<TrickplayManifestResponse>(
            """{"sprite_url":"/api/v1/items/item-1/trickplay/sprite.jpg",""" +
                """"thumb_width":320,"thumb_height":180,"tile_columns":5,""" +
                """"tile_rows":2,"interval_seconds":10,"frame_count":0,"frames":[]}"""
        )
        assertEquals(0L, empty.frameCount)
        assertTrue(empty.frames.isEmpty())

        val absent = MarinerJson.decodeFromString<TrickplayManifestResponse>(
            """{"sprite_url":"/api/v1/items/item-1/trickplay/sprite.jpg",""" +
                """"thumb_width":320,"thumb_height":180,"tile_columns":5,""" +
                """"tile_rows":2,"interval_seconds":10,"frame_count":0}"""
        )
        assertEquals(0L, absent.frameCount)
        assertTrue(absent.frames.isEmpty())

        val wrongShape = MarinerJson.decodeFromString<TrickplayManifestResponse>(
            """{"sprite_url":"/api/v1/items/item-1/trickplay/sprite.jpg",""" +
                """"thumb_width":320,"thumb_height":180,"tile_columns":5,""" +
                """"tile_rows":2,"interval_seconds":10,"frame_count":2,""" +
                """"frames":{"t":0.0,"x":0,"y":0}}"""
        )
        assertTrue(wrongShape.frames.isEmpty())

        val nullFrames = MarinerJson.decodeFromString<TrickplayManifestResponse>(
            """{"sprite_url":"/api/v1/items/item-1/trickplay/sprite.jpg",""" +
                """"thumb_width":320,"thumb_height":180,"tile_columns":5,""" +
                """"tile_rows":2,"interval_seconds":10,"frame_count":0,"frames":null}"""
        )
        assertTrue(nullFrames.frames.isEmpty())
    }

    @Test
    fun `raw filter trees round-trip through browse and smart playlist DTOs`() {
        val filterJson = """{"kind":"group","conjunction":"or","children":[""" +
            """{"kind":"clause","field":"title","operator":"contains",""" +
            """"value":{"type":"text","value":"star"}},{"kind":"clause","field":"rating",""" +
            """"operator":"gte","value":{"type":"float","value":7.5}}]}"""
        val filter = json.parseToJsonElement(filterJson)
        val browse = BrowseRequest(
            scope = BrowseScope(kind = "favorites"),
            filter = filter,
            sorts = listOf("rating_desc")
        )
        val encodedBrowse = MarinerJson.encodeToString(BrowseRequest.serializer(), browse)
        val browseBody = json.parseToJsonElement(encodedBrowse).jsonObject
        assertEquals(filter, browseBody.getValue("filter"))

        val request = SmartPlaylistRequest(
            name = "High rated",
            rules = filter,
            sorts = listOf("rating_desc", "title_asc")
        )
        val encodedRequest = MarinerJson.encodeToString(SmartPlaylistRequest.serializer(), request)
        val requestBody = json.parseToJsonElement(encodedRequest).jsonObject
        assertEquals(filter, requestBody.getValue("rules"))
        assertEquals(
            listOf("rating_desc", "title_asc"),
            requestBody.getValue("sorts").jsonArray.map { it.jsonPrimitive.content }
        )

        val omitted = SmartPlaylistRequest(name = "Everything")
        val omittedBody = json.parseToJsonElement(
            MarinerJson.encodeToString(SmartPlaylistRequest.serializer(), omitted)
        ).jsonObject
        assertEquals(setOf("name"), omittedBody.keys)

        val response = MarinerJson.decodeFromString<SmartPlaylistResponse>(
            """{"id":"playlist-1","name":"Everything","rules":$filterJson,""" +
                """"sorts":null,"created_at":1,"updated_at":2}"""
        )
        assertEquals(filter, response.rules)
        assertNull(response.sorts)

        val matchAll = MarinerJson.decodeFromString<SmartPlaylistResponse>(
            """{"id":"playlist-2","name":"All","rules":null,"created_at":1,"updated_at":2}"""
        )
        assertNull(matchAll.rules)
        assertNull(matchAll.sorts)
    }

    @Test
    fun `collection and people payloads accept absent additive fields`() {
        val collection = MarinerJson.decodeFromString<CollectionResponse>(
            """{"id":"collection-1","name":"Watchlist","item_count":3,""" +
                """"created_at":1,"updated_at":2}"""
        )
        assertNull(collection.containsTarget)

        val people = MarinerJson.decodeFromString<PaginatedPeopleResponse>(
            """{"people":[{"id":"person-1","name":"Jordan Actor"}],""" +
                """"total":1,"offset":0,"limit":20}"""
        )
        assertEquals(0L, people.people.single().creditCount)
        assertNull(people.people.single().providerId)

        val genre = MarinerJson.decodeFromString<GenreResponse>(
            """{"id":"genre-1","key":"drama","name":"Drama","item_count":0,""" +
                """"created_at":1,"updated_at":2}"""
        )
        assertNull(genre.imageUrl)

        val add = MarinerJson.decodeFromString<AddCollectionItemRequest>("{}")
        assertNull(add.mediaItemId)
        assertNull(add.showId)
    }

    @Test
    fun `browse scope kinds verified in the server contract pass through`() {
        listOf("library", "genre", "person", "collection", "favorites", "all").forEach { kind ->
            val decoded = MarinerJson.decodeFromString<BrowseScope>("""{"kind":"$kind"}""")
            assertEquals(kind, decoded.kind)
            assertNull(decoded.id)
            val encoded = MarinerJson.encodeToString(BrowseScope.serializer(), decoded)
            val body = json.parseToJsonElement(encoded).jsonObject
            assertEquals(setOf("kind"), body.keys)
            assertEquals(kind, body.getValue("kind").jsonPrimitive.content)
        }
        val scoped = MarinerJson.decodeFromString<BrowseScope>(
            """{"kind":"collection","id":"collection-1"}"""
        )
        assertEquals("collection", scoped.kind)
        assertEquals("collection-1", scoped.id)
    }

    @Test
    fun `credential-bearing DTOs redact secrets from toString`() {
        val profile = UserProfile(id = "profile-1", displayName = "Alex", kind = "standard")
        val user = User(id = "user-1", username = "alex", isAdmin = false, profile = profile)
        val auth = AuthResponse(token = "session-token", user = user)
        val loginRequest = LoginRequest(username = "alex", password = "super-secret")
        val loginResult = LoginResult(auth = auth, deviceToken = "device-token")
        val changePassword = ChangePasswordRequest("current-secret", "new-secret")

        assertFalse(loginRequest.toString().contains("super-secret"))
        assertFalse(auth.toString().contains("session-token"))
        assertFalse(loginResult.toString().contains("session-token"))
        assertFalse(loginResult.toString().contains("device-token"))
        assertTrue(loginRequest.toString().contains("alex"))
        assertFalse(changePassword.toString().contains("current-secret"))
        assertFalse(changePassword.toString().contains("new-secret"))
    }

    @Test
    fun `pre M8 user and profile payloads decode with additive timestamp defaults`() {
        val profile = MarinerJson.decodeFromString<UserProfile>(
            """{"id":"profile-1","display_name":"Alex","kind":"standard"}"""
        )
        assertEquals(0L, profile.createdAt)
        assertEquals(0L, profile.updatedAt)

        val user = MarinerJson.decodeFromString<User>(
            """{"id":"user-1","username":"alex","is_admin":false,""" +
                """"profile":{"id":"profile-1","display_name":"Alex","kind":"standard"}}"""
        )
        assertEquals(0L, user.createdAt)
        assertEquals(0L, user.updatedAt)
        assertEquals("profile-1", user.profile.id)
    }

    @Test
    fun `preference min max options and value decode as optional or untyped json`() {
        val preference = MarinerJson.decodeFromString<PreferenceValueResponse>(
            """{"key":"interface.theme","value":"dark","source":"profile",""" +
                """"kind":"oneof","section":"interface","hidden":false}"""
        )
        assertEquals("dark", preference.value.jsonPrimitive.content)
        assertTrue(preference.options.isEmpty())
        assertNull(preference.min)
        assertNull(preference.max)

        val numeric = MarinerJson.decodeFromString<PreferenceValueResponse>(
            """{"key":"playback.default_volume","value":33,"source":"profile",""" +
                """"kind":"int","section":"playback","options":[],"min":0,"max":100,""" +
                """"hidden":false}"""
        )
        assertEquals("33", numeric.value.toString())
        assertEquals(0L, numeric.min)
        assertEquals(100L, numeric.max)
    }
}
