package blue.mariner.mariner.error

import android.content.Context
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.theme.ThemeMessages
import blue.mariner.mariner.offline.OfflineDownloadFailure
import blue.mariner.mariner.offline.OfflineDownloadLocalErrorCodes
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.inject.Inject
import javax.net.ssl.SSLException

/** Maps typed boundary errors to plain localized text without protocol details. */
class MarinerErrorMessages @Inject constructor(@ApplicationContext private val context: Context) :
    ThemeMessages {
    fun loginMessage(error: MarinerError): String = when (error) {
        is MarinerError.InvalidServerAddress -> context.getString(R.string.login_invalidServer)
        is MarinerError.Unauthorized -> context.getString(R.string.login_sessionExpired)
        is MarinerError.Server -> serverMessage(error.statusCode)
        is MarinerError.Network -> networkMessage(error.cause)
        is MarinerError.Decoding -> context.getString(R.string.errors_requestFailed)
    }

    fun homeMessage(error: MarinerError): String = sessionMessage(error)

    fun discoveryMessage(error: MarinerError): String = sessionMessage(error)

    fun discoveryListingMessage(error: MarinerError): String = when {
        error is MarinerError.Server && error.statusCode == 422 ->
            context.getString(R.string.errors_invalidQuery)
        else -> discoveryMessage(error)
    }

    fun favoriteMessage(error: MarinerError): String = when (error) {
        is MarinerError.Unauthorized -> context.getString(R.string.login_sessionExpired)
        is MarinerError.Server -> when (error.statusCode) {
            401 -> context.getString(R.string.login_sessionExpired)
            429 -> context.getString(R.string.errors_rateLimited)
            else -> context.getString(R.string.detail_favoriteFailed)
        }
        is MarinerError.Network -> networkMessage(error.cause)
        is MarinerError.InvalidServerAddress -> context.getString(R.string.login_invalidServer)
        is MarinerError.Decoding -> context.getString(R.string.detail_favoriteFailed)
    }

    fun downloadFailureMessage(failure: OfflineDownloadFailure): String = when (failure) {
        is OfflineDownloadFailure.Api -> downloadMessage(failure.error)
        is OfflineDownloadFailure.Local -> when (failure.code) {
            OfflineDownloadLocalErrorCodes.ACCOUNT_UNAVAILABLE,
            OfflineDownloadLocalErrorCodes.ACCOUNT_MISMATCH ->
                context.getString(R.string.downloads_errorAccountUnavailable)
            OfflineDownloadLocalErrorCodes.PURGE_PENDING ->
                context.getString(R.string.downloads_errorCleanupPending)
            OfflineDownloadLocalErrorCodes.DOWNLOAD_NOT_FOUND ->
                context.getString(R.string.downloads_errorNotFound)
            OfflineDownloadLocalErrorCodes.DOWNLOAD_ID_REQUIRED,
            OfflineDownloadLocalErrorCodes.SERVER_NOT_READY,
            OfflineDownloadLocalErrorCodes.INVALID_LOCAL_STATE ->
                context.getString(R.string.downloads_errorUnavailable)
            else -> context.getString(R.string.downloads_errorFailed)
        }
    }

    fun downloadMessage(error: MarinerError): String = when (error) {
        is MarinerError.InvalidServerAddress -> context.getString(R.string.login_invalidServer)
        is MarinerError.Unauthorized -> context.getString(R.string.login_sessionExpired)
        is MarinerError.Server -> downloadServerMessage(error)
        is MarinerError.Network -> networkMessage(error.cause)
        is MarinerError.Decoding -> context.getString(R.string.downloads_errorFailed)
    }

    private fun downloadServerMessage(error: MarinerError.Server): String {
        val code = error.code?.trim()?.lowercase()
        return when {
            code == "conflict" || error.statusCode == 409 ->
                context.getString(R.string.downloads_errorConflict)
            code == "payload_too_large" || error.statusCode == 413 ->
                context.getString(R.string.downloads_errorQuota)
            code == "insufficient_storage" || error.statusCode == 507 ->
                context.getString(R.string.downloads_errorInsufficientSpace)
            error.statusCode == 401 -> context.getString(R.string.login_sessionExpired)
            error.statusCode == 404 || error.statusCode == 410 ->
                context.getString(R.string.downloads_errorNotFound)
            error.statusCode == 422 -> context.getString(R.string.downloads_errorUnavailable)
            error.statusCode == 429 -> context.getString(R.string.errors_rateLimited)
            else -> context.getString(R.string.downloads_errorFailed)
        }
    }

    fun partyMessage(error: MarinerError): String = when (error) {
        is MarinerError.InvalidServerAddress -> context.getString(R.string.login_invalidServer)
        is MarinerError.Unauthorized -> context.getString(R.string.login_sessionExpired)
        is MarinerError.Server -> partyServerMessage(error)
        is MarinerError.Network -> networkMessage(error.cause)
        is MarinerError.Decoding -> context.getString(R.string.errors_requestFailed)
    }

    private fun partyServerMessage(error: MarinerError.Server): String {
        val code = error.code?.trim()?.lowercase()
        return when {
            error.statusCode == 401 -> context.getString(R.string.login_sessionExpired)
            code == "conflict" || error.statusCode == 409 ->
                context.getString(R.string.party_conflict)
            error.statusCode == 404 || error.statusCode == 410 ->
                context.getString(R.string.party_unavailable)
            error.statusCode == 422 -> context.getString(R.string.errors_requestFailed)
            error.statusCode == 429 -> context.getString(R.string.errors_rateLimited)
            else -> context.getString(R.string.errors_requestFailed)
        }
    }

    fun extrasMessage(error: MarinerError): String = when (error) {
        is MarinerError.InvalidServerAddress -> context.getString(R.string.login_invalidServer)
        is MarinerError.Unauthorized -> context.getString(R.string.login_sessionExpired)
        is MarinerError.Server -> when (error.statusCode) {
            401 -> context.getString(R.string.login_sessionExpired)
            429 -> context.getString(R.string.errors_rateLimited)
            else -> context.getString(R.string.errors_requestFailed)
        }
        is MarinerError.Network -> networkMessage(error.cause)
        is MarinerError.Decoding -> context.getString(R.string.errors_requestFailed)
    }

    fun subtitleMessage(error: MarinerError): String = when (error) {
        is MarinerError.Server -> when (error.statusCode) {
            422 -> context.getString(R.string.subtitles_errorDisabled)
            429 -> context.getString(R.string.subtitles_errorQuota)
            else -> extrasMessage(error)
        }
        else -> extrasMessage(error)
    }

    fun accountProfileMessage(error: MarinerError): String = when (error) {
        is MarinerError.InvalidServerAddress -> context.getString(R.string.login_invalidServer)
        is MarinerError.Unauthorized -> context.getString(R.string.login_sessionExpired)
        is MarinerError.Server -> when (error.statusCode) {
            401 -> context.getString(R.string.login_sessionExpired)
            422 -> context.getString(R.string.account_profileInvalid)
            429 -> context.getString(R.string.errors_rateLimited)
            else -> context.getString(R.string.account_profileFailed)
        }
        is MarinerError.Network -> networkMessage(error.cause)
        is MarinerError.Decoding -> context.getString(R.string.account_profileFailed)
    }

    fun accountPasswordMessage(error: MarinerError): String = when (error) {
        is MarinerError.InvalidServerAddress -> context.getString(R.string.login_invalidServer)
        is MarinerError.Unauthorized -> context.getString(R.string.login_sessionExpired)
        is MarinerError.Server -> when (error.statusCode) {
            401 -> context.getString(R.string.account_wrongPassword)
            422 -> context.getString(R.string.account_passwordTooShort)
            429 -> context.getString(R.string.errors_rateLimited)
            else -> context.getString(R.string.account_passwordFailed)
        }
        is MarinerError.Network -> networkMessage(error.cause)
        is MarinerError.Decoding -> context.getString(R.string.account_passwordFailed)
    }

    fun accountStatsMessage(error: MarinerError): String = when (error) {
        is MarinerError.InvalidServerAddress -> context.getString(R.string.login_invalidServer)
        is MarinerError.Unauthorized -> context.getString(R.string.login_sessionExpired)
        is MarinerError.Server -> when (error.statusCode) {
            401 -> context.getString(R.string.login_sessionExpired)
            429 -> context.getString(R.string.errors_rateLimited)
            else -> context.getString(R.string.account_statsLoadError)
        }
        is MarinerError.Network -> networkMessage(error.cause)
        is MarinerError.Decoding -> context.getString(R.string.account_statsLoadError)
    }

    fun accountDevicesMessage(error: MarinerError): String = when (error) {
        is MarinerError.InvalidServerAddress -> context.getString(R.string.login_invalidServer)
        is MarinerError.Unauthorized -> context.getString(R.string.login_sessionExpired)
        is MarinerError.Server -> when (error.statusCode) {
            401 -> context.getString(R.string.login_sessionExpired)
            429 -> context.getString(R.string.errors_rateLimited)
            else -> context.getString(R.string.account_devicesLoadFailed)
        }
        is MarinerError.Network -> networkMessage(error.cause)
        is MarinerError.Decoding -> context.getString(R.string.account_devicesLoadFailed)
    }

    fun accountDeviceActionMessage(error: MarinerError): String = when (error) {
        is MarinerError.InvalidServerAddress -> context.getString(R.string.login_invalidServer)
        is MarinerError.Unauthorized -> context.getString(R.string.login_sessionExpired)
        is MarinerError.Server -> when (error.statusCode) {
            401 -> context.getString(R.string.login_sessionExpired)
            404 -> context.getString(R.string.account_deviceNotFound)
            429 -> context.getString(R.string.errors_rateLimited)
            else -> context.getString(R.string.account_devicesActionFailed)
        }
        is MarinerError.Network -> networkMessage(error.cause)
        is MarinerError.Decoding -> context.getString(R.string.account_devicesActionFailed)
    }

    fun accountSessionsMessage(error: MarinerError): String = when (error) {
        is MarinerError.InvalidServerAddress -> context.getString(R.string.login_invalidServer)
        is MarinerError.Unauthorized -> context.getString(R.string.login_sessionExpired)
        is MarinerError.Server -> when (error.statusCode) {
            401 -> context.getString(R.string.login_sessionExpired)
            429 -> context.getString(R.string.errors_rateLimited)
            else -> context.getString(R.string.account_sessionsLoadFailed)
        }
        is MarinerError.Network -> networkMessage(error.cause)
        is MarinerError.Decoding -> context.getString(R.string.account_sessionsLoadFailed)
    }

    fun accountSessionActionMessage(error: MarinerError): String = when (error) {
        is MarinerError.InvalidServerAddress -> context.getString(R.string.login_invalidServer)
        is MarinerError.Unauthorized -> context.getString(R.string.login_sessionExpired)
        is MarinerError.Server -> when (error.statusCode) {
            401 -> context.getString(R.string.login_sessionExpired)
            404 -> context.getString(R.string.account_sessionNotFound)
            429 -> context.getString(R.string.errors_rateLimited)
            else -> context.getString(R.string.account_sessionsActionFailed)
        }
        is MarinerError.Network -> networkMessage(error.cause)
        is MarinerError.Decoding -> context.getString(R.string.account_sessionsActionFailed)
    }

    fun preferencesLoadMessage(error: MarinerError): String = when (error) {
        is MarinerError.InvalidServerAddress -> context.getString(R.string.login_invalidServer)
        is MarinerError.Unauthorized -> context.getString(R.string.login_sessionExpired)
        is MarinerError.Server -> when (error.statusCode) {
            401 -> context.getString(R.string.login_sessionExpired)
            429 -> context.getString(R.string.errors_rateLimited)
            else -> context.getString(R.string.preferences_loadError)
        }
        is MarinerError.Network -> networkMessage(error.cause)
        is MarinerError.Decoding -> context.getString(R.string.preferences_loadError)
    }

    fun preferencesSaveMessage(error: MarinerError): String = when (error) {
        is MarinerError.InvalidServerAddress -> context.getString(R.string.login_invalidServer)
        is MarinerError.Unauthorized -> context.getString(R.string.login_sessionExpired)
        is MarinerError.Server -> when (error.statusCode) {
            401 -> context.getString(R.string.login_sessionExpired)
            422 -> context.getString(R.string.preferences_saveError)
            429 -> context.getString(R.string.errors_rateLimited)
            else -> context.getString(R.string.preferences_saveError)
        }
        is MarinerError.Network -> networkMessage(error.cause)
        is MarinerError.Decoding -> context.getString(R.string.preferences_saveError)
    }

    override fun themeCatalogMessage(error: MarinerError): String = when (error) {
        is MarinerError.InvalidServerAddress -> context.getString(R.string.login_invalidServer)
        is MarinerError.Unauthorized -> context.getString(R.string.login_sessionExpired)
        is MarinerError.Server -> when (error.statusCode) {
            401 -> context.getString(R.string.login_sessionExpired)
            429 -> context.getString(R.string.errors_rateLimited)
            else -> context.getString(R.string.account_themeLoadError)
        }
        is MarinerError.Network -> networkMessage(error.cause)
        is MarinerError.Decoding -> context.getString(R.string.account_themeLoadError)
    }

    override fun themeSelectionMessage(error: MarinerError): String = when (error) {
        is MarinerError.InvalidServerAddress -> context.getString(R.string.login_invalidServer)
        is MarinerError.Unauthorized -> context.getString(R.string.login_sessionExpired)
        is MarinerError.Server -> when (error.statusCode) {
            401 -> context.getString(R.string.login_sessionExpired)
            422 -> context.getString(R.string.account_themeSaveError)
            429 -> context.getString(R.string.errors_rateLimited)
            else -> context.getString(R.string.account_themeSaveError)
        }
        is MarinerError.Network -> networkMessage(error.cause)
        is MarinerError.Decoding -> context.getString(R.string.account_themeSaveError)
    }

    override fun themeCatalogFallbackMessage(): String =
        context.getString(R.string.account_themeLoadError)

    override fun themeSelectionFallbackMessage(): String =
        context.getString(R.string.account_themeSaveError)

    fun playbackMessage(error: MarinerError): String = when (error) {
        is MarinerError.InvalidServerAddress -> context.getString(R.string.login_invalidServer)
        is MarinerError.Unauthorized -> context.getString(R.string.login_sessionExpired)
        is MarinerError.Server -> when (error.statusCode) {
            404, 416 -> context.getString(R.string.playback_errorUnavailable)
            422 -> context.getString(R.string.playback_errorNotPlayable)
            429 -> context.getString(R.string.errors_rateLimited)
            else -> context.getString(R.string.errors_requestFailed)
        }
        is MarinerError.Network -> networkMessage(error.cause)
        is MarinerError.Decoding -> context.getString(R.string.errors_requestFailed)
    }

    private fun sessionMessage(error: MarinerError): String = when (error) {
        is MarinerError.InvalidServerAddress -> context.getString(R.string.login_invalidServer)
        is MarinerError.Unauthorized -> context.getString(R.string.login_sessionExpired)
        is MarinerError.Server -> serverMessage(error.statusCode)
        is MarinerError.Network -> networkMessage(error.cause)
        is MarinerError.Decoding -> context.getString(R.string.errors_requestFailed)
    }

    private fun serverMessage(statusCode: Int): String = when (statusCode) {
        401 -> context.getString(R.string.errors_invalidCredentialsFallback)
        429 -> context.getString(R.string.errors_rateLimited)
        else -> context.getString(R.string.errors_requestFailed)
    }

    private fun networkMessage(cause: Throwable): String {
        val chain = generateSequence(cause) { it.cause }.take(MAX_CAUSE_DEPTH).toList()
        return when {
            chain.any { it is SocketTimeoutException } ->
                context.getString(R.string.errors_timeout)
            chain.any { it is SSLException } ->
                context.getString(R.string.errors_tlsHint)
            chain.any { it is UnknownHostException } ->
                context.getString(R.string.errors_connect)
            chain.any { it is ConnectException } ->
                context.getString(R.string.errors_connect)
            else -> context.getString(R.string.errors_offline)
        }
    }

    private companion object {
        const val MAX_CAUSE_DEPTH = 12
    }
}
