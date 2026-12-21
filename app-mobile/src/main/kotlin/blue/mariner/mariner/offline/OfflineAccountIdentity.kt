package blue.mariner.mariner.offline

import blue.mariner.mariner.core.api.ServerAddress
import blue.mariner.mariner.core.offline.OfflineStoragePaths
import blue.mariner.mariner.core.session.Session

/** Stable server and account keys shared by the offline index, queue and transport. */
data class OfflineAccountKey(val serverKey: String, val accountId: String)

/** Derives account-scoped offline keys without persisting credentials. */
object OfflineAccountIdentity {
    /** Hashes the normalized server address into the stable offline server key. */
    fun serverKey(serverUrl: String): String? =
        ServerAddress.normalize(serverUrl)?.let(OfflineStoragePaths::hashedKey)

    fun from(session: Session): OfflineAccountKey? {
        val key = serverKey(session.serverUrl) ?: return null
        if (session.userId.isBlank()) return null
        return OfflineAccountKey(
            serverKey = key,
            accountId = session.userId
        )
    }

    fun matches(session: Session?, serverKey: String, accountId: String): Boolean {
        val active = session?.let(::from) ?: return false
        return active.serverKey == serverKey && active.accountId == accountId
    }
}
