package blue.mariner.mariner.party

import kotlinx.coroutines.delay

/** Injectable sleep seam so party polling, pacing and timeouts stay testable. */
fun interface PartySleeper {
    suspend fun sleep(millis: Long)
}

/** Production sleeper used by party lifecycle loops and timers. */
class CoroutinePartySleeper : PartySleeper {
    override suspend fun sleep(millis: Long) {
        if (millis > 0L) delay(millis)
    }
}

/**
 * Party polling and timeout policy.
 *
 * - Discovery polls every 5 seconds while any party row exists (active) and
 *   every 30 seconds while the list is empty (idle), and only while a party
 *   screen is visible and the app is in the foreground.
 * - The lobby hub polls detail every 2 seconds only when the room stream is
 *   not open.
 * - Shared playlist readiness polls every 250 ms up to 60 seconds.
 * - Shared subtitle burn requests expire after 5 seconds.
 */
data class PartyTiming(
    val lobbyPollIntervalMs: Long = DEFAULT_LOBBY_POLL_INTERVAL_MS,
    val discoveryActivePollIntervalMs: Long = DEFAULT_DISCOVERY_ACTIVE_POLL_INTERVAL_MS,
    val discoveryIdlePollIntervalMs: Long = DEFAULT_DISCOVERY_IDLE_POLL_INTERVAL_MS,
    val playlistPollIntervalMs: Long = DEFAULT_PLAYLIST_POLL_INTERVAL_MS,
    val playlistTimeoutMs: Long = DEFAULT_PLAYLIST_TIMEOUT_MS,
    val burnTimeoutMs: Long = DEFAULT_BURN_TIMEOUT_MS
) {
    companion object {
        const val DEFAULT_LOBBY_POLL_INTERVAL_MS: Long = 2_000L
        const val DEFAULT_DISCOVERY_ACTIVE_POLL_INTERVAL_MS: Long = 5_000L
        const val DEFAULT_DISCOVERY_IDLE_POLL_INTERVAL_MS: Long = 30_000L
        const val DEFAULT_PLAYLIST_POLL_INTERVAL_MS: Long = 250L
        const val DEFAULT_PLAYLIST_TIMEOUT_MS: Long = 60_000L
        const val DEFAULT_BURN_TIMEOUT_MS: Long = 5_000L
    }
}

/** Injectable wall clock so seek holds, chat pacing and projections stay testable. */
fun interface PartyClock {
    fun nowMillis(): Long
}

/** Production wall clock. */
class SystemPartyClock : PartyClock {
    override fun nowMillis(): Long = System.currentTimeMillis()
}
