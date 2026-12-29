package blue.mariner.mariner.core.playback

import androidx.media3.datasource.DataSource

internal val mediaHeaders = mapOf(
    "Authorization" to "Bearer session-token",
    "X-Mariner-Device" to "device-token"
)

internal fun readFully(source: DataSource, buffer: ByteArray): Int {
    var total = 0
    while (total < buffer.size) {
        val read = source.read(buffer, total, buffer.size - total)
        if (read < 0) break
        total += read
    }
    return total
}
