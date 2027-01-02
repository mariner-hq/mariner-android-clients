package blue.mariner.mariner.activity

import blue.mariner.mariner.core.api.ActivityFeedResponse
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.SessionSignOutFence
import blue.mariner.mariner.session.SessionGateway
import javax.inject.Inject

/** The server selects viewer or administrator visibility from the authenticated session. */
internal class ActivityFeedRepository @Inject constructor(private val sessions: SessionGateway) {
    val viewers get() = sessions.signOutFence

    fun currentViewer() = sessions.currentSignOutFence()

    suspend fun load(viewer: SessionSignOutFence, page: Long): ActivityFeedResponse {
        val client = sessions.authenticatedClient()
        if (client == null || viewer != currentViewer()) throw MarinerError.Unauthorized()
        return try {
            client.activityFeed(page, PAGE_SIZE)
        } catch (error: MarinerError.Unauthorized) {
            sessions.handleUnauthorized(viewer)
            throw error
        }
    }

    companion object {
        const val PAGE_SIZE = 20
    }
}
