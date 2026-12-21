package blue.mariner.mariner.core.api

/** One typed server endpoint used by the contract manifest checks. */
sealed interface MarinerEndpoint {
    val method: String

    /** Server OpenAPI path template, with a leading slash. */
    val pathTemplate: String

    /**
     * Relative server path without a leading slash. Fixed endpoints carry
     * their concrete path; parameterized endpoints carry the path template.
     */
    val path: String

    /**
     * Concrete relative request path with path parameters escaped as single
     * segments. Fixed endpoints take no parameters.
     */
    fun concretePath(vararg parameters: String): String {
        require(parameters.isEmpty()) { "Endpoint takes no path parameters" }
        return path
    }

    data object Login : MarinerEndpoint {
        override val method: String = "POST"
        override val pathTemplate: String = "/api/v1/auth/login"
        override val path: String = MarinerApiPaths.LOGIN
    }

    data object Me : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/auth/me"
        override val path: String = MarinerApiPaths.ME
    }

    data object Home : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/home"
        override val path: String = MarinerApiPaths.HOME
    }

    data object Logout : MarinerEndpoint {
        override val method: String = "POST"
        override val pathTemplate: String = "/api/v1/auth/logout"
        override val path: String = MarinerApiPaths.LOGOUT
    }

    data object Browse : MarinerEndpoint {
        override val method: String = "POST"
        override val pathTemplate: String = "/api/v1/browse"
        override val path: String = MarinerApiPaths.BROWSE
    }

    data object Item : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/items/{id}"
        override val path: String = MarinerApiPaths.ITEM

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.item(singleParameter(parameters, "Item"))
    }

    data object Show : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/shows/{id}"
        override val path: String = MarinerApiPaths.SHOW

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.show(singleParameter(parameters, "Show"))
    }

    data object Season : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/seasons/{id}"
        override val path: String = MarinerApiPaths.SEASON

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.season(singleParameter(parameters, "Season"))
    }

    data object SeasonItems : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/seasons/{id}/items"
        override val path: String = MarinerApiPaths.SEASON_ITEMS

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.seasonItems(singleParameter(parameters, "SeasonItems"))
    }

    data object Search : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/search"
        override val path: String = MarinerApiPaths.SEARCH
    }

    data object TechnicalInfo : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/items/{id}/technical-info"
        override val path: String = MarinerApiPaths.TECHNICAL_INFO

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.technicalInfo(singleParameter(parameters, "TechnicalInfo"))
    }

    data object PlaybackState : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/items/{id}/playback-state"
        override val path: String = MarinerApiPaths.PLAYBACK_STATE

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.playbackState(singleParameter(parameters, "PlaybackState"))
    }

    data object UpdatePlaybackState : MarinerEndpoint {
        override val method: String = "PUT"
        override val pathTemplate: String = "/api/v1/items/{id}/playback-state"
        override val path: String = MarinerApiPaths.PLAYBACK_STATE

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.playbackState(singleParameter(parameters, "UpdatePlaybackState"))
    }

    data object Stream : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/items/{id}/stream"
        override val path: String = MarinerApiPaths.STREAM

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.stream(singleParameter(parameters, "Stream"))
    }

    data object StartHlsSession : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/items/{id}/hls"
        override val path: String = MarinerApiPaths.HLS

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.hls(singleParameter(parameters, "StartHlsSession"))
    }

    data object EndHlsSession : MarinerEndpoint {
        override val method: String = "DELETE"
        override val pathTemplate: String = "/api/v1/hls/{session_id}"
        override val path: String = MarinerApiPaths.HLS_SESSION

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.hlsSession(singleParameter(parameters, "EndHlsSession"))
    }

    data object HlsFile : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/hls/{session_id}/{path}"
        override val path: String = MarinerApiPaths.HLS_FILE

        override fun concretePath(vararg parameters: String): String {
            require(parameters.size == 2) { "HlsFile expects exactly two path parameters" }
            return MarinerApiPaths.hlsFile(parameters[0], parameters[1])
        }
    }

    data object Downloads : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/downloads"
        override val path: String = MarinerApiPaths.DOWNLOADS
    }

    data object DownloadOptions : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/items/{id}/download/options"
        override val path: String = MarinerApiPaths.DOWNLOAD_OPTIONS

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.downloadOptions(singleParameter(parameters, "DownloadOptions"))
    }

    data object DownloadOriginal : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/items/{id}/download/original"
        override val path: String = MarinerApiPaths.DOWNLOAD_ORIGINAL

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.downloadOriginal(singleParameter(parameters, "DownloadOriginal"))
    }

    data object RequestDownload : MarinerEndpoint {
        override val method: String = "POST"
        override val pathTemplate: String = "/api/v1/items/{id}/download"
        override val path: String = MarinerApiPaths.DOWNLOAD_REQUEST

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.requestDownload(singleParameter(parameters, "RequestDownload"))
    }

    data object CancelDownload : MarinerEndpoint {
        override val method: String = "POST"
        override val pathTemplate: String = "/api/v1/downloads/{id}/cancel"
        override val path: String = MarinerApiPaths.DOWNLOAD_CANCEL

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.cancelDownload(singleParameter(parameters, "CancelDownload"))
    }

    data object RetryDownload : MarinerEndpoint {
        override val method: String = "POST"
        override val pathTemplate: String = "/api/v1/downloads/{id}/retry"
        override val path: String = MarinerApiPaths.DOWNLOAD_RETRY

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.retryDownload(singleParameter(parameters, "RetryDownload"))
    }

    data object DeleteDownload : MarinerEndpoint {
        override val method: String = "DELETE"
        override val pathTemplate: String = "/api/v1/downloads/{id}"
        override val path: String = MarinerApiPaths.DOWNLOAD

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.deleteDownload(singleParameter(parameters, "DeleteDownload"))
    }

    data object DownloadFile : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/downloads/{id}/file"
        override val path: String = MarinerApiPaths.DOWNLOAD_FILE

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.downloadFile(singleParameter(parameters, "DownloadFile"))
    }

    data object Subtitles : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/items/{id}/subtitles"
        override val path: String = MarinerApiPaths.SUBTITLES

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.subtitles(singleParameter(parameters, "Subtitles"))
    }

    data object SubtitleSearch : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/items/{id}/subtitles/search"
        override val path: String = MarinerApiPaths.SUBTITLE_SEARCH

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.subtitleSearch(singleParameter(parameters, "SubtitleSearch"))
    }

    data object SubtitlePreview : MarinerEndpoint {
        override val method: String = "POST"
        override val pathTemplate: String = "/api/v1/items/{id}/subtitles/preview"
        override val path: String = MarinerApiPaths.SUBTITLE_PREVIEW

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.subtitlePreview(singleParameter(parameters, "SubtitlePreview"))
    }

    data object SubtitleDownload : MarinerEndpoint {
        override val method: String = "POST"
        override val pathTemplate: String = "/api/v1/items/{id}/subtitles/download"
        override val path: String = MarinerApiPaths.SUBTITLE_DOWNLOAD

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.subtitleDownload(singleParameter(parameters, "SubtitleDownload"))
    }

    data object Subtitle : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/items/{id}/subtitles/{track_id}"
        override val path: String = MarinerApiPaths.SUBTITLE

        override fun concretePath(vararg parameters: String): String {
            require(parameters.size == 2) { "Subtitle expects exactly two path parameters" }
            return MarinerApiPaths.subtitle(parameters[0], parameters[1])
        }
    }

    data object DeleteSubtitle : MarinerEndpoint {
        override val method: String = "DELETE"
        override val pathTemplate: String = "/api/v1/items/{id}/subtitles/{track_id}"
        override val path: String = MarinerApiPaths.SUBTITLE

        override fun concretePath(vararg parameters: String): String {
            require(parameters.size == 2) { "DeleteSubtitle expects exactly two path parameters" }
            return MarinerApiPaths.subtitle(parameters[0], parameters[1])
        }
    }

    data object Markers : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/items/{item_id}/markers"
        override val path: String = MarinerApiPaths.MARKERS

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.markers(singleParameter(parameters, "Markers"))
    }

    data object Trickplay : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/items/{item_id}/trickplay"
        override val path: String = MarinerApiPaths.TRICKPLAY

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.trickplay(singleParameter(parameters, "Trickplay"))
    }

    data object TrickplaySprite : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/items/{item_id}/trickplay/sprite.jpg"
        override val path: String = MarinerApiPaths.TRICKPLAY_SPRITE

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.trickplaySprite(singleParameter(parameters, "TrickplaySprite"))
    }

    data object NextUp : MarinerEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/items/{id}/next-up"
        override val path: String = MarinerApiPaths.NEXT_UP

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.nextUp(singleParameter(parameters, "NextUp"))
    }
}

