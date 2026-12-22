package blue.mariner.mariner.preferences

import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.api.PreferenceAppliedResponse
import blue.mariner.mariner.core.playback.events.ViewerInvalidationTarget
import blue.mariner.mariner.session.AccountIdentity
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonElement

internal sealed interface WriteAction {
    data class Save(val value: JsonElement) : WriteAction

    data object Reset : WriteAction
}

internal suspend fun PreferencesRepository.runWriteLoop(
    account: AccountIdentity,
    generation: Long,
    key: String,
    initialValue: JsonElement,
    token: Long
) {
    runKeyOperations(account, generation, key, WriteAction.Save(initialValue), token)
}

internal suspend fun PreferencesRepository.runReset(
    account: AccountIdentity,
    generation: Long,
    key: String,
    token: Long
) {
    runKeyOperations(account, generation, key, WriteAction.Reset, token)
}

private suspend fun PreferencesRepository.runKeyOperations(
    account: AccountIdentity,
    generation: Long,
    key: String,
    initial: WriteAction,
    token: Long
) {
    var action: WriteAction = initial
    try {
        while (true) {
            if (!isCurrentWrite(account, generation, key, token)) return
            action = when (val current = action) {
                is WriteAction.Save -> runSaveAction(account, generation, key, current.value, token)
                WriteAction.Reset -> runResetAction(account, generation, key, token)
            } ?: return
        }
    } finally {
        cleanupWrite(account, generation, key, token)
    }
}

private suspend fun PreferencesRepository.runSaveAction(
    account: AccountIdentity,
    generation: Long,
    key: String,
    value: JsonElement,
    token: Long
): WriteAction? {
    val outcome = try {
        WriteOutcome.Success(accountGateway.setPreference(key, value))
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: MarinerError) {
        if (error is MarinerError.Unauthorized) {
            WriteOutcome.Unauthorized
        } else {
            WriteOutcome.Failure(error)
        }
    }
    if (!isCurrentWrite(account, generation, key, token)) return null
    return when (outcome) {
        WriteOutcome.Unauthorized -> {
            if (isCurrentWrite(account, generation, key, token)) clearOptimistic(key)
            routeUnauthorized(account, generation)
            null
        }
        is WriteOutcome.Failure -> handleSaveFailure(account, generation, key, outcome.error, token)
        is WriteOutcome.Success -> handleSaveSuccess(
            account,
            generation,
            key,
            value,
            outcome,
            token
        )
    }
}

private fun PreferencesRepository.handleSaveFailure(
    account: AccountIdentity,
    generation: Long,
    key: String,
    error: MarinerError,
    token: Long
): WriteAction? {
    val pending = synchronized(lock) {
        if (writeTokens[key] != token) return null
        val reset = pendingResets.remove(key)
        val queued = queuedValues.remove(key)
        when {
            reset -> WriteAction.Reset
            queued != null -> WriteAction.Save(queued)
            else -> null
        }
    }
    if (pending != null) {
        if (pending is WriteAction.Save) {
            updateState { state ->
                state.copy(
                    optimisticValues = state.optimisticValues + (key to pending.value),
                    rowErrors = state.rowErrors - key,
                    error = null
                )
            }
        } else {
            updateState { state -> state.copy(rowErrors = state.rowErrors - key, error = null) }
        }
        return pending
    }
    rollbackWrite(account, generation, key, token)
    if (isCurrentWrite(account, generation, key, token)) {
        val message = errorMessages.preferencesSaveMessage(error)
        updateState { state -> state.copy(rowErrors = state.rowErrors + (key to message)) }
    }
    return null
}

private fun PreferencesRepository.handleSaveSuccess(
    account: AccountIdentity,
    generation: Long,
    key: String,
    value: JsonElement,
    outcome: WriteOutcome.Success,
    token: Long
): WriteAction? {
    val response = outcome.response
    val mismatch = validateApplied(
        key = key,
        expectedValue = value,
        response = response,
        checkValue = true
    )
    if (mismatch != null) {
        val pendingReset = synchronized(lock) {
            writeTokens[key] == token && pendingResets.remove(key)
        }
        if (pendingReset) {
            synchronized(lock) { queuedValues.remove(key) }
            updateState { state -> state.copy(rowErrors = state.rowErrors - key, error = null) }
            return WriteAction.Reset
        }
        rollbackWrite(account, generation, key, token)
        if (isCurrentWrite(account, generation, key, token)) {
            val message = errorMessages.preferencesSaveMessage(mismatch)
            updateState { state -> state.copy(rowErrors = state.rowErrors + (key to message)) }
        }
        return null
    }
    val previousValue = confirmedValue(key)
    applyConfirmed(key, response.value, response.source)
    signalHomeMetadataInvalidation(key, previousValue, response.value)
    val next = synchronized(lock) {
        if (writeTokens[key] != token) return null
        val reset = pendingResets.remove(key)
        if (reset) {
            queuedValues.remove(key)
            WriteAction.Reset
        } else {
            val pending = queuedValues[key]
            if (pending == null || PreferenceJson.equivalent(pending, response.value)) {
                queuedValues.remove(key)
                null
            } else {
                queuedValues.remove(key)
                WriteAction.Save(pending)
            }
        }
    }
    if (next is WriteAction.Save) {
        updateState { state ->
            state.copy(optimisticValues = state.optimisticValues + (key to next.value))
        }
    }
    if (next == null) clearOptimistic(key)
    return next
}

