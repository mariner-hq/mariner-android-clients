package blue.mariner.mariner.core.api

/**
 * Milestone 8 account, profile, preferences, devices, sessions and stats
 * endpoints. Registered in [MarinerEndpointCatalog].
 */
sealed interface AccountEndpoint : MarinerEndpoint {
    data object ActivityFeed : AccountEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/activity-feed"
        override val path: String = MarinerApiPaths.ACTIVITY_FEED
    }

    data object UpdateProfile : AccountEndpoint {
        override val method: String = "PUT"
        override val pathTemplate: String = "/api/v1/me/profile"
        override val path: String = MarinerApiPaths.ME_PROFILE
    }

    data object ChangePassword : AccountEndpoint {
        override val method: String = "PUT"
        override val pathTemplate: String = "/api/v1/me/password"
        override val path: String = MarinerApiPaths.ME_PASSWORD
    }

    data object Preferences : AccountEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/me/preferences"
        override val path: String = MarinerApiPaths.ME_PREFERENCES
    }

    data object SetPreference : AccountEndpoint {
        override val method: String = "PUT"
        override val pathTemplate: String = "/api/v1/me/preferences/{key}"
        override val path: String = MarinerApiPaths.ME_PREFERENCE

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.preference(singleParameter(parameters, "SetPreference"))
    }

    data object ResetPreference : AccountEndpoint {
        override val method: String = "DELETE"
        override val pathTemplate: String = "/api/v1/me/preferences/{key}"
        override val path: String = MarinerApiPaths.ME_PREFERENCE

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.preference(singleParameter(parameters, "ResetPreference"))
    }

    data object OwnDevices : AccountEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/me/devices"
        override val path: String = MarinerApiPaths.ME_DEVICES
    }

    data object RenameOwnDevice : AccountEndpoint {
        override val method: String = "PATCH"
        override val pathTemplate: String = "/api/v1/me/devices/{id}"
        override val path: String = MarinerApiPaths.ME_DEVICE

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.device(singleParameter(parameters, "RenameOwnDevice"))
    }

    data object MergeOwnDevice : AccountEndpoint {
        override val method: String = "POST"
        override val pathTemplate: String = "/api/v1/me/devices/{id}/merge"
        override val path: String = MarinerApiPaths.ME_DEVICE_MERGE

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.deviceMerge(singleParameter(parameters, "MergeOwnDevice"))
    }

    data object RevokeOwnDevice : AccountEndpoint {
        override val method: String = "POST"
        override val pathTemplate: String = "/api/v1/me/devices/{id}/revoke"
        override val path: String = MarinerApiPaths.ME_DEVICE_REVOKE

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.deviceRevoke(singleParameter(parameters, "RevokeOwnDevice"))
    }

    data object OwnSessions : AccountEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/me/sessions"
        override val path: String = MarinerApiPaths.ME_SESSIONS
    }

    data object RevokeOwnSession : AccountEndpoint {
        override val method: String = "DELETE"
        override val pathTemplate: String = "/api/v1/me/sessions/{id}"
        override val path: String = MarinerApiPaths.ME_SESSION

        override fun concretePath(vararg parameters: String): String =
            MarinerApiPaths.session(singleParameter(parameters, "RevokeOwnSession"))
    }

    data object OwnStats : AccountEndpoint {
        override val method: String = "GET"
        override val pathTemplate: String = "/api/v1/me/stats"
        override val path: String = MarinerApiPaths.ME_STATS
    }
}

/** Catalog slice for the Milestone 8 account endpoints. */
internal object AccountEndpoints {
    val all: List<MarinerEndpoint> = listOf(
        AccountEndpoint.UpdateProfile,
        AccountEndpoint.ChangePassword,
        AccountEndpoint.Preferences,
        AccountEndpoint.SetPreference,
        AccountEndpoint.ResetPreference,
        AccountEndpoint.OwnDevices,
        AccountEndpoint.RenameOwnDevice,
        AccountEndpoint.MergeOwnDevice,
        AccountEndpoint.RevokeOwnDevice,
        AccountEndpoint.OwnSessions,
        AccountEndpoint.RevokeOwnSession,
        AccountEndpoint.OwnStats,
        AccountEndpoint.ActivityFeed
    )
}
