package blue.mariner.mariner.playback

import android.net.Uri
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackEngineFailureTest {
    @Test
    fun `extracts http status and server error code from media failure`() {
        val cause = InvalidResponseCodeFactory.create(
            code = 404,
            body = """{"code":"not_found","message":"item missing"}"""
        )
        val error = PlaybackException(
            "bad response",
            cause,
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
        )

        val failure = playbackFailureFrom(error)

        assertFalse(failure.unauthorized)
        assertEquals(404, failure.statusCode)
        assertEquals("not_found", failure.code)
    }

    @Test
    fun `marks 401 http media failures as unauthorized`() {
        val cause = InvalidResponseCodeFactory.create(
            code = 401,
            body = """{"code":"unauthorized","message":"expired"}"""
        )
        val error = PlaybackException(
            "unauthorized",
            cause,
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
        )

        val failure = playbackFailureFrom(error)

        assertTrue(failure.unauthorized)
        assertEquals(401, failure.statusCode)
        assertEquals("unauthorized", failure.code)
    }

    @Test
    fun `keeps typed error code for non http playback failure`() {
        val error = PlaybackException(
            "malformed manifest",
            null,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED
        )

        val failure = playbackFailureFrom(error)

        assertFalse(failure.unauthorized)
        assertNull(failure.statusCode)
        assertEquals("ERROR_CODE_PARSING_MANIFEST_MALFORMED", failure.code)
    }

    @Test
    fun `ignores malformed error body`() {
        val cause = InvalidResponseCodeFactory.create(code = 503, body = "not json")
        val failure = playbackFailureFrom(
            PlaybackException(
                "busy",
                cause,
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
            )
        )

        assertEquals(503, failure.statusCode)
        assertNull(failure.code)
    }

    private object InvalidResponseCodeFactory {
        fun create(code: Int, body: String): HttpDataSource.InvalidResponseCodeException =
            HttpDataSource.InvalidResponseCodeException(
                code,
                "status",
                null,
                emptyMap(),
                DataSpec(Uri.EMPTY),
                body.encodeToByteArray()
            )
    }
}