private suspend fun PreferencesRepository.runResetAction(
    account: AccountIdentity,
    generation: Long,
    key: String,
    token: Long
): WriteAction? {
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
    if (!isCurrentWrite(account, generation, key, token)) return null
    return when (outcome) {
        ResetOutcome.Unauthorized -> {
            routeUnauthorized(account, generation)
            null
        }
        is ResetOutcome.Failure -> handleResetFailure(
            account,
            generation,
            key,
            outcome.error,
            token
        )
        is ResetOutcome.Success -> handleResetSuccess(account, generation, key, outcome, token)
    }
}

private fun PreferencesRepository.handleResetFailure(
    account: AccountIdentity,
    generation: Long,
    key: String,
    error: MarinerError,
    token: Long
): WriteAction? {
    val pending = synchronized(lock) {
        if (writeTokens[key] != token) return null
        pendingResets.remove(key)
        queuedValues.remove(key)
    }
    if (pending != null) {
        updateState { state ->
            state.copy(
                optimisticValues = state.optimisticValues + (key to pending),
                rowErrors = state.rowErrors - key,
                error = null
            )
        }
        return WriteAction.Save(pending)
    }
    if (isCurrentWrite(account, generation, key, token)) {
        val message = errorMessages.preferencesSaveMessage(error)
        updateState { state -> state.copy(rowErrors = state.rowErrors + (key to message)) }
    }
    return null
}

private suspend fun PreferencesRepository.handleResetSuccess(
    account: AccountIdentity,
    generation: Long,
    key: String,
    outcome: ResetOutcome.Success,
    token: Long
): WriteAction? {
    val response = outcome.response
    val mismatch = validateApplied(
        key = key,
        expectedValue = null,
        response = response,
        checkValue = false
    )
    if (mismatch != null) {
        val pending = consumePendingAfterReset(key, token)
        if (pending == null) {
            if (isCurrentWrite(account, generation, key, token)) {
                val message = errorMessages.preferencesSaveMessage(mismatch)
                updateState { state -> state.copy(rowErrors = state.rowErrors + (key to message)) }
            }
            return null
        }
        updateState { state ->
            state.copy(optimisticValues = state.optimisticValues + (key to pending))
        }
        return WriteAction.Save(pending)
    }
    val previousValue = confirmedValue(key)
    applyConfirmed(key, response.value, response.source)
    signalHomeMetadataInvalidation(key, previousValue, response.value)
    val reloaded = try {
        reloadOutcome(accountGateway.preferences())
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: MarinerError) {
        if (error is MarinerError.Unauthorized) {
            routeUnauthorized(account, generation)
            return null
        }
        ReloadOutcome.Failure(error)
    }
    if (!isCurrentAccount(account, generation)) return null
    when (reloaded) {
        is ReloadOutcome.Success -> updateState { state ->
            state.copy(
                preferences = reloaded.records,
                loaded = true,
                loading = false,
                error = null,
                rowErrors = state.rowErrors - key
            )
        }
        is ReloadOutcome.Failure -> {
            val message = errorMessages.preferencesLoadMessage(reloaded.error)
            updateState { state -> state.copy(error = message) }
        }
    }
    val pending = consumePendingAfterReset(key, token)
    if (pending != null) {
        updateState { state ->
            state.copy(optimisticValues = state.optimisticValues + (key to pending))
        }
        return WriteAction.Save(pending)
    }
    clearOptimistic(key)
    return null
}

private fun PreferencesRepository.consumePendingAfterReset(key: String, token: Long): JsonElement? =
    synchronized(lock) {
        if (writeTokens[key] != token) return null
        pendingResets.remove(key)
        queuedValues.remove(key)
    }

internal fun PreferencesRepository.isCurrentWrite(
    account: AccountIdentity,
    generation: Long,
    key: String,
    token: Long
): Boolean = isCurrentAccount(account, generation) &&
    synchronized(lock) { writeTokens[key] == token }

internal fun PreferencesRepository.rollbackWrite(
    account: AccountIdentity,
    generation: Long,
    key: String,
    token: Long
) {
    synchronized(lock) {
        if (writeTokens[key] == token) queuedValues.remove(key)
    }
    if (isCurrentWrite(account, generation, key, token)) {
        clearOptimistic(key)
    }
}

internal fun PreferencesRepository.cleanupWrite(
    account: AccountIdentity,
    generation: Long,
    key: String,
    token: Long
) {
    synchronized(lock) {
        if (writeTokens[key] != token) return
        writeTokens.remove(key)
        activeWrites.remove(key)
        writeJobs.remove(key)
        queuedValues.remove(key)
        pendingResets.remove(key)
        updateStateLocked { state ->
            state.copy(
                savingKeys = state.savingKeys - key,
                optimisticValues = state.optimisticValues - key
            )
        }
    }
}

internal fun PreferencesRepository.signalHomeMetadataInvalidation(
    key: String,
    previousValue: JsonElement?,
    newValue: JsonElement
) {
    val metadataAffecting = key == PreferenceKeys.HOME_ORDERING ||
        key == PreferenceKeys.INTERFACE_LANGUAGE
    if (!metadataAffecting) return
    val changed = previousValue == null ||
        !PreferenceJson.equivalent(previousValue, newValue)
    if (changed) {
        invalidations.signal(setOf(ViewerInvalidationTarget.Home))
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
