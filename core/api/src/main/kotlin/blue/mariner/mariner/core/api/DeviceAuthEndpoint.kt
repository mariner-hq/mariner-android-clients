package blue.mariner.mariner.core.api

enum class DeviceAuthEndpoint(override val method: String, override val path: String) :
    MarinerEndpoint {
    Start("POST", MarinerApiPaths.DEVICE_START),
    Poll("POST", MarinerApiPaths.DEVICE_POLL),
    Decision("POST", MarinerApiPaths.DEVICE_APPROVE),
    LogoutEverywhere("DELETE", MarinerApiPaths.ME_SESSIONS);

    override val pathTemplate = "/$path"
}
