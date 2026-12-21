package blue.mariner.mariner.core.offline

import androidx.work.Data
import androidx.work.workDataOf

/**
 * Non-secret WorkManager input. Credentials and tokens are never persisted in
 * WorkManager Data; the runtime resolves the active session at execution time.
 */
data class DownloadWorkRequest(
    val serverKey: String,
    val accountId: String,
    val itemId: String,
    val downloadId: String,
    val container: String = ""
) {
    init {
        require(serverKey.isNotBlank()) { "Server key is required" }
        require(accountId.isNotBlank()) { "Account id is required" }
        require(itemId.isNotBlank()) { "Item id is required" }
        require(downloadId.isNotBlank()) { "Download id is required" }
    }

    val uniqueWorkName: String
        get() = DownloadWorkIdentity.uniqueWorkName(serverKey, accountId, itemId, downloadId)

    val accountTag: String
        get() = DownloadWorkIdentity.accountTag(serverKey, accountId)

    val itemTag: String
        get() = DownloadWorkIdentity.itemTag(serverKey, accountId, itemId)

    fun toWorkData(): Data = workDataOf(
        KEY_SERVER_KEY to serverKey,
        KEY_ACCOUNT_ID to accountId,
        KEY_ITEM_ID to itemId,
        KEY_DOWNLOAD_ID to downloadId,
        KEY_CONTAINER to container
    )

    companion object {
        internal const val KEY_SERVER_KEY = "server_key"
        internal const val KEY_ACCOUNT_ID = "account_id"
        internal const val KEY_ITEM_ID = "item_id"
        internal const val KEY_DOWNLOAD_ID = "download_id"
        internal const val KEY_CONTAINER = "container"

        fun fromWorkData(data: Data): DownloadWorkRequest? {
            val serverKey = data.getString(KEY_SERVER_KEY)?.takeIf { it.isNotBlank() }
                ?: return null
            val accountId = data.getString(KEY_ACCOUNT_ID)?.takeIf { it.isNotBlank() }
                ?: return null
            val itemId = data.getString(KEY_ITEM_ID)?.takeIf { it.isNotBlank() }
                ?: return null
            val downloadId = data.getString(KEY_DOWNLOAD_ID)?.takeIf { it.isNotBlank() }
                ?: return null
            val container = data.getString(KEY_CONTAINER).orEmpty()
            return DownloadWorkRequest(
                serverKey = serverKey,
                accountId = accountId,
                itemId = itemId,
                downloadId = downloadId,
                container = container
            )
        }
    }
}
