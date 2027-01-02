package blue.mariner.mariner.navigation

import java.net.URLDecoder
import java.net.URLEncoder

/** Stable saved-state encoding for discovery destinations across app upgrades. */
internal object DiscoveryDestinationCodec {
    fun encode(destination: DiscoveryDestination): String = when (destination) {
        DiscoveryDestination.Home -> "home"
        DiscoveryDestination.Library -> "library"
        DiscoveryDestination.Search -> "search"
        is DiscoveryDestination.Browse -> listOf(
            "browse",
            encodeField(destination.libraryId),
            encodeField(destination.libraryName),
            encodeField(destination.libraryType)
        ).joinToString(FIELD_SEPARATOR)
        is DiscoveryDestination.ItemDetail ->
            "item$FIELD_SEPARATOR${encodeField(destination.itemId)}"
        is DiscoveryDestination.DownloadOptions -> listOf(
            "download-options",
            encodeField(destination.itemId),
            encodeField(destination.title)
        ).joinToString(FIELD_SEPARATOR)
        DiscoveryDestination.Downloads -> "downloads"
        is DiscoveryDestination.ShowDetail ->
            "show$FIELD_SEPARATOR${encodeField(destination.showId)}"
        is DiscoveryDestination.SeasonDetail ->
            "season$FIELD_SEPARATOR${encodeField(destination.seasonId)}"
        is DiscoveryDestination.Playback -> listOf(
            "playback",
            encodeField(destination.itemId),
            encodeField(destination.title)
        ).joinToString(FIELD_SEPARATOR)
        is DiscoveryDestination.SubtitleManagement -> listOf(
            "subtitles",
            encodeField(destination.itemId),
            encodeField(destination.title)
        ).joinToString(FIELD_SEPARATOR)
        DiscoveryDestination.Parties -> "parties"
        is DiscoveryDestination.PartyLobby ->
            "party$FIELD_SEPARATOR${encodeField(destination.partyId)}"
        is DiscoveryDestination.PartyLive ->
            "party-live$FIELD_SEPARATOR${encodeField(destination.partyId)}"
        DiscoveryDestination.Favorites -> "favorites"
        DiscoveryDestination.Collections -> "collections"
        is DiscoveryDestination.CollectionDetail -> listOf(
            "collection",
            encodeField(destination.collectionId),
            encodeField(destination.name)
        ).joinToString(FIELD_SEPARATOR)
        is DiscoveryDestination.AddToCollection -> listOf(
            "add-to-collection",
            encodeField(destination.kind.name),
            encodeField(destination.targetId),
            encodeField(destination.title)
        ).joinToString(FIELD_SEPARATOR)
        DiscoveryDestination.SmartPlaylists -> "smart-playlists"
        is DiscoveryDestination.SmartPlaylistDetail -> listOf(
            "smart-playlist",
            encodeField(destination.playlistId),
            encodeField(destination.name)
        ).joinToString(FIELD_SEPARATOR)
        is DiscoveryDestination.SmartPlaylistEditor -> listOf(
            "smart-playlist-editor",
            encodeOptional(destination.playlistId),
            encodeOptional(destination.name)
        ).joinToString(FIELD_SEPARATOR)
        DiscoveryDestination.Genres -> "genres"
        is DiscoveryDestination.GenreDetail -> listOf(
            "genre",
            encodeField(destination.genreId),
            encodeField(destination.name)
        ).joinToString(FIELD_SEPARATOR)
        DiscoveryDestination.People -> "people"
        is DiscoveryDestination.PersonDetail -> listOf(
            "person",
            encodeField(destination.personId),
            encodeField(destination.name)
        ).joinToString(FIELD_SEPARATOR)
        DiscoveryDestination.Account -> "account"
        DiscoveryDestination.ActivityFeed -> "activity"
        DiscoveryDestination.Preferences -> "preferences"
    }

