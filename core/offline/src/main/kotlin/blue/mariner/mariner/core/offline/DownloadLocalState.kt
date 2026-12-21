package blue.mariner.mariner.core.offline

/** Local lifecycle of a downloaded copy stored on this device. */
enum class DownloadLocalState(val wire: String) {
    QUEUED("queued"),
    DOWNLOADING("downloading"),
    READY("ready"),
    FAILED("failed"),
    EXPIRED("expired"),
    DELETING("deleting");

    companion object {
        fun fromWire(value: String): DownloadLocalState =
            entries.firstOrNull { it.wire == value } ?: QUEUED

        fun isKnownWire(value: String): Boolean = entries.any { it.wire == value }
    }
}
