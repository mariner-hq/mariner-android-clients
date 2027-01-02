package blue.mariner.mariner.core.api

internal object MarinerApiPaths {
    const val LOGIN = "api/v1/auth/login"
    const val DEVICE_START = "api/v1/auth/device/start"
    const val DEVICE_POLL = "api/v1/auth/device/poll"
    const val DEVICE_APPROVE = "api/v1/auth/device/approve"
    const val PREVIOUS_EPISODE = "api/v1/items/{id}/previous-episode"
    const val ME = "api/v1/auth/me"
    const val HOME = "api/v1/home"
    const val LOGOUT = "api/v1/auth/logout"
    const val BROWSE = "api/v1/browse"
    const val ITEM = "api/v1/items/{id}"
    const val SHOW = "api/v1/shows/{id}"
    const val SEASON = "api/v1/seasons/{id}"
    const val SEASON_ITEMS = "api/v1/seasons/{id}/items"
    const val SEARCH = "api/v1/search"
    const val TECHNICAL_INFO = "api/v1/items/{id}/technical-info"
    const val PLAYBACK_STATE = "api/v1/items/{id}/playback-state"
    const val PLAYBACK_SYNC = "api/v1/items/{id}/playback-sync"
    const val PLAYBACK_SNAPSHOTS = "api/v1/playback-sync/snapshots"
    const val STREAM = "api/v1/items/{id}/stream"
    const val HLS = "api/v1/items/{id}/hls"
    const val HLS_SESSION = "api/v1/hls/{session_id}"
    const val HLS_FILE = "api/v1/hls/{session_id}/{path}"
    const val DOWNLOADS = "api/v1/downloads"
    const val DOWNLOAD_OPTIONS = "api/v1/items/{id}/download/options"
    const val DOWNLOAD_ORIGINAL = "api/v1/items/{id}/download/original"
    const val DOWNLOAD_REQUEST = "api/v1/items/{id}/download"
    const val DOWNLOAD_CANCEL = "api/v1/downloads/{id}/cancel"
    const val DOWNLOAD_RETRY = "api/v1/downloads/{id}/retry"
    const val DOWNLOAD = "api/v1/downloads/{id}"
    const val DOWNLOAD_FILE = "api/v1/downloads/{id}/file"
    const val SUBTITLES = "api/v1/items/{id}/subtitles"
    const val SUBTITLE_SEARCH = "api/v1/items/{id}/subtitles/search"
    const val SUBTITLE_PREVIEW = "api/v1/items/{id}/subtitles/preview"
    const val SUBTITLE_DOWNLOAD = "api/v1/items/{id}/subtitles/download"
    const val SUBTITLE = "api/v1/items/{id}/subtitles/{track_id}"
    const val MARKERS = "api/v1/items/{item_id}/markers"
    const val TRICKPLAY = "api/v1/items/{item_id}/trickplay"
    const val TRICKPLAY_SPRITE = "api/v1/items/{item_id}/trickplay/sprite.jpg"
    const val NEXT_UP = "api/v1/items/{id}/next-up"
    const val PARTIES = "api/v1/parties"
    const val PARTY = "api/v1/parties/{id}"
    const val PARTY_JOIN = "api/v1/parties/{id}/join"
    const val PARTY_LEAVE = "api/v1/parties/{id}/leave"
    const val PARTY_READY = "api/v1/parties/{id}/ready"
    const val PARTY_START = "api/v1/parties/{id}/start"
    const val PARTY_CHAT = "api/v1/parties/{id}/chat"
    const val PARTY_CONTROL = "api/v1/parties/{id}/control"
    const val PARTY_EVENTS = "api/v1/parties/{id}/events"
    const val EVENTS = "api/v1/events"
    const val FAVORITES = "api/v1/favorites"
    const val FAVORITE = "api/v1/favorites/{itemId}"
    const val BROWSE_FAVORITES = "api/v1/browse/favorites"
    const val COLLECTIONS = "api/v1/collections"
    const val COLLECTION = "api/v1/collections/{id}"
    const val COLLECTION_ITEMS = "api/v1/collections/{id}/items"
    const val COLLECTION_ITEM = "api/v1/collections/{id}/items/{itemId}"
    const val SMART_PLAYLISTS = "api/v1/smart-playlists"
    const val SMART_PLAYLIST = "api/v1/smart-playlists/{id}"
    const val SMART_PLAYLIST_ITEMS = "api/v1/smart-playlists/{id}/items"
    const val GENRES = "api/v1/genres"
    const val GENRE = "api/v1/genres/{id}"
    const val GENRE_ITEMS = "api/v1/genres/{id}/items"
    const val PEOPLE = "api/v1/people"
    const val PERSON = "api/v1/people/{id}"
    const val PERSON_CREDITS = "api/v1/people/{id}/credits"
    const val ME_PROFILE = "api/v1/me/profile"
    const val ME_PASSWORD = "api/v1/me/password"
    const val ME_PREFERENCES = "api/v1/me/preferences"
    const val ME_PREFERENCE = "api/v1/me/preferences/{key}"
    const val ME_DEVICES = "api/v1/me/devices"
    const val ME_DEVICE = "api/v1/me/devices/{id}"
    const val ME_DEVICE_MERGE = "api/v1/me/devices/{id}/merge"
    const val ME_DEVICE_REVOKE = "api/v1/me/devices/{id}/revoke"
    const val ME_SESSIONS = "api/v1/me/sessions"
    const val ME_SESSION = "api/v1/me/sessions/{id}"
    const val ME_STATS = "api/v1/me/stats"
    const val ACTIVITY_FEED = "api/v1/activity-feed"
    const val LOCALE_BOOT = "api/v1/locale/boot.js"
    const val THEMES = "api/v1/themes"
    const val ME_THEME = "api/v1/me/theme"
    const val THEME_BOOT = "api/v1/theme/boot.js"
    const val ITEM_IMAGE = "api/v1/items/{id}/images/{kind}"
    const val SHOW_IMAGE = "api/v1/shows/{id}/images/{kind}"
    const val SEASON_IMAGE = "api/v1/seasons/{id}/images/{kind}"
    const val PERSON_IMAGE = "api/v1/people/{id}/images/{kind}"

