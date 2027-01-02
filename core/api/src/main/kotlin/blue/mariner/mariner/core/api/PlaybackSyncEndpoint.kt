package blue.mariner.mariner.core.api

internal data object PlaybackSnapshotsEndpoint : MarinerEndpoint {
    override val method = "POST"
    override val path = MarinerApiPaths.PLAYBACK_SNAPSHOTS
    override val pathTemplate = "/$path"
}

enum class PlaybackSyncEndpoint(override val method: String) : MarinerEndpoint {
    Snapshot("GET"),
    Launch("POST"),
    Update("PUT");

    override val pathTemplate: String = "/api/v1/items/{id}/playback-sync"
    override val path: String = MarinerApiPaths.PLAYBACK_SYNC

    override fun concretePath(vararg parameters: String): String =
        MarinerApiPaths.playbackSync(singleParameter(parameters, name))
}
