package blue.mariner.mariner.error

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.offline.OfflineDownloadFailure
import blue.mariner.mariner.offline.OfflineDownloadLocalErrorCodes
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MarinerErrorMessagesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val messages = MarinerErrorMessages(context)

    @Test
    fun `download admission failures map to localized messages with next step`() {
        val cases = listOf(
            MarinerError.Server(409, "already ready raw prose", "conflict") to
                R.string.downloads_errorConflict,
            MarinerError.Server(409, "raw conflict") to R.string.downloads_errorConflict,
            MarinerError.Server(413, "quota raw prose", "payload_too_large") to
                R.string.downloads_errorQuota,
            MarinerError.Server(413, "raw quota") to R.string.downloads_errorQuota,
            MarinerError.Server(507, "disk raw prose", "insufficient_storage") to
                R.string.downloads_errorInsufficientSpace,
            MarinerError.Server(507, "raw disk") to R.string.downloads_errorInsufficientSpace
        )
        for ((error, resource) in cases) {
            val message = messages.downloadMessage(error)
            assertEquals(context.getString(resource), message)
            assertFalse(message.contains("raw"))
            assertFalse(message.contains(error.message.orEmpty().ifEmpty { "unused" }))
        }
    }

    @Test
    fun `download server status mappings stay plain without server prose`() {
        val cases = listOf(
            MarinerError.Server(401, "raw unauthorized") to R.string.login_sessionExpired,
            MarinerError.Server(404, "raw missing") to R.string.downloads_errorNotFound,
            MarinerError.Server(410, "raw gone") to R.string.downloads_errorNotFound,
            MarinerError.Server(422, "raw unprocessable") to R.string.downloads_errorUnavailable,
            MarinerError.Server(429, "raw rate limit") to R.string.errors_rateLimited,
            MarinerError.Server(500, "raw server failure") to R.string.downloads_errorFailed
        )
        for ((error, resource) in cases) {
            val message = messages.downloadMessage(error)
            assertEquals(context.getString(resource), message)
            assertFalse(message.contains("raw"))
        }
    }

    @Test
    fun `unknown host maps to connection address guidance without exposing the host`() {
        val host = "typo.example.invalid"
        val causes = listOf(
            UnknownHostException(host),
            IOException("outer failure for $host", UnknownHostException(host))
        )
        for (cause in causes) {
            val message = messages.loginMessage(MarinerError.Network(cause))
            assertEquals(context.getString(R.string.errors_connect), message)
            assertFalse(message.contains(host))
            assertFalse(message.contains("outer failure"))
        }
    }

    @Test
    fun `network failures retain timeout and certificate guidance`() {
        val timeout = messages.loginMessage(
            MarinerError.Network(
                IOException("outer", SocketTimeoutException("slow for example.invalid"))
            )
        )
        assertEquals(context.getString(R.string.errors_timeout), timeout)
        assertFalse(timeout.contains("outer"))

        val certificate = messages.loginMessage(
            MarinerError.Network(
                IOException("outer", SSLHandshakeException("cert for example.invalid"))
            )
        )
        assertEquals(context.getString(R.string.errors_tlsHint), certificate)
        assertFalse(certificate.contains("outer"))
    }

    @Test
    fun `download local preconditions map to specific localized messages`() {
        val cases = listOf(
            OfflineDownloadLocalErrorCodes.ACCOUNT_UNAVAILABLE to
                R.string.downloads_errorAccountUnavailable,
            OfflineDownloadLocalErrorCodes.ACCOUNT_MISMATCH to
                R.string.downloads_errorAccountUnavailable,
            OfflineDownloadLocalErrorCodes.PURGE_PENDING to
                R.string.downloads_errorCleanupPending,
            OfflineDownloadLocalErrorCodes.DOWNLOAD_NOT_FOUND to
                R.string.downloads_errorNotFound,
            OfflineDownloadLocalErrorCodes.DOWNLOAD_ID_REQUIRED to
                R.string.downloads_errorUnavailable,
            OfflineDownloadLocalErrorCodes.SERVER_NOT_READY to
                R.string.downloads_errorUnavailable,
            OfflineDownloadLocalErrorCodes.INVALID_LOCAL_STATE to
                R.string.downloads_errorUnavailable
        )
        for ((code, resource) in cases) {
            val message = messages.downloadFailureMessage(
                OfflineDownloadFailure.Local(code)
            )
            assertEquals(context.getString(resource), message)
        }
    }
}
