package blue.mariner.mariner.core.api

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ContractDtoDecodingTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `every DTO fixture decodes into its Kotlin model`() {
        val manifest = load("contracts/openapi-used.json").jsonObject
        val fixtures = load("contracts/openapi-dto-fixtures.json").jsonObject
        val dtos = manifest.getValue("dtos").jsonObject
        assertEquals(dtos.keys, fixtures.keys)

        dtos.keys.forEach { name ->
            val fixtureObject = fixtures.getValue(name).jsonObject
            val fields = dtos.getValue(name).jsonObject.getValue("fields")
                .jsonArray
                .map { it.jsonPrimitive.content }
                .toSet()
            assertEquals(fields, fixtureObject.keys)
            decodeFixture(name, fixtureObject)
        }
    }

    @Test
    fun `LibraryEntry decodes movie music and tv variants`() {
        val fixtures = load("contracts/openapi-dto-fixtures.json").jsonObject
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

    private fun decodeFixture(name: String, fixture: JsonObject) {
        val payload = fixture.toString()
        when (name) {
            "AuthResponse" -> {
                val decoded = MarinerJson.decodeFromString<AuthResponse>(payload)
                assertEquals("session-token", decoded.token)
                assertEquals("alex", decoded.user.username)
                assertEquals("Alex", decoded.user.profile.displayName)
            }
            "ErrorBody" -> {
                val decoded = MarinerJson.decodeFromString<ErrorBody>(payload)
                assertEquals("internal_error", decoded.code)
                assertEquals("The request could not be completed.", decoded.message)
            }
            "HomeLibraryRow" -> {
                val decoded = MarinerJson.decodeFromString<HomeLibraryRow>(payload)
                assertEquals("library-1", decoded.library.id)
                assertEquals(1, decoded.recentlyAdded.size)
                assertEquals("movie", decoded.recentlyAdded.single().kind)
            }
            "HomeResponse" -> {
                val decoded = MarinerJson.decodeFromString<HomeResponse>(payload)
                assertEquals(1, decoded.libraries.size)
                assertEquals(1, decoded.featured.size)
                assertEquals(1, decoded.continueWatching.size)
                assertEquals(1, decoded.upNext.size)
                assertEquals(1, decoded.favorites.size)
                assertEquals(1, decoded.recentlyAdded.size)
                assertEquals("Sample Show", decoded.upNext.single().showTitle)
            }
            "LibraryEntry" -> {
                val decoded = MarinerJson.decodeFromString<LibraryEntry>(payload)
                assertEquals("movie", decoded.kind)
                assertNotNull(decoded.item)
                assertEquals("Sample Movie", decoded.item?.title)
            }
            "LoginRequest" -> {
                val decoded = MarinerJson.decodeFromString<LoginRequest>(payload)
                assertEquals("alex", decoded.username)
                assertEquals("correct horse battery staple", decoded.password)
            }
            "MarkerDto" -> {
                val decoded = MarinerJson.decodeFromString<MarkerDto>(payload)
                assertEquals("marker-1", decoded.id)
                assertEquals("intro", decoded.kind)
                assertEquals(5.0, decoded.startSeconds, 0.0)
                assertEquals(95.0, decoded.endSeconds ?: 0.0, 0.0)
                assertEquals("Opening", decoded.title)
                assertEquals("manual", decoded.source)
                assertEquals(0.9, decoded.confidence ?: 0.0, 0.0)
            }
            "MarkersResponse" -> {
                val decoded = MarinerJson.decodeFromString<MarkersResponse>(payload)
                assertEquals("completed", decoded.analysisStatus)
                assertEquals(1, decoded.markers.size)
                assertEquals("marker-1", decoded.markers.single().id)
                assertEquals("intro", decoded.markers.single().kind)
                assertEquals("manual", decoded.markers.single().source)
            }
            "MediaItem" -> {
                val decoded = MarinerJson.decodeFromString<MediaItem>(payload)
                assertEquals("item-1", decoded.id)
                assertEquals("Sample Movie", decoded.title)
                assertEquals(2024, decoded.year)
                assertEquals(120.5, decoded.positionSeconds ?: 0.0, 0.0)
                assertEquals(7200.0, decoded.durationSeconds ?: 0.0, 0.0)
                assertEquals(3, decoded.episodeNumber)
                assertEquals(1, decoded.seasonNumber)
                assertEquals("Sample Show", decoded.showTitle)
                assertEquals("album-1", decoded.albumId)
                assertEquals(1_704_067_500L, decoded.missingSince)
                assertTrue(decoded.favorited)
            }
            "MediaLibrary" -> {
                val decoded = MarinerJson.decodeFromString<MediaLibrary>(payload)
                assertEquals("library-1", decoded.id)
                assertEquals("Movies", decoded.name)
                assertEquals("movie", decoded.type)
                assertEquals(12, decoded.itemCount)
            }
            "Show" -> {
                val decoded = MarinerJson.decodeFromString<Show>(payload)
                assertEquals("show-1", decoded.id)
                assertEquals("Sample Show", decoded.title)
                assertEquals(2024, decoded.year)
            }
            "User" -> {
                val decoded = MarinerJson.decodeFromString<User>(payload)
                assertEquals("user-1", decoded.id)
                assertEquals("alex", decoded.username)
                assertEquals("Alex", decoded.displayName)
                assertTrue(decoded.isAdmin)
                assertEquals("standard", decoded.profile.kind)
                assertEquals(1_704_067_200L, decoded.createdAt)
                assertEquals(1_704_067_300L, decoded.updatedAt)
                assertEquals(1_704_067_200L, decoded.profile.createdAt)
                assertEquals(1_704_067_300L, decoded.profile.updatedAt)
            }
            "UserProfile" -> {
                val decoded = MarinerJson.decodeFromString<UserProfile>(payload)
                assertEquals("profile-1", decoded.id)
                assertEquals("Alex", decoded.displayName)
                assertEquals("standard", decoded.kind)
                assertEquals("1", decoded.avatarKey)
                assertEquals("PG-13", decoded.maxContentRating)
                assertEquals("mariner-dark", decoded.themeId)
                assertEquals(1_704_067_200L, decoded.createdAt)
                assertEquals(1_704_067_300L, decoded.updatedAt)
            }
            "ChangePasswordRequest" -> {
                val decoded = MarinerJson.decodeFromString<ChangePasswordRequest>(payload)
                assertEquals("correct horse battery staple", decoded.currentPassword)
                assertEquals("new correct horse battery staple", decoded.newPassword)
            }
            "ChangePasswordResponse" -> {
                val decoded = MarinerJson.decodeFromString<ChangePasswordResponse>(payload)
                assertEquals("password_changed", decoded.status)
            }
            "DeviceResponse" -> {
                val decoded = MarinerJson.decodeFromString<DeviceResponse>(payload)
                assertEquals("device-1", decoded.id)
                assertEquals("user-1", decoded.userId)
                assertEquals("web", decoded.kind)
                assertEquals("Living Room TV", decoded.name)
                assertEquals("Chrome on macOS", decoded.label)
                assertEquals(1_704_067_200L, decoded.firstSeenAt)
                assertEquals(1_704_067_500L, decoded.lastSeenAt)
                assertEquals(2L, decoded.sessionCount)
                assertEquals(1L, decoded.activeSessionCount)
                assertNull(decoded.username)
                assertNull(decoded.displayName)
            }
            "MergeDeviceRequest" -> {
                val decoded = MarinerJson.decodeFromString<MergeDeviceRequest>(payload)
                assertEquals("device-2", decoded.targetId)
            }
            "MonthlyStatResponse" -> {
                val decoded = MarinerJson.decodeFromString<MonthlyStatResponse>(payload)
                assertEquals("2026-12", decoded.month)
                assertEquals(7200L, decoded.watchedSeconds)
            }
            "PreferenceAppliedResponse" -> {
                val decoded = MarinerJson.decodeFromString<PreferenceAppliedResponse>(payload)
                assertEquals("playback.default_volume", decoded.key)
                assertEquals("70", decoded.value.toString())
                assertEquals("profile", decoded.source)
                assertTrue(decoded.applied)
            }
            "PreferencesResponse" -> {
                val decoded = MarinerJson.decodeFromString<PreferencesResponse>(payload)
                assertEquals(1, decoded.preferences.size)
                val preference = decoded.preferences.single()
                assertEquals("playback.default_volume", preference.key)
                assertEquals("70", preference.value.toString())
                assertEquals("int", preference.kind)
                assertEquals("playback", preference.section)
                assertEquals(0L, preference.min)
                assertEquals(100L, preference.max)
                assertFalse(preference.hidden)
            }
            "PreferenceValueResponse" -> {
                val decoded = MarinerJson.decodeFromString<PreferenceValueResponse>(payload)
                assertEquals("playback.default_volume", decoded.key)
                assertEquals("70", decoded.value.toString())
                assertEquals("default", decoded.source)
                assertEquals("int", decoded.kind)
                assertEquals("playback", decoded.section)
                assertTrue(decoded.options.isEmpty())
                assertEquals(0L, decoded.min)
                assertEquals(100L, decoded.max)
                assertFalse(decoded.hidden)
            }
            "RenameDeviceRequest" -> {
                val decoded = MarinerJson.decodeFromString<RenameDeviceRequest>(payload)
                assertEquals("Living Room TV", decoded.name)
            }
            "SessionResponse" -> {
                val decoded = MarinerJson.decodeFromString<SessionResponse>(payload)
                assertEquals("session-1", decoded.id)
                assertEquals("user-1", decoded.userId)
                assertEquals("alex", decoded.username)
                assertEquals("device-1", decoded.deviceId)
                assertEquals("Living Room TV", decoded.deviceName)
                assertEquals("Chrome on macOS", decoded.deviceLabel)
                assertEquals(1_704_067_200L, decoded.createdAt)
                assertEquals(1_704_067_500L, decoded.lastSeenAt)
                assertEquals(1_704_326_400L, decoded.expiresAt)
                assertTrue(decoded.isCurrent)
            }
            "UpdatePreferenceRequest" -> {
                val decoded = MarinerJson.decodeFromString<UpdatePreferenceRequest>(payload)
                assertEquals("70", decoded.value.toString())
            }
            "UpdateProfileRequest" -> {
                val decoded = MarinerJson.decodeFromString<UpdateProfileRequest>(payload)
                assertEquals("Alex", decoded.displayName)
                assertEquals("4", decoded.avatarKey)
            }
            "UpdateThemeRequest" -> {
                val decoded = MarinerJson.decodeFromString<UpdateThemeRequest>(payload)
                assertEquals("mariner-light", decoded.themeId)
                val cleared = MarinerJson.decodeFromString<UpdateThemeRequest>(
                    """{"theme_id":null}"""
                )
                assertNull(cleared.themeId)
            }
            "ThemeSummaryResponse" -> {
                val decoded = MarinerJson.decodeFromString<ThemeSummaryResponse>(payload)
                assertEquals("mariner-dark", decoded.id)
                assertEquals("Mariner Dark", decoded.name)
                assertEquals("The default dark-first Mariner appearance.", decoded.description)
                assertEquals("builtin", decoded.source)
                assertTrue(decoded.active)
            }
            "ThemeCapabilities" -> {
                val decoded = MarinerJson.decodeFromString<ThemeCapabilities>(payload)
                assertTrue(decoded.showRatingText)
            }
            "ThemeLayout" -> {
                val decoded = MarinerJson.decodeFromString<ThemeLayout>(payload)
                assertEquals("top", decoded.nav)
                assertEquals("full", decoded.navSet)
                assertEquals("standard", decoded.targets)
                assertEquals("comfortable", decoded.density)
                assertEquals("wide", decoded.content)
                assertEquals("cinema", decoded.hero)
                assertEquals("poster", decoded.cards)
                assertEquals("full", decoded.motion)
                assertEquals("glass", decoded.chrome)
                assertEquals("subtle", decoded.focus)
                assertEquals("standard", decoded.typeScale)
            }
            "ResolvedTheme" -> {
                val decoded = MarinerJson.decodeFromString<ResolvedTheme>(payload)
                assertEquals(1, decoded.schema)
                assertEquals("mariner-dark", decoded.id)
                assertEquals("Mariner Dark", decoded.name)
                assertEquals("The default dark-first Mariner appearance.", decoded.description)
                assertEquals("#131314", decoded.tokens["background"])
                assertEquals("top", decoded.layout.nav)
                assertTrue(decoded.capabilities.showRatingText)
            }
            "UserStatsResponse" -> {
                val decoded = MarinerJson.decodeFromString<UserStatsResponse>(payload)
                assertEquals(7200L, decoded.totalWatchedSeconds)
                assertEquals(3L, decoded.totalCompletedItems)
                assertEquals(4L, decoded.totalPlays)
                assertEquals("2026-12", decoded.monthly.single().month)
                assertEquals(7200L, decoded.monthly.single().watchedSeconds)
            }
            "BrowseRequest" -> {
                val decoded = MarinerJson.decodeFromString<BrowseRequest>(payload)
                assertEquals("library", decoded.scope.kind)
                assertEquals("library-1", decoded.scope.id)
                assertEquals(listOf("title_asc"), decoded.sorts)
                assertEquals("opaque-cursor", decoded.cursor)
                assertEquals(10L, decoded.offset)
                assertEquals(20L, decoded.limit)
                val filter = decoded.filter?.jsonObject
                assertEquals("group", filter?.getValue("kind")?.jsonPrimitive?.content)
                assertEquals("and", filter?.getValue("conjunction")?.jsonPrimitive?.content)
                assertEquals(2, filter?.getValue("children")?.jsonArray?.size)
            }
            "BrowseScope" -> {
                val decoded = MarinerJson.decodeFromString<BrowseScope>(payload)
                assertEquals("library", decoded.kind)
                assertEquals("library-1", decoded.id)
            }
            "CastMember" -> {
                val decoded = MarinerJson.decodeFromString<CastMember>(payload)
                assertEquals("cast-1", decoded.id)
                assertEquals("person-1", decoded.personId)
                assertEquals("Jordan Actor", decoded.name)
                assertEquals("Captain", decoded.characterName)
                assertEquals("/api/v1/people/person-1/images/headshot", decoded.headshotUrl)
                assertEquals(1L, decoded.billingOrder)
            }
            "Company" -> {
                val decoded = MarinerJson.decodeFromString<Company>(payload)
                assertEquals("company-1", decoded.id)
                assertEquals("Mariner Pictures", decoded.name)
                assertEquals("mariner-pictures", decoded.slug)
            }
            "CrewMember" -> {
                val decoded = MarinerJson.decodeFromString<CrewMember>(payload)
                assertEquals("crew-1", decoded.id)
                assertEquals("person-2", decoded.personId)
                assertEquals("Sam Director", decoded.name)
                assertEquals("Director", decoded.job)
                assertEquals("/api/v1/people/person-2/images/headshot", decoded.headshotUrl)
            }
            "DownloadCodecResponse" -> {
                val decoded = MarinerJson.decodeFromString<DownloadCodecResponse>(payload)
                assertEquals("h264", decoded.videoCodec)
                assertEquals("mp4", decoded.container)
                assertEquals("H.264", decoded.label)
                assertTrue(decoded.hardware)
            }
            "DownloadOptionsResponse" -> {
                val decoded = MarinerJson.decodeFromString<DownloadOptionsResponse>(payload)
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
            }
            "DownloadOriginalResponse" -> {
                val decoded = MarinerJson.decodeFromString<DownloadOriginalResponse>(payload)
                assertEquals("Sample.Movie.mkv", decoded.filename)
                assertEquals(123_456_789L, decoded.sizeBytes)
                assertEquals("video/x-matroska", decoded.contentType)
                assertEquals("matroska", decoded.container)
                assertEquals("hevc", decoded.videoCodec)
                assertEquals("aac", decoded.audioCodec)
                assertEquals(7200.0, decoded.durationSeconds ?: 0.0, 0.0)
            }
            "DownloadProgressResponse" -> {
                val decoded = MarinerJson.decodeFromString<DownloadProgressResponse>(payload)
                assertEquals(120_000L, decoded.done)
                assertEquals(240_000L, decoded.total)
                assertEquals("bytes", decoded.unit)
                assertEquals(50.0, decoded.percent ?: 0.0, 0.0)
                assertEquals(240.5, decoded.rate ?: 0.0, 0.0)
            }
            "DownloadRequest" -> {
                val decoded = MarinerJson.decodeFromString<DownloadRequest>(payload)
                assertEquals("1080p", decoded.tier)
                assertEquals("hevc", decoded.videoCodec)
                assertEquals("subtitle-1", decoded.subtitleTrackId)
                assertTrue(decoded.hdr)
            }
            "DownloadResponse" -> {
                val decoded = MarinerJson.decodeFromString<DownloadResponse>(payload)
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
            }
            "DownloadTierResponse" -> {
                val decoded = MarinerJson.decodeFromString<DownloadTierResponse>(payload)
                assertEquals("720p", decoded.name)
                assertEquals(1280L, decoded.width)
                assertEquals(720L, decoded.height)
                assertEquals(2800L, decoded.videoBitrateKbps)
            }
            "Genre" -> {
                val decoded = MarinerJson.decodeFromString<Genre>(payload)
                assertEquals("genre-1", decoded.id)
                assertEquals("science_fiction", decoded.key)
                assertEquals("Science Fiction", decoded.name)
            }
            "ItemDetail" -> {
                val decoded = MarinerJson.decodeFromString<ItemDetail>(payload)
                assertEquals("item-1", decoded.id)
                assertEquals("library-1", decoded.libraryId)
                assertEquals("Sample Movie", decoded.title)
                assertEquals(2024L, decoded.year)
                assertEquals(120L, decoded.runtime)
                assertEquals(true, decoded.artChainResolved)
                assertEquals(false, decoded.needsReview)
                assertEquals(7.8, decoded.voteAverage ?: 0.0, 0.0)
                assertEquals(1234L, decoded.voteCount)
                assertEquals("PG-13", decoded.contentRating)
                assertEquals(50_000_000L, decoded.budget)
                assertEquals(120_000_000L, decoded.revenue)
                assertEquals("season-1", decoded.seasonId)
                assertEquals(3L, decoded.episodeNumber)
                assertEquals("album-1", decoded.albumId)
                assertEquals(2L, decoded.trackNumber)
                assertEquals(1_704_067_500L, decoded.missingSince)
                assertTrue(decoded.hasOverrides)
                assertTrue(decoded.favorited)
                assertEquals(1, decoded.trailers.size)
                assertTrue(decoded.trailers.single().isOfficial)
                assertEquals(1, decoded.companies.size)
                assertEquals(1, decoded.genres.size)
                assertEquals(1, decoded.cast.size)
                assertEquals(1, decoded.crew.size)
            }
            "PaginatedLibraryEntries" -> {
                val decoded = MarinerJson.decodeFromString<PaginatedLibraryEntries>(payload)
                assertEquals(1, decoded.items.size)
                assertEquals("movie", decoded.items.single().kind)
                assertEquals("Sample Movie", decoded.items.single().item?.title)
                assertEquals(1L, decoded.total)
                assertEquals(0L, decoded.offset)
                assertEquals(20L, decoded.limit)
                assertEquals("next-cursor", decoded.nextCursor)
            }
            "PaginatedMediaItems" -> {
                val decoded = MarinerJson.decodeFromString<PaginatedMediaItems>(payload)
                assertEquals(1, decoded.items.size)
                assertEquals("item-1", decoded.items.single().id)
                assertEquals(1L, decoded.total)
                assertEquals(0L, decoded.offset)
                assertEquals(20L, decoded.limit)
                assertEquals("next-cursor", decoded.nextCursor)
            }
            "PersonResponse" -> {
                val decoded = MarinerJson.decodeFromString<PersonResponse>(payload)
                assertEquals("person-1", decoded.id)
                assertEquals("Jordan Actor", decoded.name)
                assertEquals("tmdb-1", decoded.providerId)
                assertEquals("/api/v1/people/person-1/images/headshot", decoded.headshotUrl)
                assertEquals(12L, decoded.creditCount)
                assertEquals(1_704_067_200L, decoded.createdAt)
                assertEquals(1_704_067_200L, decoded.updatedAt)
                val aliased: Person = decoded
                assertEquals("person-1", aliased.id)
            }
            "AddCollectionItemRequest" -> {
                val decoded = MarinerJson.decodeFromString<AddCollectionItemRequest>(payload)
                assertEquals("item-1", decoded.mediaItemId)
                assertNull(decoded.showId)
            }
            "CollectionRequest" -> {
                val decoded = MarinerJson.decodeFromString<CollectionRequest>(payload)
                assertEquals("Favorites 2026", decoded.name)
            }
            "CollectionResponse" -> {
                val decoded = MarinerJson.decodeFromString<CollectionResponse>(payload)
                assertEquals("collection-1", decoded.id)
                assertEquals("Favorites 2026", decoded.name)
                assertEquals(2L, decoded.itemCount)
                assertTrue(decoded.containsTarget == true)
                assertEquals(1_704_067_200L, decoded.createdAt)
                assertEquals(1_704_067_300L, decoded.updatedAt)
            }
            "GenreResponse" -> {
                val decoded = MarinerJson.decodeFromString<GenreResponse>(payload)
                assertEquals("genre-1", decoded.id)
                assertEquals("science_fiction", decoded.key)
                assertEquals("Science Fiction", decoded.name)
                assertEquals(12L, decoded.itemCount)
                assertEquals("/api/v1/items/item-1/images/poster", decoded.imageUrl)
                assertEquals(1_704_067_200L, decoded.createdAt)
                assertEquals(1_704_067_200L, decoded.updatedAt)
            }
            "PaginatedPeopleResponse" -> {
                val decoded = MarinerJson.decodeFromString<PaginatedPeopleResponse>(payload)
                assertEquals(1, decoded.people.size)
                assertEquals("person-1", decoded.people.single().id)
                assertEquals(1L, decoded.total)
                assertEquals(0L, decoded.offset)
                assertEquals(20L, decoded.limit)
            }
            "SmartPlaylistRequest" -> {
                val decoded = MarinerJson.decodeFromString<SmartPlaylistRequest>(payload)
                assertEquals("Recently Added", decoded.name)
                assertEquals(listOf("added_desc", "title_asc"), decoded.sorts)
                assertEquals(
                    "group",
                    decoded.rules?.jsonObject?.getValue("kind")?.jsonPrimitive?.content
                )
            }
            "SmartPlaylistResponse" -> {
                val decoded = MarinerJson.decodeFromString<SmartPlaylistResponse>(payload)
                assertEquals("playlist-1", decoded.id)
                assertEquals("Recently Added", decoded.name)
                assertEquals("added_desc,title_asc", decoded.sorts)
                assertEquals(
                    "group",
                    decoded.rules?.jsonObject?.getValue("kind")?.jsonPrimitive?.content
                )
                assertEquals(1_704_067_200L, decoded.createdAt)
                assertEquals(1_704_067_300L, decoded.updatedAt)
            }
            "SearchResponse" -> {
                val decoded = MarinerJson.decodeFromString<SearchResponse>(payload)
                assertEquals(1, decoded.items.size)
                assertEquals("Sample Movie", decoded.items.single().item?.title)
                assertEquals(1, decoded.people.size)
                assertEquals("Jordan Actor", decoded.people.single().name)
                assertEquals("Sample Movie", decoded.suggestion)
                assertEquals(1L, decoded.total)
                assertEquals(0L, decoded.offset)
                assertEquals(20L, decoded.limit)
            }
            "Season" -> {
                val decoded = MarinerJson.decodeFromString<Season>(payload)
                assertEquals("season-1", decoded.id)
                assertEquals("show-1", decoded.showId)
                assertEquals(1L, decoded.seasonNumber)
                assertEquals("Season 1", decoded.name)
                assertEquals(2024L, decoded.year)
                assertEquals(1_704_067_200L, decoded.airDate)
                assertEquals(false, decoded.needsReview)
            }
            "SeasonDetail" -> {
                val decoded = MarinerJson.decodeFromString<SeasonDetail>(payload)
                assertEquals("season-1", decoded.season.id)
                assertEquals("show-1", decoded.show.id)
                assertEquals("Sample Show", decoded.show.title)
                assertEquals(1, decoded.cast.size)
                assertEquals(1, decoded.crew.size)
                assertEquals(1, decoded.trailers.size)
                assertEquals(1, decoded.genres.size)
            }
            "ShowDetail" -> {
                val decoded = MarinerJson.decodeFromString<ShowDetail>(payload)
                assertEquals("show-1", decoded.show.id)
                assertEquals("Sample Show", decoded.show.title)
                assertEquals(1, decoded.seasons.size)
                assertEquals(1L, decoded.seasons.single().seasonNumber)
                assertEquals(1, decoded.cast.size)
                assertEquals(1, decoded.crew.size)
                assertEquals(1, decoded.trailers.size)
                assertEquals(1, decoded.companies.size)
                assertEquals(1, decoded.genres.size)
            }
            "ShowMetadata" -> {
                val decoded = MarinerJson.decodeFromString<ShowMetadata>(payload)
                assertEquals("show-1", decoded.id)
                assertEquals("library-1", decoded.libraryId)
                assertEquals("Sample Show", decoded.title)
                assertEquals("Mariner Network", decoded.originalNetwork)
                assertEquals(8.4, decoded.score ?: 0.0, 0.0)
                assertEquals(45L, decoded.averageRuntime)
                assertEquals(1_704_067_200L, decoded.firstAired)
                assertEquals(false, decoded.needsReview)
            }
            "ShowReference" -> {
                val decoded = MarinerJson.decodeFromString<ShowReference>(payload)
                assertEquals("show-1", decoded.id)
                assertEquals("Sample Show", decoded.title)
            }
            "Trailer" -> {
                val decoded = MarinerJson.decodeFromString<Trailer>(payload)
                assertEquals("Official Trailer", decoded.name)
                assertEquals("https://www.youtube.com/watch?v=abc123", decoded.url)
                assertEquals("YouTube", decoded.site)
                assertEquals("Trailer", decoded.kind)
                assertTrue(decoded.isOfficial)
            }
            "TrickplayFrame" -> {
                val decoded = MarinerJson.decodeFromString<TrickplayFrame>(payload)
                assertEquals(0.0, decoded.timestamp, 0.0)
                assertEquals(0L, decoded.x)
                assertEquals(0L, decoded.y)
            }
            "TrickplayManifestResponse" -> {
                val decoded = MarinerJson.decodeFromString<TrickplayManifestResponse>(payload)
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
            }
            "AudioTrackResponse" -> {
                val decoded = MarinerJson.decodeFromString<AudioTrackResponse>(payload)
                assertEquals(1L, decoded.trackIndex)
                assertEquals("aac", decoded.codec)
                assertEquals("eng", decoded.language)
                assertEquals(6L, decoded.channels)
            }
            "SubtitleCandidateResponse" -> {
                val decoded = MarinerJson.decodeFromString<SubtitleCandidateResponse>(payload)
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
            }
            "SubtitleDownloadRequest" -> {
                val decoded = MarinerJson.decodeFromString<SubtitleDownloadRequest>(payload)
                assertEquals("opensubtitles", decoded.provider)
                assertEquals("file-1", decoded.providerFileId)
                assertEquals("eng", decoded.language)
                assertEquals("English", decoded.title)
                assertEquals("Sample.Movie.2024.1080p", decoded.releaseName)
                assertFalse(decoded.forced)
                assertFalse(decoded.hearingImpaired)
            }
            "SubtitleResponse" -> {
                val decoded = MarinerJson.decodeFromString<SubtitleResponse>(payload)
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
            }
            "SubtitleTrackResponse" -> {
                val decoded = MarinerJson.decodeFromString<SubtitleTrackResponse>(payload)
                assertEquals(2L, decoded.trackIndex)
                assertEquals("vtt", decoded.format)
                assertEquals("eng", decoded.language)
                assertEquals("English", decoded.title)
                assertFalse(decoded.forced)
                assertTrue(decoded.isDefault)
                assertFalse(decoded.hearingImpaired)
            }
            "TechnicalInfoResponse" -> {
                val decoded = MarinerJson.decodeFromString<TechnicalInfoResponse>(payload)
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
            }
            "TechnicalSummaryResponse" -> {
                val decoded = MarinerJson.decodeFromString<TechnicalSummaryResponse>(payload)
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
            }
            "PlaybackStateResponse" -> {
                val decoded = MarinerJson.decodeFromString<PlaybackStateResponse>(payload)
                assertEquals("item-1", decoded.mediaItemId)
                assertEquals(50.0, decoded.positionSeconds, 0.0)
                assertEquals(100.0, decoded.durationSeconds, 0.0)
                assertFalse(decoded.completed)
                assertEquals(1_704_067_200L, decoded.updatedAt)
            }
            "PlaybackUpdateRequest" -> {
                val decoded = MarinerJson.decodeFromString<PlaybackUpdateRequest>(payload)
                assertEquals(50.0, decoded.positionSeconds, 0.0)
                assertEquals(100.0, decoded.durationSeconds, 0.0)
            }
            "HlsSessionResponse" -> {
                val decoded = MarinerJson.decodeFromString<HlsSessionResponse>(payload)
                assertEquals("session-1", decoded.sessionId)
                assertEquals("/api/v1/hls/session-1/master.m3u8", decoded.masterPlaylistUrl)
                assertEquals(listOf("720p", "1080p"), decoded.activeTiers)
                assertEquals(7200.0, decoded.durationSeconds, 0.0)
                assertEquals(120.5, decoded.startSeconds, 0.0)
                assertEquals("sdr_tone_mapped", decoded.deliveredMode)
            }
            "ChatRequest" -> {
                val decoded = MarinerJson.decodeFromString<ChatRequest>(payload)
                assertEquals("text", decoded.kind)
                assertEquals("Hello there", decoded.body)
            }
            "ControlAction" -> {
                val decoded = MarinerJson.decodeFromString<ControlAction>(payload)
                assertEquals("seek", decoded.action)
                assertEquals(42.5, decoded.position ?: 0.0, 0.0)
                assertNull(decoded.trackId)
            }
            "CreatePartyRequest" -> {
                val decoded = MarinerJson.decodeFromString<CreatePartyRequest>(payload)
                assertEquals("item-1", decoded.itemId)
            }
            "PartyChatEvent" -> {
                val decoded = MarinerJson.decodeFromString<PartyChatEvent>(payload)
                assertEquals("party.chat", decoded.event)
                assertEquals(7L, decoded.message.id)
                assertEquals("text", decoded.message.kind)
                assertEquals("Hello there", decoded.message.body)
            }
            "PartyChatMessageDto" -> {
                val decoded = MarinerJson.decodeFromString<PartyChatMessageDto>(payload)
                assertEquals(7L, decoded.id)
                assertEquals("text", decoded.kind)
                assertEquals("user-1", decoded.userId)
                assertEquals("Alex", decoded.displayName)
                assertEquals("1", decoded.avatarKey)
                assertEquals("Hello there", decoded.body)
            }
            "PartyDetailResponse" -> {
                val decoded = MarinerJson.decodeFromString<PartyDetailResponse>(payload)
                assertEquals("party-1", decoded.id)
                assertEquals("item-1", decoded.itemId)
                assertEquals("Sample Movie", decoded.itemTitle)
                assertEquals("/api/v1/items/item-1/images/poster", decoded.posterUrl)
                assertEquals("live", decoded.state)
                assertEquals("user-1", decoded.createdBy.userId)
                assertEquals(1, decoded.seats.size)
                assertEquals("user-1", decoded.seats.single().userId)
                assertTrue(decoded.seats.single().ready)
                assertTrue(decoded.seats.single().connected)
                assertEquals(7200.0, decoded.durationSeconds, 0.0)
                assertEquals(1, decoded.recentChat.size)
                assertEquals(7L, decoded.recentChat.single().id)
                val transport = decoded.transport
                assertNotNull(transport)
                assertTrue(transport?.playing == true)
                assertEquals(120.5, transport?.positionSeconds ?: 0.0, 0.0)
                assertEquals("user-2", transport?.pausedBy?.userId)
                assertEquals("party-session-1", transport?.session?.sessionId)
            }
            "PartyEndedEvent" -> {
                val decoded = MarinerJson.decodeFromString<PartyEndedEvent>(payload)
                assertEquals("party.ended", decoded.event)
                assertEquals("stream_failed", decoded.reason)
            }
            "PartyLiveEvent" -> {
                val decoded = MarinerJson.decodeFromString<PartyLiveEvent>(payload)
                assertEquals("party.live", decoded.event)
                assertTrue(decoded.transport?.playing == true)
            }
            "PartyMemberDto" -> {
                val decoded = MarinerJson.decodeFromString<PartyMemberDto>(payload)
                assertEquals("user-1", decoded.userId)
                assertEquals("Alex", decoded.displayName)
                assertEquals("1", decoded.avatarKey)
            }
            "PartyPresenceEvent" -> {
                val decoded = MarinerJson.decodeFromString<PartyPresenceEvent>(payload)
                assertEquals("party.created", decoded.event)
                assertEquals("party-1", decoded.partyId)
                assertEquals("lobby", decoded.state)
            }
            "PartySeatDto" -> {
                val decoded = MarinerJson.decodeFromString<PartySeatDto>(payload)
                assertEquals("user-1", decoded.userId)
                assertEquals("Alex", decoded.displayName)
                assertEquals("1", decoded.avatarKey)
                assertTrue(decoded.ready)
                assertTrue(decoded.connected)
            }
            "PartySessionDto" -> {
                val decoded = MarinerJson.decodeFromString<PartySessionDto>(payload)
                assertEquals("party-session-1", decoded.sessionId)
                assertEquals(12.5, decoded.sessionStartSeconds, 0.0)
                assertEquals(listOf("720p", "1080p"), decoded.tierNames)
                assertEquals("subtitle-1", decoded.subtitleTrackId)
            }
            "PartySummaryResponse" -> {
                val decoded = MarinerJson.decodeFromString<PartySummaryResponse>(payload)
                assertEquals("party-1", decoded.id)
                assertEquals("item-1", decoded.itemId)
                assertEquals("Sample Movie", decoded.itemTitle)
                assertEquals("/api/v1/items/item-1/images/poster", decoded.posterUrl)
                assertEquals("lobby", decoded.state)
                assertEquals(2, decoded.seatCount)
                assertEquals("Alex", decoded.createdByName)
                assertEquals("1", decoded.createdByAvatarKey)
            }
            "PartyTransportDto" -> {
                val decoded = MarinerJson.decodeFromString<PartyTransportDto>(payload)
                assertTrue(decoded.playing)
                assertEquals(120.5, decoded.positionSeconds, 0.0)
                assertEquals("user-2", decoded.pausedBy?.userId)
                assertEquals("Sam", decoded.pausedBy?.displayName)
                assertNull(decoded.pausedBy?.avatarKey)
                assertEquals("party-session-1", decoded.session?.sessionId)
                assertEquals("subtitle-1", decoded.session?.subtitleTrackId)
            }
            "PartyTransportEvent" -> {
                val decoded = MarinerJson.decodeFromString<PartyTransportEvent>(payload)
                assertEquals("party.transport", decoded.event)
                assertTrue(decoded.transport?.playing == true)
            }
            "PartyUpdatedEvent" -> {
                val decoded = MarinerJson.decodeFromString<PartyUpdatedEvent>(payload)
                assertEquals("party.updated", decoded.event)
                assertEquals("live", decoded.state)
                assertEquals(1, decoded.seats.size)
                assertEquals("user-1", decoded.seats.single().userId)
                assertTrue(decoded.transport?.playing == true)
            }
            "ReadyRequest" -> {
                val decoded = MarinerJson.decodeFromString<ReadyRequest>(payload)
                assertTrue(decoded.ready)
            }
            else -> fail("missing decoder for manifest DTO $name")
        }
    }

    private fun load(name: String) = json.parseToJsonElement(
        checkNotNull(javaClass.classLoader?.getResourceAsStream(name)) {
            "missing contract resource $name"
        }.bufferedReader().use { it.readText() }
    )
}
