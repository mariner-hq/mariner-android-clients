package blue.mariner.mariner.tv.discovery

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.SessionStorageException
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.session.SessionGateway
import blue.mariner.mariner.tv.session.TvAccountIdentity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** One account observer per screen. Each independent list replaces only its own active request. */
internal class TvDiscoveryRequests(
    private val scope: CoroutineScope,
    private val session: SessionGateway,
    private val messages: TvErrorMessages,
    private val reset: () -> Unit
) {
    private val slots = mutableListOf<Slot>()
    private var account = activeAccount()

    init {
        scope.launch {
            session.session.collect { value ->
                val next = value?.let(TvAccountIdentity::from)
                if (account != next) {
                    account = next
                    resetScreen()
                }
            }
        }
    }

    private fun activeAccount() = session.session.value?.let(TvAccountIdentity::from)

    fun slot(): Slot = Slot().also(slots::add)

    private fun resetScreen() {
        slots.forEach { it.cancel() }
        reset()
    }

    inner class Slot {
        private var request: Job? = null

        fun cancel() {
            request?.cancel()
            request = null
        }

        fun <T : Any> replace(
            fetch: suspend () -> T?,
            failure: (String) -> Unit,
            success: (T) -> Unit
        ) {
            cancel()
            val job = scope.launch(start = CoroutineStart.LAZY) {
                if (account != activeAccount()) return@launch
                val result = try {
                    fetch()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (cause: MarinerError) {
                    if (!isActive || account != activeAccount()) return@launch
                    if (cause is MarinerError.Unauthorized) {
                        request = null
                        resetScreen()
                        try {
                            session.handleUnauthorized()
                        } catch (_: SessionStorageException) {
                            // The session gateway has already exposed the expiry notice.
                        }
                    } else {
                        failure(messages.sessionMessage(cause))
                    }
                    return@launch
                } catch (_: RuntimeException) {
                    null
                }
                if (!isActive || account != activeAccount()) return@launch
                request = null
                if (result == null) failure(messages.unexpectedMessage()) else success(result)
            }
            request = job
            job.start()
        }
    }
}
