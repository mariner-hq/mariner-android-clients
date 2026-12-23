package blue.mariner.mariner.core.playback

import androidx.media3.datasource.HttpDataSource
import okhttp3.OkHttpClient

/**
 * Factory for [PlaybackOkHttpDataSource] backed by one scoped OkHttp client.
 *
 * Default request properties are supported for Media3 parity but stay empty
 * when [PlaybackMedia3Boundary] selects this path; credentials are supplied
 * per URL by the client's interceptors, never as static headers.
 *
 * Opts into Media3's unstable HTTP data source factory API only at this
 * adapter class boundary.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackOkHttpDataSourceFactory(
    private val client: OkHttpClient,
    defaultRequestProperties: Map<String, String> = emptyMap()
) : HttpDataSource.Factory {
    @Volatile
    private var defaultHeaders: Map<String, String> = defaultRequestProperties.toMap()

    override fun setDefaultRequestProperties(
        defaultRequestProperties: Map<String, String>
    ): HttpDataSource.Factory {
        defaultHeaders = defaultRequestProperties.toMap()
        return this
    }

    override fun createDataSource(): HttpDataSource =
        PlaybackOkHttpDataSource(client, defaultHeaders)
}
