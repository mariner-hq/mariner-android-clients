package blue.mariner.mariner.core.api

import org.junit.Assert.assertEquals
import org.junit.Test

class ContractEndpointPathTest {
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
            PlaybackSyncEndpoint.Snapshot,
            PlaybackSyncEndpoint.Launch,
            PlaybackSyncEndpoint.Update,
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
}
