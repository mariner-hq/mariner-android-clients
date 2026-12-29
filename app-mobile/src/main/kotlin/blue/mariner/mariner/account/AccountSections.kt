package blue.mariner.mariner.account

import blue.mariner.mariner.core.api.DeviceResponse
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.error.MarinerErrorMessages
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Reads replace older snapshots. Writes only exclude actions on the same rows. */
internal class AccountSections(
    private val scope: CoroutineScope,
    private val requests: AccountRequests,
    private val state: MutableStateFlow<AccountUiState>,
    private val gateway: AccountGateway,
    private val mapper: AccountUiMapper,
    private val errors: MarinerErrorMessages,
    private val nowMillis: () -> Long
) {
    private var stats: Job? = null
    private var devices: Job? = null
    private var sessions: Job? = null
    private var clock: Job? = null
    private var active = false
    private var snapshot = emptyList<DeviceResponse>()

    fun reset() {
        snapshot = emptyList()
        syncClock()
    }

    fun setActive(value: Boolean) {
        active = value
        syncClock()
    }

    private fun syncClock() {
        if (!active || snapshot.isEmpty()) {
            clock?.cancel()
            clock = null
        } else if (clock?.isActive != true) {
            clock = scope.launch {
                while (isActive) {
                    delay(30_000L)
                    val rows = mapper.mapDevices(snapshot, nowMillis())
                    state.update { it.copy(devices = rows) }
                }
            }
        }
    }

    fun refreshLoadedInventory(skipBusy: Boolean = false) {
        val current = state.value
        if (current.devicesLoaded && (!skipBusy || current.busyDeviceIds.isEmpty())) loadDevices()
        if (current.sessionsLoaded && (!skipBusy || current.busySessionIds.isEmpty())) {
            loadSessions()
        }
    }

    fun loadStats() {
        if (!requests.isCurrent) return
        stats?.cancel()
        state.update { it.copy(statsLoading = true, statsError = null) }
        stats = requests.submit(
            request = gateway::ownStats,
            failure = { error ->
                state.update {
                    it.copy(
                        statsLoading = false,
                        statsError = error?.let(errors::accountStatsMessage)
                    )
                }
            }
        ) { response ->
            val mapped = mapper.mapStats(response)
            state.update { it.copy(stats = mapped, statsLoading = false, statsError = null) }
        }
    }

    fun loadDevices() {
        if (!requests.isCurrent) return
        state.update {
            it.copy(devicesLoading = true, devicesError = null, devicesActionError = null)
        }
        readDevices { error ->
            state.update {
                it.copy(
                    devicesLoading = false,
                    devicesError = error?.let(errors::accountDevicesMessage)
                )
            }
        }
    }

    private fun readDevices(afterAction: Boolean = false, onFailure: (MarinerError?) -> Unit): Job {
        devices?.cancel()
        val read = requests.submit(
            request = gateway::ownDevices,
            failure = onFailure
        ) { responses ->
            snapshot = responses
            val rows = mapper.mapDevices(responses, nowMillis())
            state.update {
                it.copy(
                    devices = rows,
                    devicesLoaded = true,
                    devicesLoading = false,
                    devicesError = null
                )
            }
            syncClock()
            if (afterAction && state.value.sessionsLoaded) loadSessions()
        }
        devices = read
        return read
    }

    fun loadSessions() {
        if (!requests.isCurrent) return
        state.update {
            it.copy(sessionsLoading = true, sessionsError = null, sessionsActionError = null)
        }
        readSessions { error ->
            state.update {
                it.copy(
                    sessionsLoading = false,
                    sessionsError = error?.let(errors::accountSessionsMessage)
                )
            }
        }
    }

    private fun readSessions(onFailure: (MarinerError?) -> Unit): Job {
        sessions?.cancel()
        val read = requests.submit(
            request = gateway::ownSessions,
            failure = onFailure
        ) { responses ->
            val rows = mapper.mapSessions(responses)
            state.update {
                it.copy(
                    sessions = rows,
                    sessionsLoaded = true,
                    sessionsLoading = false,
                    sessionsError = null
                )
            }
        }
        sessions = read
        return read
    }

    fun mutateDevice(pending: Set<String>, action: suspend () -> Unit) {
        if (!requests.isCurrent || pending.any { it in state.value.busyDeviceIds }) return
        devices?.cancel()
        state.update {
            it.copy(
                devicesLoading = false,
                busyDeviceIds = it.busyDeviceIds + pending,
                devicesActionError = null
            )
        }
        fun failed(error: MarinerError?) {
            val message = error?.let(errors::accountDeviceActionMessage)
            state.update { it.copy(devicesActionError = message) }
        }
        requests.submit(
            request = action,
            failure = ::failed,
            finished = { state.update { it.copy(busyDeviceIds = it.busyDeviceIds - pending) } }
        ) {
            state.update { it.copy(devicesLoading = false) }
            readDevices(afterAction = true, onFailure = ::failed).join()
        }
    }

    fun revokeSession(id: String) {
        if (!requests.isCurrent || id.isBlank() || id in state.value.busySessionIds) return
        val session = state.value.sessions.firstOrNull { it.id == id } ?: return
        if (!session.canRevoke || session.isCurrent) return
        sessions?.cancel()
        state.update {
            it.copy(
                sessionsLoading = false,
                busySessionIds = it.busySessionIds + id,
                sessionsActionError = null
            )
        }
        fun failed(error: MarinerError?) {
            val message = error?.let(errors::accountSessionActionMessage)
            state.update { it.copy(sessionsActionError = message) }
        }
        requests.submit(
            request = { gateway.revokeOwnSession(id) },
            failure = ::failed,
            finished = { state.update { it.copy(busySessionIds = it.busySessionIds - id) } }
        ) {
            state.update { it.copy(sessionsLoading = false) }
            readSessions(::failed).join()
        }
    }
}