internal fun singleParameter(parameters: Array<out String>, endpoint: String): String {
    require(parameters.size == 1) { "$endpoint expects exactly one path parameter" }
    return parameters[0]
}

internal object MarinerApiPaths {
    const val LOGIN = "api/v1/auth/login"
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

    fun item(id: String): String = "api/v1/items/${MarinerPathSegment.encode(id)}"

    fun show(id: String): String = "api/v1/shows/${MarinerPathSegment.encode(id)}"

    fun season(id: String): String = "api/v1/seasons/${MarinerPathSegment.encode(id)}"

    fun seasonItems(id: String): String = "api/v1/seasons/${MarinerPathSegment.encode(id)}/items"

    fun technicalInfo(id: String): String =
        "api/v1/items/${MarinerPathSegment.encode(id)}/technical-info"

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
}

/** Single catalog of endpoints implemented by the Android client. */
object MarinerEndpointCatalog {
    val all: List<MarinerEndpoint> = listOf(
        MarinerEndpoint.Login,
        MarinerEndpoint.Me,
        MarinerEndpoint.Logout,
        MarinerEndpoint.Home,
        MarinerEndpoint.Browse,
        MarinerEndpoint.Item,
        MarinerEndpoint.Show,
        MarinerEndpoint.Season,
        MarinerEndpoint.SeasonItems,
        MarinerEndpoint.Search,
        MarinerEndpoint.TechnicalInfo,
        MarinerEndpoint.PlaybackState,
        MarinerEndpoint.UpdatePlaybackState,
        MarinerEndpoint.Stream,
        MarinerEndpoint.StartHlsSession,
        MarinerEndpoint.EndHlsSession,
        MarinerEndpoint.HlsFile,
        MarinerEndpoint.Downloads,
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
        MarinerEndpoint.Subtitle,
        MarinerEndpoint.DeleteSubtitle,
        MarinerEndpoint.Markers,
        MarinerEndpoint.Trickplay,
        MarinerEndpoint.TrickplaySprite,
        MarinerEndpoint.NextUp
    )
}
