package blue.mariner.mariner.preferences

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PreferenceAppliedResponse
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.session.AccountIdentity
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonElement

internal suspend fun PreferencesRepository.runWriteLoop(
    account: AccountIdentity,
    generation: Long,
    key: String,
    initialValue: JsonElement
) {
    var nextValue = initialValue
    try {
        while (true) {
            if (!isCurrentAccount(account, generation)) return
            val outcome = try {
                WriteOutcome.Success(accountGateway.setPreference(key, nextValue))
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: MarinerError) {
                if (error is MarinerError.Unauthorized) {
                    WriteOutcome.Unauthorized
                } else {
                    WriteOutcome.Failure(error)
                }
            }
            if (!isCurrentAccount(account, generation)) return
            when (outcome) {
                WriteOutcome.Unauthorized -> {
                    clearOptimistic(key)
                    routeUnauthorized(account, generation)
                    return
                }
                is WriteOutcome.Failure -> {
                    val queued = synchronized(lock) { queuedValues.remove(key) }
                    if (queued != null) {
                        nextValue = queued
                        synchronized(lock) {
                            updateStateLocked { state ->
                                state.copy(
                                    optimisticValues = state.optimisticValues +
                                        (key to queued),
                                    rowErrors = state.rowErrors - key,
                                    error = null
                                )
                            }
                        }
                        continue
                    }
                    rollbackWrite(account, generation, key)
                    if (isCurrentAccount(account, generation)) {
                        val message = errorMessages.preferencesSaveMessage(outcome.error)
                        updateState { state ->
                            state.copy(rowErrors = state.rowErrors + (key to message))
                        }
                    }
                    return
                }
                is WriteOutcome.Success -> {
                    val response = outcome.response
                    val mismatch = validateApplied(
                        key = key,
                        expectedValue = nextValue,
                        response = response,
                        checkValue = true
                    )
                    if (mismatch != null) {
                        rollbackWrite(account, generation, key)
                        if (isCurrentAccount(account, generation)) {
                            val message = errorMessages.preferencesSaveMessage(mismatch)
                            updateState { state ->
                                state.copy(rowErrors = state.rowErrors + (key to message))
                            }
                        }
                        return
                    }
                    val previousValue = confirmedValue(key)
                    applyConfirmed(key, response.value, response.source)
                    if (key == PreferenceKeys.HOME_ORDERING && previousValue != response.value) {
                        invalidations.signal(setOf(ViewerInvalidationTarget.Home))
                    } else if (key == PreferenceKeys.HOME_ORDERING) {
                        invalidations.signal(setOf(ViewerInvalidationTarget.Home))
                    }
                    val queued = synchronized(lock) {
                        val pending = queuedValues[key]
                        if (pending == null || PreferenceJson.equivalent(pending, response.value)) {
                            queuedValues.remove(key)
                            null
                        } else {
                            pending
                        }
                    }
                    if (queued == null) {
                        clearOptimistic(key)
                        return
                    }
                    nextValue = queued
                    updateState { state ->
                        state.copy(optimisticValues = state.optimisticValues + (key to queued))
                    }
                }
            }
        }
    } finally {
        synchronized(lock) {
            activeWrites.remove(key)
            writeJobs.remove(key)
            queuedValues.remove(key)
        }
        updateState { state ->
            state.copy(
                savingKeys = state.savingKeys - key,
                optimisticValues = state.optimisticValues - key
            )
        }
    }
}

internal suspend fun PreferencesRepository.runReset(
    account: AccountIdentity,
    generation: Long,
    key: String
) {
    try {
        val outcome = try {
            ResetOutcome.Success(accountGateway.resetPreference(key))
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: MarinerError) {
            if (error is MarinerError.Unauthorized) {
                ResetOutcome.Unauthorized
            } else {
                ResetOutcome.Failure(error)
            }
        }
        if (!isCurrentAccount(account, generation)) return
        when (outcome) {
            ResetOutcome.Unauthorized -> {
                routeUnauthorized(account, generation)
                return
            }
            is ResetOutcome.Failure -> {
                if (isCurrentAccount(account, generation)) {
                    val message = errorMessages.preferencesSaveMessage(outcome.error)
                    updateState { state ->
                        state.copy(rowErrors = state.rowErrors + (key to message))
                    }
                }
                return
            }
            is ResetOutcome.Success -> {
                val mismatch = validateApplied(
                    key = key,
                    expectedValue = null,
                    response = outcome.response,
                    checkValue = false
                )
                if (mismatch != null) {
                    if (isCurrentAccount(account, generation)) {
                        val message = errorMessages.preferencesSaveMessage(mismatch)
                        updateState { state ->
                            state.copy(rowErrors = state.rowErrors + (key to message))
                        }
                    }
                    return
                }
                val response = outcome.response
                applyConfirmed(key, response.value, response.source)
                if (key == PreferenceKeys.HOME_ORDERING) {
                    invalidations.signal(setOf(ViewerInvalidationTarget.Home))
                }
                val reloaded = try {
                    reloadOutcome(accountGateway.preferences())
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: MarinerError) {
                    if (error is MarinerError.Unauthorized) {
                        routeUnauthorized(account, generation)
                        return
                    }
                    ReloadOutcome.Failure(error)
                }
                if (!isCurrentAccount(account, generation)) return
                when (reloaded) {
                    is ReloadOutcome.Success -> {
                        val records = reloaded.records
                        updateState { state ->
                            state.copy(
                                preferences = records,
                                loaded = true,
                                loading = false,
                                error = null,
                                rowErrors = state.rowErrors - key
                            )
                        }
                    }
                    is ReloadOutcome.Failure -> {
                        val message = errorMessages.preferencesLoadMessage(reloaded.error)
                        updateState { state -> state.copy(error = message) }
                    }
                }
            }
        }
    } finally {
        synchronized(lock) {
            activeWrites.remove(key)
            writeJobs.remove(key)
        }
        updateState { state -> state.copy(savingKeys = state.savingKeys - key) }
    }
}

internal fun PreferencesRepository.rollbackWrite(
    account: AccountIdentity,
    generation: Long,
    key: String
) {
    synchronized(lock) { queuedValues.remove(key) }
    if (isCurrentAccount(account, generation)) {
        clearOptimistic(key)
    }
}

internal fun PreferencesRepository.validateApplied(
    key: String,
    expectedValue: JsonElement?,
    response: PreferenceAppliedResponse,
    checkValue: Boolean
): MarinerError? {
    if (response.key != key || !response.applied) {
        return MarinerError.Decoding(
            IllegalArgumentException("Preference response mismatch for $key")
        )
    }
    if (checkValue &&
        expectedValue != null &&
        !PreferenceJson.equivalent(expectedValue, response.value)
    ) {
        return MarinerError.Decoding(
            IllegalArgumentException("Preference value mismatch for $key")
        )
    }
    return null
}

internal sealed interface WriteOutcome {
    data class Success(val response: PreferenceAppliedResponse) : WriteOutcome

    data class Failure(val error: MarinerError) : WriteOutcome

    data object Unauthorized : WriteOutcome
}

internal sealed interface ResetOutcome {
    data class Success(val response: PreferenceAppliedResponse) : ResetOutcome

    data class Failure(val error: MarinerError) : ResetOutcome

    data object Unauthorized : ResetOutcome
}

internal sealed interface ReloadOutcome {
    data class Success(val records: List<PreferenceRecord>) : ReloadOutcome

    data class Failure(val error: MarinerError) : ReloadOutcome
}

internal data class PreferenceUpdate(val key: String, val value: JsonElement, val source: String)
