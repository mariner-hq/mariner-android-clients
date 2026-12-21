package blue.mariner.mariner.session

import blue.mariner.mariner.core.session.Session

/** Identifies the signed-in account so view models can fence stale work. */
internal data class AccountIdentity(
    val serverUrl: String,
    val userId: String,
    val username: String
) {
    companion object {
        fun from(session: Session): AccountIdentity = AccountIdentity(
            serverUrl = session.serverUrl,
            userId = session.userId,
            username = session.username
        )
    }
}
