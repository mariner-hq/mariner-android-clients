package blue.mariner.mariner.core.api

enum class PlaybackSyncEndpoint(override val method: String) : MarinerEndpoint {
    Snapshot("GET"),
    Launch("POST"),
    Update("PUT");

    override val pathTemplate: String = "/api/v1/items/{id}/playback-sync"
    override val path: String = MarinerApiPaths.PLAYBACK_SYNC

    override fun concretePath(vararg parameters: String): String =
        MarinerApiPaths.playbackSync(singleParameter(parameters, name))
}
