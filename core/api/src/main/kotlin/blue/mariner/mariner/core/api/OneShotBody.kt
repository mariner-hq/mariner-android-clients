package blue.mariner.mariner.core.api

import okhttp3.RequestBody
import okio.BufferedSink

/** Prevent OkHttp resends of mutations, including empty requests that allocate a server slot. */
internal class OneShotBody(private val body: RequestBody? = null) : RequestBody() {
    override fun contentType() = body?.contentType()
    override fun contentLength() = body?.contentLength() ?: 0L
    override fun isOneShot() = true
    override fun writeTo(sink: BufferedSink) {
        body?.writeTo(sink)
    }
}
