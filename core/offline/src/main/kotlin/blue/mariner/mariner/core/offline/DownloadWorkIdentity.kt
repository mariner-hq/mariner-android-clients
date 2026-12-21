package blue.mariner.mariner.core.offline

/** Stable unique WorkManager identities derived from account-scoped keys. */
object DownloadWorkIdentity {
    private const val SEPARATOR = "\u0000"
    private const val UNIQUE_PREFIX = "offline-download-"
    private const val ACCOUNT_TAG_PREFIX = "offline-account-"
    private const val ITEM_TAG_PREFIX = "offline-item-"

    fun uniqueWorkName(
        serverKey: String,
        accountId: String,
        itemId: String,
        downloadId: String
    ): String = UNIQUE_PREFIX + OfflineStoragePaths.hashedKey(
        listOf(serverKey, accountId, itemId, downloadId).joinToString(SEPARATOR)
    )

    fun accountTag(serverKey: String, accountId: String): String =
        ACCOUNT_TAG_PREFIX + OfflineStoragePaths.hashedKey(
            listOf(serverKey, accountId).joinToString(SEPARATOR)
        )

    fun itemTag(serverKey: String, accountId: String, itemId: String): String =
        ITEM_TAG_PREFIX + OfflineStoragePaths.hashedKey(
            listOf(serverKey, accountId, itemId).joinToString(SEPARATOR)
        )
}