    fun item(id: String): String = "api/v1/items/${MarinerPathSegment.encode(id)}"

    fun show(id: String): String = "api/v1/shows/${MarinerPathSegment.encode(id)}"

    fun season(id: String): String = "api/v1/seasons/${MarinerPathSegment.encode(id)}"

    fun seasonItems(id: String): String = "api/v1/seasons/${MarinerPathSegment.encode(id)}/items"

    fun itemImage(id: String, kind: String): String =
        "api/v1/items/${MarinerPathSegment.encode(id)}/images/${MarinerPathSegment.encode(kind)}"

    fun showImage(id: String, kind: String): String =
        "api/v1/shows/${MarinerPathSegment.encode(id)}/images/${MarinerPathSegment.encode(kind)}"

    fun seasonImage(id: String, kind: String): String =
        "api/v1/seasons/${MarinerPathSegment.encode(id)}/images/${MarinerPathSegment.encode(kind)}"

    fun personImage(id: String, kind: String): String =
        "api/v1/people/${MarinerPathSegment.encode(id)}/images/${MarinerPathSegment.encode(kind)}"

    fun technicalInfo(id: String): String =
        "api/v1/items/${MarinerPathSegment.encode(id)}/technical-info"

    fun playbackSync(id: String): String =
        "api/v1/items/${MarinerPathSegment.encode(id)}/playback-sync"

    fun playbackState(id: String): String =
        "api/v1/items/${MarinerPathSegment.encode(id)}/playback-state"

    fun stream(id: String): String = "api/v1/items/${MarinerPathSegment.encode(id)}/stream"

    fun hls(id: String): String = "api/v1/items/${MarinerPathSegment.encode(id)}/hls"

    fun hlsSession(sessionId: String): String = "api/v1/hls/${MarinerPathSegment.encode(sessionId)}"

    fun hlsFile(sessionId: String, filePath: String): String {
        val encodedPath = filePath.split('/').joinToString("/") { segment ->
            MarinerPathSegment.encode(segment)
        }
        return "api/v1/hls/${MarinerPathSegment.encode(sessionId)}/$encodedPath"
    }