    fun decode(value: String): DiscoveryDestination? {
        val parts = value.split(FIELD_SEPARATOR)
        return when (parts.firstOrNull()) {
            "home" -> DiscoveryDestination.Home
            "library" -> DiscoveryDestination.Library
            "search" -> DiscoveryDestination.Search
            "browse" -> if (parts.size == 4) {
                DiscoveryDestination.Browse(
                    libraryId = decodeField(parts[1]),
                    libraryName = decodeField(parts[2]),
                    libraryType = decodeField(parts[3])
                )
            } else {
                null
            }
            "item" -> parts.getOrNull(1)?.let {
                DiscoveryDestination.ItemDetail(decodeField(it))
            }
            "download-options" -> if (parts.size == 3) {
                DiscoveryDestination.DownloadOptions(
                    itemId = decodeField(parts[1]),
                    title = decodeField(parts[2])
                )
            } else {
                null
            }
            "downloads" -> DiscoveryDestination.Downloads
            "show" -> parts.getOrNull(1)?.let {
                DiscoveryDestination.ShowDetail(decodeField(it))
            }
            "season" -> parts.getOrNull(1)?.let {
                DiscoveryDestination.SeasonDetail(decodeField(it))
            }
            "playback" -> if (parts.size == 3) {
                DiscoveryDestination.Playback(
                    itemId = decodeField(parts[1]),
                    title = decodeField(parts[2])
                )
            } else {
                null
            }
            "subtitles" -> if (parts.size == 3) {
                DiscoveryDestination.SubtitleManagement(
                    itemId = decodeField(parts[1]),
                    title = decodeField(parts[2])
                )
            } else {
                null
            }
            "parties" -> DiscoveryDestination.Parties
            "party" -> parts.getOrNull(1)?.let {
                DiscoveryDestination.PartyLobby(decodeField(it))
            }
            "party-live" -> parts.getOrNull(1)?.let {
                DiscoveryDestination.PartyLive(decodeField(it))
            }
            "favorites" -> DiscoveryDestination.Favorites
            "collections" -> DiscoveryDestination.Collections
            "collection" -> if (parts.size == 3) {
                DiscoveryDestination.CollectionDetail(
                    collectionId = decodeField(parts[1]),
                    name = decodeField(parts[2])
                )
            } else {
                null
            }
            "add-to-collection" -> if (parts.size == 4) {
                val kind = CollectionPickerTargetKind.entries.firstOrNull {
                    it.name == decodeField(parts[1])
                }
                kind?.let {
                    DiscoveryDestination.AddToCollection(
                        kind = it,
                        targetId = decodeField(parts[2]),
                        title = decodeField(parts[3])
                    )
                }
            } else {
                null
            }
            "smart-playlists" -> DiscoveryDestination.SmartPlaylists
            "smart-playlist" -> if (parts.size == 3) {
                DiscoveryDestination.SmartPlaylistDetail(
                    playlistId = decodeField(parts[1]),
                    name = decodeField(parts[2])
                )
            } else {
                null
            }
            "smart-playlist-editor" -> if (parts.size == 3) {
                DiscoveryDestination.SmartPlaylistEditor(
                    playlistId = decodeOptional(parts[1]),
                    name = decodeOptional(parts[2])
                )
            } else {
                null
            }
            "genres" -> DiscoveryDestination.Genres
            "genre" -> if (parts.size == 3) {
                DiscoveryDestination.GenreDetail(
                    genreId = decodeField(parts[1]),
                    name = decodeField(parts[2])
                )
            } else {
                null
            }
            "people" -> DiscoveryDestination.People
            "person" -> if (parts.size == 3) {
                DiscoveryDestination.PersonDetail(
                    personId = decodeField(parts[1]),
                    name = decodeField(parts[2])
                )
            } else {
                null
            }
            "account" -> DiscoveryDestination.Account
            "activity" -> DiscoveryDestination.ActivityFeed
            "preferences" -> DiscoveryDestination.Preferences
            else -> null
        }
    }

    private fun encodeField(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun decodeField(value: String): String = try {
        URLDecoder.decode(value, "UTF-8")
    } catch (_: IllegalArgumentException) {
        value
    }

    private fun encodeOptional(value: String?): String =
        if (value == null) "" else OPTIONAL_PREFIX + encodeField(value)

    private fun decodeOptional(value: String): String? {
        if (value.isEmpty()) return null
        val encoded = if (value.startsWith(OPTIONAL_PREFIX)) {
            value.removePrefix(OPTIONAL_PREFIX)
        } else {
            value
        }
        return decodeField(encoded)
    }

    private const val FIELD_SEPARATOR = "|"
    private const val OPTIONAL_PREFIX = "v"
}
