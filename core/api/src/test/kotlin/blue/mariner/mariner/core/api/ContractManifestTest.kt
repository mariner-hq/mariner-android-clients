package blue.mariner.mariner.core.api

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContractManifestTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `manifest fixture documents the pinned server contract`() {
        val manifest = load("contracts/openapi-used.json").jsonObject
        assertEquals(1, manifest.getValue("manifest_version").jsonPrimitive.content.toInt())
        assertEquals("mariner/openapi/spec.json", manifest.getValue("source").jsonPrimitive.content)
        assertTrue(manifest.getValue("spec_version").jsonPrimitive.content.isNotBlank())
        assertTrue(manifest.getValue("openapi").jsonPrimitive.content.isNotBlank())
    }

    @Test
    fun `endpoint catalog and manifest stay aligned`() {
        val manifest = load("contracts/openapi-used.json").jsonObject
        val manifestEndpoints = manifest.getValue("endpoints").jsonArray
        assertEquals(MarinerEndpointCatalog.all.size, manifestEndpoints.size)

        val templates = manifestEndpoints.map { endpoint ->
            val entry = endpoint.jsonObject
            val method = entry.getValue("method").jsonPrimitive.content
            val path = entry.getValue("path").jsonPrimitive.content
            assertTrue(entry.getValue("used_by").jsonArray.isNotEmpty())
            assertTrue(entry.getValue("success_statuses").jsonArray.isNotEmpty())
            "$method ${normalizeTemplate(path)}"
        }.toSet()

        val clientEndpoints = MarinerEndpointCatalog.all.map {
            "${it.method} ${normalizeTemplate(it.pathTemplate)}"
        }.toSet()
        assertEquals(clientEndpoints, templates)
        assertEquals(
            setOf(
                "POST api/v1/auth/login",
                "GET api/v1/auth/me",
                "POST api/v1/auth/logout",
                "GET api/v1/home",
                "POST api/v1/browse",
                "GET api/v1/items/{}",
                "GET api/v1/shows/{}",
                "GET api/v1/seasons/{}",
                "GET api/v1/seasons/{}/items",
                "GET api/v1/search",
                "GET api/v1/items/{}/technical-info",
                "GET api/v1/items/{}/playback-state",
                "PUT api/v1/items/{}/playback-state",
                "GET api/v1/items/{}/stream",
                "GET api/v1/items/{}/hls",
                "DELETE api/v1/hls/{}",
                "GET api/v1/hls/{}/{}",
                "GET api/v1/downloads",
                "GET api/v1/items/{}/download/options",
                "GET api/v1/items/{}/download/original",
                "POST api/v1/items/{}/download",
                "POST api/v1/downloads/{}/cancel",
                "POST api/v1/downloads/{}/retry",
                "DELETE api/v1/downloads/{}",
                "GET api/v1/downloads/{}/file",
                "GET api/v1/items/{}/subtitles",
                "GET api/v1/items/{}/subtitles/search",
                "POST api/v1/items/{}/subtitles/preview",
                "POST api/v1/items/{}/subtitles/download",
                "GET api/v1/items/{}/subtitles/{}",
                "DELETE api/v1/items/{}/subtitles/{}",
                "GET api/v1/items/{}/markers",
                "GET api/v1/items/{}/trickplay",
                "GET api/v1/items/{}/trickplay/sprite.jpg",
                "GET api/v1/items/{}/next-up",
                "GET api/v1/parties",
                "POST api/v1/parties",
                "GET api/v1/parties/{}",
                "POST api/v1/parties/{}/join",
                "POST api/v1/parties/{}/leave",
                "POST api/v1/parties/{}/ready",
                "POST api/v1/parties/{}/start",
                "POST api/v1/parties/{}/chat",
                "POST api/v1/parties/{}/control",
                "GET api/v1/parties/{}/events",
                "GET api/v1/events",
                "GET api/v1/favorites",
                "PUT api/v1/favorites/{}",
                "DELETE api/v1/favorites/{}",
                "POST api/v1/browse/favorites",
                "GET api/v1/collections",
                "POST api/v1/collections",
                "GET api/v1/collections/{}",
                "PUT api/v1/collections/{}",
                "DELETE api/v1/collections/{}",
                "GET api/v1/collections/{}/items",
                "POST api/v1/collections/{}/items",
                "DELETE api/v1/collections/{}/items/{}",
                "GET api/v1/smart-playlists",
                "POST api/v1/smart-playlists",
                "GET api/v1/smart-playlists/{}",
                "PUT api/v1/smart-playlists/{}",
                "DELETE api/v1/smart-playlists/{}",
                "GET api/v1/smart-playlists/{}/items",
                "GET api/v1/genres",
                "GET api/v1/genres/{}",
                "GET api/v1/genres/{}/items",
                "GET api/v1/people",
                "GET api/v1/people/{}",
                "GET api/v1/people/{}/credits",
                "PUT api/v1/me/profile",
                "PUT api/v1/me/password",
                "GET api/v1/me/preferences",
                "PUT api/v1/me/preferences/{}",
                "DELETE api/v1/me/preferences/{}",
                "GET api/v1/me/devices",
                "PATCH api/v1/me/devices/{}",
                "POST api/v1/me/devices/{}/merge",
                "POST api/v1/me/devices/{}/revoke",
                "GET api/v1/me/sessions",
                "DELETE api/v1/me/sessions/{}",
                "GET api/v1/me/stats",
                "GET api/v1/locale/boot.js",
                "GET api/v1/themes",
                "PUT api/v1/me/theme",
                "GET api/v1/theme/boot.js",
                "GET api/v1/items/{}/images/{}",
                "GET api/v1/shows/{}/images/{}",
                "GET api/v1/seasons/{}/images/{}",
                "GET api/v1/people/{}/images/{}"
            ),
            clientEndpoints
        )
    }

    @Test
    fun `endpoint catalog concrete paths match their templates`() {
        val manifest = load("contracts/openapi-used.json").jsonObject
        val manifestByKey = manifest.getValue("endpoints").jsonArray.associate { endpoint ->
            val entry = endpoint.jsonObject
            val key = "${entry.getValue("method").jsonPrimitive.content} " +
                normalizeTemplate(entry.getValue("path").jsonPrimitive.content)
            key to entry
        }

        MarinerEndpointCatalog.all.forEach { endpoint ->
            assertTrue(endpoint.pathTemplate.startsWith("/"))
            assertFalse(endpoint.path.startsWith("/"))
            assertEquals(
                normalizeTemplate(endpoint.pathTemplate),
                normalizeTemplate(endpoint.path)
            )
            val key = "${endpoint.method} ${normalizeTemplate(endpoint.pathTemplate)}"
            val manifestEntry = checkNotNull(manifestByKey[key]) {
                "manifest missing concrete path for $key"
            }
            assertEquals(
                normalizeTemplate(manifestEntry.getValue("path").jsonPrimitive.content),
                normalizeTemplate(endpoint.path)
            )
            assertTrue(manifestEntry.getValue("used_by").jsonArray.isNotEmpty())
        }
    }

    @Test
    fun `manifest DTO definitions match Kotlin serializers`() {
        val manifest = load("contracts/openapi-used.json").jsonObject
        val manifestDtos = manifest.getValue("dtos").jsonObject
        val serializers: Map<String, KSerializer<*>> = mapOf(
            "AddCollectionItemRequest" to AddCollectionItemRequest.serializer(),
            "AudioTrackResponse" to AudioTrackResponse.serializer(),
            "AuthResponse" to AuthResponse.serializer(),
            "BrowseRequest" to BrowseRequest.serializer(),
            "BrowseScope" to BrowseScope.serializer(),
            "CastMember" to CastMember.serializer(),
            "ChangePasswordRequest" to ChangePasswordRequest.serializer(),
            "ChangePasswordResponse" to ChangePasswordResponse.serializer(),
            "ChatRequest" to ChatRequest.serializer(),
            "DeviceResponse" to DeviceResponse.serializer(),
            "CollectionRequest" to CollectionRequest.serializer(),
            "CollectionResponse" to CollectionResponse.serializer(),
            "Company" to Company.serializer(),
            "ControlAction" to ControlAction.serializer(),
            "CreatePartyRequest" to CreatePartyRequest.serializer(),
            "CrewMember" to CrewMember.serializer(),
            "DownloadCodecResponse" to DownloadCodecResponse.serializer(),
            "DownloadOptionsResponse" to DownloadOptionsResponse.serializer(),
            "DownloadOriginalResponse" to DownloadOriginalResponse.serializer(),
            "DownloadProgressResponse" to DownloadProgressResponse.serializer(),
            "DownloadRequest" to DownloadRequest.serializer(),
            "DownloadResponse" to DownloadResponse.serializer(),
            "DownloadTierResponse" to DownloadTierResponse.serializer(),
            "ErrorBody" to ErrorBody.serializer(),
            "Genre" to Genre.serializer(),
            "GenreResponse" to GenreResponse.serializer(),
            "HlsSessionResponse" to HlsSessionResponse.serializer(),
            "HomeLibraryRow" to HomeLibraryRow.serializer(),
            "HomeResponse" to HomeResponse.serializer(),
            "ItemDetail" to ItemDetail.serializer(),
            "LibraryEntry" to LibraryEntry.serializer(),
            "LoginRequest" to LoginRequest.serializer(),
            "MarkerDto" to MarkerDto.serializer(),
            "MarkersResponse" to MarkersResponse.serializer(),
            "MediaItem" to MediaItem.serializer(),
            "MediaLibrary" to MediaLibrary.serializer(),
            "MergeDeviceRequest" to MergeDeviceRequest.serializer(),
            "MonthlyStatResponse" to MonthlyStatResponse.serializer(),
            "PaginatedLibraryEntries" to PaginatedLibraryEntries.serializer(),
            "PaginatedMediaItems" to PaginatedMediaItems.serializer(),
            "PaginatedPeopleResponse" to PaginatedPeopleResponse.serializer(),
            "PartyChatEvent" to PartyChatEvent.serializer(),
            "PartyChatMessageDto" to PartyChatMessageDto.serializer(),
            "PartyDetailResponse" to PartyDetailResponse.serializer(),
            "PartyEndedEvent" to PartyEndedEvent.serializer(),
            "PartyLiveEvent" to PartyLiveEvent.serializer(),
            "PartyMemberDto" to PartyMemberDto.serializer(),
            "PartyPresenceEvent" to PartyPresenceEvent.serializer(),
            "PartySeatDto" to PartySeatDto.serializer(),
            "PartySessionDto" to PartySessionDto.serializer(),
            "PartySummaryResponse" to PartySummaryResponse.serializer(),
            "PartyTransportDto" to PartyTransportDto.serializer(),
            "PartyTransportEvent" to PartyTransportEvent.serializer(),
            "PartyUpdatedEvent" to PartyUpdatedEvent.serializer(),
            "PersonResponse" to PersonResponse.serializer(),
            "PlaybackStateResponse" to PlaybackStateResponse.serializer(),
            "PlaybackUpdateRequest" to PlaybackUpdateRequest.serializer(),
            "PreferenceAppliedResponse" to PreferenceAppliedResponse.serializer(),
            "PreferencesResponse" to PreferencesResponse.serializer(),
            "PreferenceValueResponse" to PreferenceValueResponse.serializer(),
            "ReadyRequest" to ReadyRequest.serializer(),
            "RenameDeviceRequest" to RenameDeviceRequest.serializer(),
            "SearchResponse" to SearchResponse.serializer(),
            "Season" to Season.serializer(),
            "SeasonDetail" to SeasonDetail.serializer(),
            "SessionResponse" to SessionResponse.serializer(),
            "Show" to Show.serializer(),
            "ShowDetail" to ShowDetail.serializer(),
            "ShowMetadata" to ShowMetadata.serializer(),
            "ShowReference" to ShowReference.serializer(),
            "SmartPlaylistRequest" to SmartPlaylistRequest.serializer(),
            "SmartPlaylistResponse" to SmartPlaylistResponse.serializer(),
            "SubtitleCandidateResponse" to SubtitleCandidateResponse.serializer(),
            "SubtitleDownloadRequest" to SubtitleDownloadRequest.serializer(),
            "SubtitleResponse" to SubtitleResponse.serializer(),
            "SubtitleTrackResponse" to SubtitleTrackResponse.serializer(),
            "TechnicalInfoResponse" to TechnicalInfoResponse.serializer(),
            "TechnicalSummaryResponse" to TechnicalSummaryResponse.serializer(),
            "ThemeCapabilities" to ThemeCapabilities.serializer(),
            "ThemeLayout" to ThemeLayout.serializer(),
            "ThemeSummaryResponse" to ThemeSummaryResponse.serializer(),
            "Trailer" to Trailer.serializer(),
            "TrickplayFrame" to TrickplayFrame.serializer(),
            "TrickplayManifestResponse" to TrickplayManifestResponse.serializer(),
            "UpdatePreferenceRequest" to UpdatePreferenceRequest.serializer(),
            "UpdateProfileRequest" to UpdateProfileRequest.serializer(),
            "UpdateThemeRequest" to UpdateThemeRequest.serializer(),
            "ResolvedTheme" to ResolvedTheme.serializer(),
            "User" to User.serializer(),
            "UserProfile" to UserProfile.serializer(),
            "UserStatsResponse" to UserStatsResponse.serializer()
        )
        assertEquals(serializers.keys, manifestDtos.keys)

        serializers.forEach { (name, serializer) ->
            val entry = manifestDtos.getValue(name).jsonObject
            val fields = entry.getValue("fields").jsonArray
                .map { it.jsonPrimitive.content }
                .toSet()
            val optional = entry.getValue("optional_fields").jsonArray
                .map { it.jsonPrimitive.content }
                .toSet()
            val serverRequired = entry.getValue("server_required").jsonArray
                .map { it.jsonPrimitive.content }
                .toSet()
            val descriptor = serializer.descriptor
            val sourceIndices = (0 until descriptor.elementsCount).toList()
            val sourceFields = sourceIndices
                .map { index -> descriptor.getElementName(index) }
                .toSet()
            val sourceOptional = sourceIndices
                .filter { index ->
                    descriptor.isElementOptional(index) ||
                        descriptor.getElementDescriptor(index).isNullable
                }
                .map { index -> descriptor.getElementName(index) }
                .toSet()

            assertEquals("$name fields", sourceFields, fields)
            assertEquals("$name optional fields", sourceOptional, optional)
            assertFalse("$name has no fields", fields.isEmpty())
            assertTrue("$name optional fields outside fields", fields.containsAll(optional))
            assertTrue("$name required fields outside fields", fields.containsAll(serverRequired))
        }
    }

    @Test
    fun `parameterized endpoints build escaped concrete paths and reject unsafe input`() {
        assertEquals("api/v1/items/item-1", MarinerEndpoint.Item.concretePath("item-1"))
        assertEquals("api/v1/items/a%2Fb", MarinerEndpoint.Item.concretePath("a/b"))
        assertEquals("api/v1/shows/show%201", MarinerEndpoint.Show.concretePath("show 1"))
        assertEquals("api/v1/seasons/season%2F1", MarinerEndpoint.Season.concretePath("season/1"))
        assertEquals(
            "api/v1/seasons/season%2F1/items",
            MarinerEndpoint.SeasonItems.concretePath("season/1")
        )
        assertEquals(
            "api/v1/items/item%2F1/images/poster",
            ArtworkEndpoint.ItemImage.concretePath("item/1", "poster")
        )
        assertEquals(
            "api/v1/shows/show%2F1/images/backdrop",
            ArtworkEndpoint.ShowImage.concretePath("show/1", "backdrop")
        )
        assertEquals(
            "api/v1/seasons/season%2F1/images/poster",
            ArtworkEndpoint.SeasonImage.concretePath("season/1", "poster")
        )
        assertEquals(
            "api/v1/people/person%2F1/images/headshot",
            ArtworkEndpoint.PersonImage.concretePath("person/1", "headshot")
        )
        assertEquals(
            "api/v1/items/item%2F1/technical-info",
            MarinerEndpoint.TechnicalInfo.concretePath("item/1")
        )
        assertEquals(
            "api/v1/items/item%2F1/playback-state",
            MarinerEndpoint.PlaybackState.concretePath("item/1")
        )
        assertEquals(
            "api/v1/items/item%2F1/playback-state",
            MarinerEndpoint.UpdatePlaybackState.concretePath("item/1")
        )
        assertEquals(
            "api/v1/items/item%2F1/stream",
            MarinerEndpoint.Stream.concretePath("item/1")
        )
        assertEquals(
            "api/v1/items/item%2F1/hls",
            MarinerEndpoint.StartHlsSession.concretePath("item/1")
        )
        assertEquals(
            "api/v1/hls/session%2F1",
            MarinerEndpoint.EndHlsSession.concretePath("session/1")
        )
        assertEquals(
            "api/v1/hls/session-1/master.m3u8",
            MarinerEndpoint.HlsFile.concretePath("session-1", "master.m3u8")
        )
        assertEquals(
            "api/v1/hls/session%2F1/1080p/segment_000.ts",
            MarinerEndpoint.HlsFile.concretePath("session/1", "1080p/segment_000.ts")
        )
        assertEquals(
            "api/v1/hls/session-1/subdir/file%201.m3u8",
            MarinerEndpoint.HlsFile.concretePath("session-1", "subdir/file 1.m3u8")
        )
        assertEquals(
            "api/v1/items/item%2F1/download/options",
            MarinerEndpoint.DownloadOptions.concretePath("item/1")
        )
        assertEquals(
            "api/v1/items/item%2F1/download/original",
            MarinerEndpoint.DownloadOriginal.concretePath("item/1")
        )
        assertEquals(
            "api/v1/items/item%2F1/download",
            MarinerEndpoint.RequestDownload.concretePath("item/1")
        )
        assertEquals(
            "api/v1/downloads/download%2F1/cancel",
            MarinerEndpoint.CancelDownload.concretePath("download/1")
        )
        assertEquals(
            "api/v1/downloads/download%2F1/retry",
            MarinerEndpoint.RetryDownload.concretePath("download/1")
        )
        assertEquals(
            "api/v1/downloads/download%2F1",
            MarinerEndpoint.DeleteDownload.concretePath("download/1")
        )
        assertEquals(
            "api/v1/downloads/download%2F1/file",
            MarinerEndpoint.DownloadFile.concretePath("download/1")
        )
        assertEquals(
            "api/v1/items/item%2F1/subtitles",
            MarinerEndpoint.Subtitles.concretePath("item/1")
        )
        assertEquals(
            "api/v1/items/item%2F1/subtitles/search",
            MarinerEndpoint.SubtitleSearch.concretePath("item/1")
        )
        assertEquals(
            "api/v1/items/item%2F1/subtitles/preview",
            MarinerEndpoint.SubtitlePreview.concretePath("item/1")
        )
        assertEquals(
            "api/v1/items/item%2F1/subtitles/download",
            MarinerEndpoint.SubtitleDownload.concretePath("item/1")
        )
        assertEquals(
            "api/v1/items/item%2F1/subtitles/track%2F1",
            MarinerEndpoint.Subtitle.concretePath("item/1", "track/1")
        )
        assertEquals(
            "api/v1/items/item%2F1/subtitles/track%2F1",
            MarinerEndpoint.DeleteSubtitle.concretePath("item/1", "track/1")
        )
        assertEquals(
            "api/v1/items/item%2F1/markers",
            MarinerEndpoint.Markers.concretePath("item/1")
        )
        assertEquals(
            "api/v1/items/item%2F1/trickplay",
            MarinerEndpoint.Trickplay.concretePath("item/1")
        )
        assertEquals(
            "api/v1/items/item%2F1/trickplay/sprite.jpg",
            MarinerEndpoint.TrickplaySprite.concretePath("item/1")
        )
        assertEquals(
            "api/v1/items/item%2F1/next-up",
            MarinerEndpoint.NextUp.concretePath("item/1")
        )
        assertEquals("api/v1/downloads", MarinerEndpoint.Downloads.concretePath())
        assertEquals("api/v1/browse", MarinerEndpoint.Browse.concretePath())
        assertEquals("api/v1/search", MarinerEndpoint.Search.concretePath())
        assertEquals("api/v1/parties", MarinerEndpoint.ListParties.concretePath())
        assertEquals("api/v1/parties", MarinerEndpoint.CreateParty.concretePath())
        assertEquals("api/v1/events", MarinerEndpoint.Events.concretePath())
        assertEquals("api/v1/parties/party-1", MarinerEndpoint.Party.concretePath("party-1"))
        assertEquals(
            "api/v1/parties/party%2F1/join",
            MarinerEndpoint.JoinParty.concretePath("party/1")
        )
        assertEquals(
            "api/v1/parties/party%2F1/leave",
            MarinerEndpoint.LeaveParty.concretePath("party/1")
        )
        assertEquals(
            "api/v1/parties/party%2F1/ready",
            MarinerEndpoint.SetPartyReady.concretePath("party/1")
        )
        assertEquals(
            "api/v1/parties/party%2F1/start",
            MarinerEndpoint.StartParty.concretePath("party/1")
        )
        assertEquals(
            "api/v1/parties/party%2F1/chat",
            MarinerEndpoint.SendPartyChat.concretePath("party/1")
        )
        assertEquals(
            "api/v1/parties/party%2F1/control",
            MarinerEndpoint.ControlParty.concretePath("party/1")
        )
        assertEquals(
            "api/v1/parties/party%2F1/events",
            MarinerEndpoint.PartyEvents.concretePath("party/1")
        )
        assertEquals(
            "api/v1/favorites/item%2F1",
            DiscoveryBreadthEndpoint.AddFavorite.concretePath("item/1")
        )
        assertEquals(
            "api/v1/favorites/item%2F1",
            DiscoveryBreadthEndpoint.RemoveFavorite.concretePath("item/1")
        )
        assertEquals(
            "api/v1/collections/collection%2F1",
            DiscoveryBreadthEndpoint.Collection.concretePath("collection/1")
        )
        assertEquals(
            "api/v1/collections/collection%2F1",
            DiscoveryBreadthEndpoint.UpdateCollection.concretePath("collection/1")
        )
        assertEquals(
            "api/v1/collections/collection%2F1",
            DiscoveryBreadthEndpoint.DeleteCollection.concretePath("collection/1")
        )
        assertEquals(
            "api/v1/collections/collection%2F1/items",
            DiscoveryBreadthEndpoint.CollectionItems.concretePath("collection/1")
        )
        assertEquals(
            "api/v1/collections/collection%2F1/items",
            DiscoveryBreadthEndpoint.AddCollectionItem.concretePath("collection/1")
        )
        assertEquals(
            "api/v1/collections/collection%2F1/items/item%2F1",
            DiscoveryBreadthEndpoint.RemoveCollectionItem.concretePath("collection/1", "item/1")
        )
        assertEquals(
            "api/v1/smart-playlists/playlist%2F1",
            DiscoveryBreadthEndpoint.SmartPlaylist.concretePath("playlist/1")
        )
        assertEquals(
            "api/v1/smart-playlists/playlist%2F1",
            DiscoveryBreadthEndpoint.UpdateSmartPlaylist.concretePath("playlist/1")
        )
        assertEquals(
            "api/v1/smart-playlists/playlist%2F1",
            DiscoveryBreadthEndpoint.DeleteSmartPlaylist.concretePath("playlist/1")
        )
        assertEquals(
            "api/v1/smart-playlists/playlist%2F1/items",
            DiscoveryBreadthEndpoint.SmartPlaylistItems.concretePath("playlist/1")
        )
        assertEquals(
            "api/v1/genres/genre%2F1",
            DiscoveryBreadthEndpoint.Genre.concretePath("genre/1")
        )
        assertEquals(
            "api/v1/genres/genre%2F1/items",
            DiscoveryBreadthEndpoint.GenreItems.concretePath("genre/1")
        )
        assertEquals(
            "api/v1/people/person%2F1",
            DiscoveryBreadthEndpoint.Person.concretePath("person/1")
        )
        assertEquals(
            "api/v1/people/person%2F1/credits",
            DiscoveryBreadthEndpoint.PersonCredits.concretePath("person/1")
        )
        assertEquals("api/v1/favorites", DiscoveryBreadthEndpoint.Favorites.concretePath())
        assertEquals(
            "api/v1/browse/favorites",
            DiscoveryBreadthEndpoint.BrowseFavorites.concretePath()
        )
        assertEquals("api/v1/collections", DiscoveryBreadthEndpoint.Collections.concretePath())
        assertEquals(
            "api/v1/collections",
            DiscoveryBreadthEndpoint.CreateCollection.concretePath()
        )
        assertEquals(
            "api/v1/smart-playlists",
            DiscoveryBreadthEndpoint.SmartPlaylists.concretePath()
        )
        assertEquals(
            "api/v1/smart-playlists",
            DiscoveryBreadthEndpoint.CreateSmartPlaylist.concretePath()
        )
        assertEquals("api/v1/genres", DiscoveryBreadthEndpoint.Genres.concretePath())
        assertEquals("api/v1/people", DiscoveryBreadthEndpoint.People.concretePath())
        assertEquals(
            "api/v1/me/preferences/playback.default_volume",
            AccountEndpoint.SetPreference.concretePath("playback.default_volume")
        )
        assertEquals(
            "api/v1/me/preferences/playback%2Fdefault%20volume",
            AccountEndpoint.SetPreference.concretePath("playback/default volume")
        )
        assertEquals(
            "api/v1/me/preferences/playback%2Fdefault%20volume",
            AccountEndpoint.ResetPreference.concretePath("playback/default volume")
        )
        assertEquals(
            "api/v1/me/devices/device%2F1",
            AccountEndpoint.RenameOwnDevice.concretePath("device/1")
        )
        assertEquals(
            "api/v1/me/devices/device%2F1/merge",
            AccountEndpoint.MergeOwnDevice.concretePath("device/1")
        )
        assertEquals(
            "api/v1/me/devices/device%2F1/revoke",
            AccountEndpoint.RevokeOwnDevice.concretePath("device/1")
        )
        assertEquals(
            "api/v1/me/sessions/session%2F1",
            AccountEndpoint.RevokeOwnSession.concretePath("session/1")
        )

        assertRejected { MarinerEndpoint.Browse.concretePath("extra") }
        assertRejected { AccountEndpoint.UpdateProfile.concretePath("extra") }
        assertRejected { AccountEndpoint.ChangePassword.concretePath("extra") }
        assertRejected { AccountEndpoint.Preferences.concretePath("extra") }
        assertRejected { AccountEndpoint.OwnDevices.concretePath("extra") }
        assertRejected { AccountEndpoint.OwnSessions.concretePath("extra") }
        assertRejected { AccountEndpoint.OwnStats.concretePath("extra") }
        assertRejected { MarinerEndpoint.Downloads.concretePath("extra") }
        assertRejected { MarinerEndpoint.ListParties.concretePath("extra") }
        assertRejected { MarinerEndpoint.CreateParty.concretePath("extra") }
        assertRejected { MarinerEndpoint.Events.concretePath("extra") }
        assertRejected { DiscoveryBreadthEndpoint.Favorites.concretePath("extra") }
        assertRejected { DiscoveryBreadthEndpoint.BrowseFavorites.concretePath("extra") }
        assertRejected { DiscoveryBreadthEndpoint.Collections.concretePath("extra") }
        assertRejected { DiscoveryBreadthEndpoint.CreateCollection.concretePath("extra") }
        assertRejected { DiscoveryBreadthEndpoint.SmartPlaylists.concretePath("extra") }
        assertRejected { DiscoveryBreadthEndpoint.CreateSmartPlaylist.concretePath("extra") }
        assertRejected { DiscoveryBreadthEndpoint.Genres.concretePath("extra") }
        assertRejected { DiscoveryBreadthEndpoint.People.concretePath("extra") }
        assertRejected {
            DiscoveryBreadthEndpoint.RemoveCollectionItem.concretePath("collection-1")
        }
        assertRejected {
            DiscoveryBreadthEndpoint.RemoveCollectionItem.concretePath(
                "collection-1",
                "item-1",
                "extra"
            )
        }
        assertRejected { MarinerEndpoint.Item.concretePath() }
        assertRejected { MarinerEndpoint.Show.concretePath("a", "b") }
        assertRejected { MarinerEndpoint.EndHlsSession.concretePath("a", "b") }
        assertRejected { MarinerEndpoint.Subtitle.concretePath("item-1") }
        assertRejected { MarinerEndpoint.Subtitle.concretePath("item-1", "track-1", "extra") }
        assertRejected { MarinerEndpoint.DeleteSubtitle.concretePath("item-1") }
        assertRejected {
            MarinerEndpoint.DeleteSubtitle.concretePath("item-1", "track-1", "extra")
        }
        assertRejected { MarinerEndpoint.HlsFile.concretePath("session-1") }
        assertRejected { MarinerEndpoint.HlsFile.concretePath("session-1", "master.m3u8", "extra") }
        val unsafe = listOf("", ".", "..", "../secret", "a/../b", "a\\b", "a%2Fb", "a\u0000b")
        val parameterized = listOf(
            MarinerEndpoint.Item,
            MarinerEndpoint.Show,
            MarinerEndpoint.Season,
            MarinerEndpoint.SeasonItems,
            MarinerEndpoint.TechnicalInfo,
            MarinerEndpoint.PlaybackState,
            MarinerEndpoint.UpdatePlaybackState,
            MarinerEndpoint.Stream,
            MarinerEndpoint.StartHlsSession,
            MarinerEndpoint.EndHlsSession,
            MarinerEndpoint.DownloadOptions,
            MarinerEndpoint.DownloadOriginal,
            MarinerEndpoint.RequestDownload,
            MarinerEndpoint.CancelDownload,
            MarinerEndpoint.RetryDownload,
            MarinerEndpoint.DeleteDownload,
            MarinerEndpoint.DownloadFile,
            MarinerEndpoint.Subtitles,
            MarinerEndpoint.SubtitleSearch,
            MarinerEndpoint.SubtitlePreview,
            MarinerEndpoint.SubtitleDownload,
            MarinerEndpoint.Markers,
            MarinerEndpoint.Trickplay,
            MarinerEndpoint.TrickplaySprite,
            MarinerEndpoint.NextUp,
            MarinerEndpoint.Party,
            MarinerEndpoint.JoinParty,
            MarinerEndpoint.LeaveParty,
            MarinerEndpoint.SetPartyReady,
            MarinerEndpoint.StartParty,
            MarinerEndpoint.SendPartyChat,
            MarinerEndpoint.ControlParty,
            MarinerEndpoint.PartyEvents,
            DiscoveryBreadthEndpoint.AddFavorite,
            DiscoveryBreadthEndpoint.RemoveFavorite,
            DiscoveryBreadthEndpoint.Collection,
            DiscoveryBreadthEndpoint.UpdateCollection,
            DiscoveryBreadthEndpoint.DeleteCollection,
            DiscoveryBreadthEndpoint.CollectionItems,
            DiscoveryBreadthEndpoint.AddCollectionItem,
            DiscoveryBreadthEndpoint.SmartPlaylist,
            DiscoveryBreadthEndpoint.UpdateSmartPlaylist,
            DiscoveryBreadthEndpoint.DeleteSmartPlaylist,
            DiscoveryBreadthEndpoint.SmartPlaylistItems,
            DiscoveryBreadthEndpoint.Genre,
            DiscoveryBreadthEndpoint.GenreItems,
            DiscoveryBreadthEndpoint.Person,
            DiscoveryBreadthEndpoint.PersonCredits,
            AccountEndpoint.SetPreference,
            AccountEndpoint.ResetPreference,
            AccountEndpoint.RenameOwnDevice,
            AccountEndpoint.MergeOwnDevice,
            AccountEndpoint.RevokeOwnDevice,
            AccountEndpoint.RevokeOwnSession
        )
        parameterized.forEach { endpoint ->
            unsafe.forEach { value ->
                assertRejected { endpoint.concretePath(value) }
            }
        }
        listOf(MarinerEndpoint.Subtitle, MarinerEndpoint.DeleteSubtitle).forEach { endpoint ->
            unsafe.forEach { value ->
                assertRejected { endpoint.concretePath(value, "track-1") }
                assertRejected { endpoint.concretePath("item-1", value) }
            }
        }
        unsafe.forEach { value ->
            assertRejected {
                DiscoveryBreadthEndpoint.RemoveCollectionItem.concretePath(value, "item-1")
            }
            assertRejected {
                DiscoveryBreadthEndpoint.RemoveCollectionItem.concretePath("collection-1", value)
            }
        }
        unsafe.forEach { value ->
            assertRejected { MarinerEndpoint.HlsFile.concretePath(value, "master.m3u8") }
            assertRejected { MarinerEndpoint.HlsFile.concretePath("session-1", value) }
        }
        listOf("a//b", "/a", "a/", "subdir/../master.m3u8").forEach { value ->
            assertRejected { MarinerEndpoint.HlsFile.concretePath("session-1", value) }
        }
    }

    @Test
    fun `DTO fixtures cover the manifest DTO set and fields`() {
        val manifest = load("contracts/openapi-used.json").jsonObject
        val fixtures = load("contracts/openapi-dto-fixtures.json").jsonObject
        val dtos = manifest.getValue("dtos").jsonObject
        assertEquals(dtos.keys, fixtures.keys)

        dtos.forEach { (name, dto) ->
            val fields = dto.jsonObject.getValue("fields").jsonArray
                .map { it.jsonPrimitive.content }
                .toSet()
            val fixtureFields = fixtures.getValue(name).jsonObject.keys
            assertTrue("$name fixture missing fields", fixtureFields.containsAll(fields))
        }
    }

    private fun load(name: String) = json.parseToJsonElement(
        checkNotNull(javaClass.classLoader?.getResourceAsStream(name)) {
            "missing contract resource $name"
        }.bufferedReader().use { it.readText() }
    )

    private fun normalizeTemplate(path: String): String =
        path.split('/').filter(String::isNotEmpty).joinToString("/") { segment ->
            if (segment.startsWith("{") && segment.endsWith("}")) "{}" else segment
        }

    private fun assertRejected(block: () -> Unit) {
        val error = runCatching(block).exceptionOrNull()
        assertTrue(
            "expected IllegalArgumentException but was $error",
            error is IllegalArgumentException
        )
    }

    @Test
    fun `image serving endpoints pin binary success redirect auth and missing statuses`() {
        val manifest = load("contracts/openapi-used.json").jsonObject
        val endpoints = manifest.getValue("endpoints").jsonArray
            .map { it.jsonObject }
            .filter { it.getValue("path").jsonPrimitive.content.contains("/images/{kind}") }
        assertEquals(
            setOf(
                "/api/v1/items/{id}/images/{kind}",
                "/api/v1/shows/{id}/images/{kind}",
                "/api/v1/seasons/{id}/images/{kind}",
                "/api/v1/people/{id}/images/{kind}"
            ),
            endpoints.map { it.getValue("path").jsonPrimitive.content }.toSet()
        )
        endpoints.forEach { entry ->
            val method = entry.getValue("method").jsonPrimitive.content
            assertEquals("GET", method)
            val responses = entry.getValue("responses").jsonObject.keys
            assertTrue("$entry missing 200", responses.contains("200"))
            assertTrue("$entry missing 302", responses.contains("302"))
            assertTrue("$entry missing 401", responses.contains("401"))
            assertTrue("$entry missing 404", responses.contains("404"))
        }
    }
}
