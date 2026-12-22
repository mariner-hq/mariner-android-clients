package blue.mariner.mariner.error

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import java.net.SocketTimeoutException
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PartyErrorMessagesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val messages = MarinerErrorMessages(context)

    @Test
    fun `party errors map to plain localized messages`() {
        assertEquals(
            context.getString(R.string.login_sessionExpired),
            messages.partyMessage(MarinerError.Unauthorized())
        )
        assertEquals(
            context.getString(R.string.login_sessionExpired),
            messages.partyMessage(MarinerError.Server(401))
        )
        assertEquals(
            context.getString(R.string.party_conflict),
            messages.partyMessage(MarinerError.Server(409, code = "conflict"))
        )
        assertEquals(
            context.getString(R.string.party_conflict),
            messages.partyMessage(MarinerError.Server(409))
        )
        assertEquals(
            context.getString(R.string.errors_requestFailed),
            messages.partyMessage(MarinerError.Server(422, code = "party_full"))
        )
        assertEquals(
            context.getString(R.string.party_unavailable),
            messages.partyMessage(MarinerError.Server(404, message = "raw prose"))
        )
        assertEquals(
            context.getString(R.string.party_unavailable),
            messages.partyMessage(MarinerError.Server(410))
        )
        assertEquals(
            context.getString(R.string.errors_rateLimited),
            messages.partyMessage(MarinerError.Server(429))
        )
        assertEquals(
            context.getString(R.string.errors_timeout),
            messages.partyMessage(MarinerError.Network(SocketTimeoutException()))
        )
        assertEquals(
            context.getString(R.string.errors_requestFailed),
            messages.partyMessage(MarinerError.Decoding(IllegalStateException()))
        )
    }
}