    fun downloadOptions(id: String): String =
        "api/v1/items/${MarinerPathSegment.encode(id)}/download/options"

    fun downloadOriginal(id: String): String =
        "api/v1/items/${MarinerPathSegment.encode(id)}/download/original"

    fun requestDownload(id: String): String =
        "api/v1/items/${MarinerPathSegment.encode(id)}/download"

    fun cancelDownload(id: String): String =
        "api/v1/downloads/${MarinerPathSegment.encode(id)}/cancel"

    fun retryDownload(id: String): String =
        "api/v1/downloads/${MarinerPathSegment.encode(id)}/retry"

    fun deleteDownload(id: String): String = "api/v1/downloads/${MarinerPathSegment.encode(id)}"

    fun downloadFile(id: String): String = "api/v1/downloads/${MarinerPathSegment.encode(id)}/file"

    fun subtitles(id: String): String = "api/v1/items/${MarinerPathSegment.encode(id)}/subtitles"

    fun subtitleSearch(id: String): String =
        "api/v1/items/${MarinerPathSegment.encode(id)}/subtitles/search"

    fun subtitlePreview(id: String): String =
        "api/v1/items/${MarinerPathSegment.encode(id)}/subtitles/preview"

    fun subtitleDownload(id: String): String =
        "api/v1/items/${MarinerPathSegment.encode(id)}/subtitles/download"

    fun subtitle(id: String, trackId: String): String =
        "api/v1/items/${MarinerPathSegment.encode(id)}/subtitles/" +
            MarinerPathSegment.encode(trackId)

    fun markers(itemId: String): String =
        "api/v1/items/${MarinerPathSegment.encode(itemId)}/markers"

    fun trickplay(itemId: String): String =
        "api/v1/items/${MarinerPathSegment.encode(itemId)}/trickplay"

    fun trickplaySprite(itemId: String): String =
        "api/v1/items/${MarinerPathSegment.encode(itemId)}/trickplay/sprite.jpg"

    fun nextUp(id: String): String = "api/v1/items/${MarinerPathSegment.encode(id)}/next-up"

    fun party(id: String): String = "api/v1/parties/${MarinerPathSegment.encode(id)}"

    fun partyJoin(id: String): String = "${party(id)}/join"

    fun partyLeave(id: String): String = "${party(id)}/leave"

    fun partyReady(id: String): String = "${party(id)}/ready"

    fun partyStart(id: String): String = "${party(id)}/start"

    fun partyChat(id: String): String = "${party(id)}/chat"

    fun partyControl(id: String): String = "${party(id)}/control"

    fun partyEvents(id: String): String = "${party(id)}/events"

    fun favorite(itemId: String): String = "api/v1/favorites/${MarinerPathSegment.encode(itemId)}"

    fun collection(id: String): String = "api/v1/collections/${MarinerPathSegment.encode(id)}"

    fun collectionItems(id: String): String = "${collection(id)}/items"

    fun collectionItem(id: String, itemId: String): String =
        "${collectionItems(id)}/${MarinerPathSegment.encode(itemId)}"

    fun smartPlaylist(id: String): String =
        "api/v1/smart-playlists/${MarinerPathSegment.encode(id)}"

    fun smartPlaylistItems(id: String): String = "${smartPlaylist(id)}/items"

    fun genre(id: String): String = "api/v1/genres/${MarinerPathSegment.encode(id)}"

    fun genreItems(id: String): String = "${genre(id)}/items"

    fun person(id: String): String = "api/v1/people/${MarinerPathSegment.encode(id)}"

    fun personCredits(id: String): String = "${person(id)}/credits"

    fun preference(key: String): String = "api/v1/me/preferences/${MarinerPathSegment.encode(key)}"

    fun device(id: String): String = "api/v1/me/devices/${MarinerPathSegment.encode(id)}"

    fun deviceMerge(id: String): String = "${device(id)}/merge"

    fun deviceRevoke(id: String): String = "${device(id)}/revoke"

    fun session(id: String): String = "api/v1/me/sessions/${MarinerPathSegment.encode(id)}"
}
