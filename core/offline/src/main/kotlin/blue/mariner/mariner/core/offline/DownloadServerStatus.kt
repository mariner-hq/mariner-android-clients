package blue.mariner.mariner.core.offline

/** Preparation state reported by the server for a download record. */
enum class DownloadServerStatus(val wire: String) {
    QUEUED("queued"),
    WAITING("waiting"),
    PREPARING("preparing"),
    READY("ready"),
    FAILED("failed"),
    CANCELLED("cancelled");

    companion object {
        fun fromWire(value: String): DownloadServerStatus =
            entries.firstOrNull { it.wire == value } ?: QUEUED

        fun isKnownWire(value: String): Boolean = entries.any { it.wire == value }
    }
}
