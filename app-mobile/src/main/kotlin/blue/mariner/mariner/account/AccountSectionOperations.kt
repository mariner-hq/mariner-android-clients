package blue.mariner.mariner.account

import androidx.lifecycle.viewModelScope
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.session.AccountIdentity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal fun AccountViewModel.loadStats(account: AccountIdentity) {
    val generation = accountGeneration
    val operation = ++statsOperation
    statsJob?.cancel()
    mutableState.update { it.copy(statsLoading = true, statsError = null) }
    statsJob = viewModelScope.launch {
        try {
            val mapped = mapper.mapStats(accountGateway.ownStats())
            if (!isCurrentAccount(account, generation) || operation != statsOperation) {
                return@launch
            }
            mutableState.update {
                it.copy(stats = mapped, statsLoading = false, statsError = null)
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            if (!isCurrentAccount(account, generation) || operation != statsOperation) {
                return@launch
            }
            if (error is MarinerError.Unauthorized) {
                mutableState.update { it.copy(statsLoading = false) }
                routeUnauthorized(account, generation)
            } else {
                mutableState.update {
                    it.copy(
                        statsLoading = false,
                        statsError = errorMessages.accountStatsMessage(error)
                    )
                }
            }
        }
    }
}

internal fun AccountViewModel.loadDevices(account: AccountIdentity) {
    val generation = accountGeneration
    val operation = ++devicesOperation
    devicesJob?.cancel()
    mutableState.update {
        it.copy(devicesLoading = true, devicesError = null, devicesActionError = null)
    }
    devicesJob = viewModelScope.launch {
        try {
            val mapped = mapper.mapDevices(accountGateway.ownDevices())
            if (!isCurrentAccount(account, generation) || operation != devicesOperation) {
                return@launch
            }
            mutableState.update {
                it.copy(
                    devices = mapped,
                    devicesLoaded = true,
                    devicesLoading = false,
                    devicesError = null
                )
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            if (!isCurrentAccount(account, generation) || operation != devicesOperation) {
                return@launch
            }
            if (error is MarinerError.Unauthorized) {
                mutableState.update { it.copy(devicesLoading = false) }
                routeUnauthorized(account, generation)
            } else {
                mutableState.update {
                    it.copy(
                        devicesLoading = false,
                        devicesError = errorMessages.accountDevicesMessage(error)
                    )
                }
            }
        }
    }
}

internal fun AccountViewModel.loadSessions(account: AccountIdentity) {
    val generation = accountGeneration
    val operation = ++sessionsOperation
    sessionsJob?.cancel()
    mutableState.update {
        it.copy(sessionsLoading = true, sessionsError = null, sessionsActionError = null)
    }
    sessionsJob = viewModelScope.launch {
        try {
            val mapped = mapper.mapSessions(accountGateway.ownSessions())
            if (!isCurrentAccount(account, generation) || operation != sessionsOperation) {
                return@launch
            }
            mutableState.update {
                it.copy(
                    sessions = mapped,
                    sessionsLoaded = true,
                    sessionsLoading = false,
                    sessionsError = null
                )
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            if (!isCurrentAccount(account, generation) || operation != sessionsOperation) {
                return@launch
            }
            if (error is MarinerError.Unauthorized) {
                mutableState.update { it.copy(sessionsLoading = false) }
                routeUnauthorized(account, generation)
            } else {
                mutableState.update {
                    it.copy(
                        sessionsLoading = false,
                        sessionsError = errorMessages.accountSessionsMessage(error)
                    )
                }
            }
        }
    }
}

internal fun AccountViewModel.mutateDevice(
    pending: Set<String>,
    refreshSessions: Boolean,
    action: suspend () -> Unit
) {
    if (pending.isEmpty() || pending.any(String::isBlank)) return
    val account = observedAccount ?: return
    if (pending.any { it in mutableState.value.busyDeviceIds }) return
    val generation = accountGeneration
    val operation = ++deviceActionOperation
    devicesOperation += 1L
    devicesJob?.cancel()
    devicesJob = null
    mutableState.update {
        it.copy(
            devicesLoading = false,
            busyDeviceIds = it.busyDeviceIds + pending,
            devicesActionError = null
        )
    }
    viewModelScope.launch {
        try {
            action()
            if (!isCurrentAccount(account, generation) || operation != deviceActionOperation) {
                return@launch
            }
            val mapped = mapper.mapDevices(accountGateway.ownDevices())
            if (!isCurrentAccount(account, generation) || operation != deviceActionOperation) {
                return@launch
            }
            mutableState.update {
                it.copy(
                    devices = mapped,
                    devicesLoaded = true,
                    devicesLoading = false,
                    devicesError = null,
                    devicesActionError = null,
                    busyDeviceIds = it.busyDeviceIds - pending
                )
            }
            if (refreshSessions && mutableState.value.sessionsLoaded) {
                loadSessions(account)
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            if (!isCurrentAccount(account, generation) || operation != deviceActionOperation) {
                return@launch
            }
            if (error is MarinerError.Unauthorized) {
                mutableState.update { it.copy(busyDeviceIds = it.busyDeviceIds - pending) }
                routeUnauthorized(account, generation)
            } else {
                mutableState.update {
                    it.copy(
                        busyDeviceIds = it.busyDeviceIds - pending,
                        devicesActionError = errorMessages.accountDeviceActionMessage(error)
                    )
                }
            }
        }
    }
}

internal fun AccountViewModel.revokeSessionWithFence(id: String) {
    if (id.isBlank()) return
    val session = mutableState.value.sessions.firstOrNull { it.id == id } ?: return
    if (!session.canRevoke || session.isCurrent) return
    val account = observedAccount ?: return
    if (id in mutableState.value.busySessionIds) return
    val generation = accountGeneration
    val operation = ++sessionActionOperation
    sessionsOperation += 1L
    sessionsJob?.cancel()
    sessionsJob = null
    mutableState.update {
        it.copy(
            sessionsLoading = false,
            busySessionIds = it.busySessionIds + id,
            sessionsActionError = null
        )
    }
    viewModelScope.launch {
        try {
            accountGateway.revokeOwnSession(id)
            if (!isCurrentAccount(account, generation) || operation != sessionActionOperation) {
                return@launch
            }
            val refreshed = accountGateway.ownSessions()
            if (!isCurrentAccount(account, generation) || operation != sessionActionOperation) {
                return@launch
            }
            val mapped = mapper.mapSessions(refreshed)
            mutableState.update {
                it.copy(
                    sessions = mapped,
                    sessionsLoaded = true,
                    sessionsLoading = false,
                    sessionsError = null,
                    sessionsActionError = null,
                    busySessionIds = it.busySessionIds - id
                )
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            if (!isCurrentAccount(account, generation) || operation != sessionActionOperation) {
                return@launch
            }
            if (error is MarinerError.Unauthorized) {
                mutableState.update { it.copy(busySessionIds = it.busySessionIds - id) }
                routeUnauthorized(account, generation)
            } else {
                mutableState.update {
                    it.copy(
                        busySessionIds = it.busySessionIds - id,
                        sessionsActionError = errorMessages.accountSessionActionMessage(error)
                    )
                }
            }
        }
    }
}
